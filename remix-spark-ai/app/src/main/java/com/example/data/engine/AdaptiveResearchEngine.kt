package com.example.data.engine

import android.content.Context
import android.util.Log
import com.example.data.gemini.ReasoningIntensity
import java.io.File
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

/**
 * Adaptive research depth tiers replacing hardcoded 6-9 search limits.
 * Simple queries stay lean (QUICK/STANDARD); large multi-topic or explicitly requested
 * deep/extensive/long-running investigations scale dynamically within budget, rate-limit,
 * pagination, and checkpoint guardrails.
 */
enum class ResearchDepthTier(
    val wireKey: String,
    val displayLabel: String,
    val defaultMaxQueries: Int,
    val defaultMaxPages: Int,
    val defaultMaxRounds: Int,
    val defaultCostBudgetUnits: Int,
    val supportsPagination: Boolean
) {
    QUICK(
        wireKey = "quick",
        displayLabel = "Quick research",
        defaultMaxQueries = 3,
        defaultMaxPages = 4,
        defaultMaxRounds = 1,
        defaultCostBudgetUnits = 12,
        supportsPagination = false
    ),
    STANDARD(
        wireKey = "standard",
        displayLabel = "Standard research",
        defaultMaxQueries = 8,
        defaultMaxPages = 10,
        defaultMaxRounds = 2,
        defaultCostBudgetUnits = 32,
        supportsPagination = false
    ),
    DEEP(
        wireKey = "deep",
        displayLabel = "Deep research",
        defaultMaxQueries = 24,
        defaultMaxPages = 24,
        defaultMaxRounds = 4,
        defaultCostBudgetUnits = 96,
        supportsPagination = true
    ),
    EXTENSIVE(
        wireKey = "extensive",
        displayLabel = "Extensive research",
        defaultMaxQueries = 120,
        defaultMaxPages = 80,
        defaultMaxRounds = 12,
        defaultCostBudgetUnits = 400,
        supportsPagination = true
    ),
    LONG_RUNNING(
        wireKey = "long_running",
        displayLabel = "Long-running research",
        defaultMaxQueries = 1200,
        defaultMaxPages = 400,
        defaultMaxRounds = 60,
        defaultCostBudgetUnits = 3000,
        supportsPagination = true
    );

    companion object {
        fun fromKey(key: String?): ResearchDepthTier =
            entries.firstOrNull { it.wireKey.equals(key, ignoreCase = true) } ?: STANDARD
    }
}

data class ResearchBudget(
    val maxSearchOperations: Int,
    val maxPagesToInspect: Int,
    val maxRounds: Int,
    val maxDurationMs: Long,
    val costBudgetUnits: Int,
    val maxQueriesPerRound: Int
)

data class AdaptiveResearchPlan(
    val depthTier: ResearchDepthTier,
    val topics: List<String>,
    val regions: List<String>,
    val complexityScore: Int, // 0..100
    val freshnessSensitive: Boolean,
    val initialQueries: List<String>,
    val budget: ResearchBudget,
    val rationale: String
)

data class SourceContradiction(
    val topic: String,
    val claimA: String,
    val sourceA: String,
    val claimB: String,
    val sourceB: String
)

data class ResearchCheckpoint(
    val taskId: String,
    val conversationId: String,
    val query: String,
    val depthTier: ResearchDepthTier,
    val roundCompleted: Int,
    val queriesExecuted: List<String>,
    val remainingPlannedQueries: List<String>,
    val sourcesDiscoveredCount: Int,
    val pagesInspectedCount: Int,
    val extractedFacts: List<String>,
    val contradictions: List<SourceContradiction>,
    val status: String,
    val errorDetail: String? = null,
    val updatedAtMs: Long = System.currentTimeMillis()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("taskId", taskId)
        put("conversationId", conversationId)
        put("query", query)
        put("depthTier", depthTier.wireKey)
        put("roundCompleted", roundCompleted)
        put("queriesExecuted", JSONArray(queriesExecuted))
        put("remainingPlannedQueries", JSONArray(remainingPlannedQueries))
        put("sourcesDiscoveredCount", sourcesDiscoveredCount)
        put("pagesInspectedCount", pagesInspectedCount)
        put("extractedFacts", JSONArray(extractedFacts))
        put(
            "contradictions",
            JSONArray().apply {
                contradictions.forEach { c ->
                    put(
                        JSONObject().apply {
                            put("topic", c.topic)
                            put("claimA", c.claimA)
                            put("sourceA", c.sourceA)
                            put("claimB", c.claimB)
                            put("sourceB", c.sourceB)
                        }
                    )
                }
            }
        )
        put("status", status)
        if (!errorDetail.isNullOrBlank()) put("errorDetail", errorDetail)
        put("updatedAtMs", updatedAtMs)
    }

    companion object {
        fun fromJson(obj: JSONObject): ResearchCheckpoint {
            fun readStringList(key: String): List<String> {
                val arr = obj.optJSONArray(key) ?: return emptyList()
                return (0 until arr.length()).mapNotNull { idx ->
                    arr.optString(idx).takeIf { it.isNotBlank() }
                }
            }
            val contradictionsArr = obj.optJSONArray("contradictions")
            val contradictions = if (contradictionsArr != null) {
                (0 until contradictionsArr.length()).mapNotNull { idx ->
                    val c = contradictionsArr.optJSONObject(idx) ?: return@mapNotNull null
                    SourceContradiction(
                        topic = c.optString("topic"),
                        claimA = c.optString("claimA"),
                        sourceA = c.optString("sourceA"),
                        claimB = c.optString("claimB"),
                        sourceB = c.optString("sourceB")
                    )
                }
            } else {
                emptyList()
            }
            return ResearchCheckpoint(
                taskId = obj.optString("taskId"),
                conversationId = obj.optString("conversationId"),
                query = obj.optString("query"),
                depthTier = ResearchDepthTier.fromKey(obj.optString("depthTier")),
                roundCompleted = obj.optInt("roundCompleted", 0),
                queriesExecuted = readStringList("queriesExecuted"),
                remainingPlannedQueries = readStringList("remainingPlannedQueries"),
                sourcesDiscoveredCount = obj.optInt("sourcesDiscoveredCount", 0),
                pagesInspectedCount = obj.optInt("pagesInspectedCount", 0),
                extractedFacts = readStringList("extractedFacts"),
                contradictions = contradictions,
                status = obj.optString("status", "in_progress"),
                errorDetail = obj.optString("errorDetail").takeIf { it.isNotBlank() },
                updatedAtMs = obj.optLong("updatedAtMs", System.currentTimeMillis())
            )
        }
    }
}

/**
 * Adaptive Research Planner (Phase 1 & Phase 4).
 * Computes query complexity, topic decomposition, geographic scope, freshness needs,
 * dynamic search depth, and contradiction detection without hardcoded 6-9 caps.
 */
object AdaptiveResearchPlanner {

    private val REGION_PATTERNS = listOf(
        "India", "United States", "USA", "US", "Europe", "EU", "UK", "United Kingdom",
        "China", "Japan", "Germany", "France", "Canada", "Australia", "Singapore",
        "South Korea", "Brazil", "Global", "Worldwide", "Asia", "Middle East", "Africa"
    )

    private val FRESHNESS_REGEX = Regex(
        "(?i)\\b(today|tonight|latest|current|currently|breaking|news|live|right\\s+now|" +
            "this\\s+week|this\\s+month|2025|2026|price|stock|market|release|update|score|weather)\\b"
    )

    private val EXTENSIVE_SIGNAL_REGEX = Regex(
        "(?i)\\b(comprehensive|exhaustive|extensive|in-depth|deep\\s+dive|full\\s+report|" +
            "complete\\s+analysis|systematic\\s+review|literature\\s+review|market\\s+research|" +
            "benchmark\\s+all|compare\\s+all|across\\s+all|every\\s+country|global\\s+landscape|" +
            "multi-region|long-running|thorough\\s+investigation)\\b"
    )

    private val COMPARISON_OR_MULTI_TOPIC_REGEX = Regex(
        "(?i)\\b(vs\\.?|versus|compare|comparison|and\\s+also|pros\\s+and\\s+cons|trade-?offs?|" +
            "impact\\s+on|multiple|different|countries|regions|competitors|alternatives)\\b"
    )

    fun extractTopics(query: String): List<String> {
        val clean = query.replace(Regex("(?i)https?://[^\\s]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (clean.isBlank()) return emptyList()

        // Split multi-topic requests on explicit comparison/list separators while preserving short core queries
        val rawParts = clean
            .split(Regex("(?i)\\s*(?:,|;|\\bvs\\.?\\b|\\bversus\\b|\\band\\b|\\bcompared\\s+to\\b|\\bplus\\b)\\s*"))
            .map { part ->
                part.replace(
                    Regex("(?i)^(compare|research|analyze|explain|find|what\\s+are|tell\\s+me\\s+about|latest\\s+news\\s+on)\\s+"),
                    ""
                ).trim(' ', '?', '.', '!')
            }
            .filter { it.length >= 3 }
            .distinctBy { it.lowercase(Locale.US) }

        return if (rawParts.size >= 2) rawParts.take(12) else listOf(clean.take(120))
    }

    fun extractRegions(query: String): List<String> {
        val matched = mutableListOf<String>()
        for (region in REGION_PATTERNS) {
            val pattern = Regex("(?i)\\b${Regex.escape(region)}\\b")
            if (pattern.containsMatchIn(query)) {
                matched.add(region)
            }
        }
        return matched.distinct()
    }

    fun plan(
        userQuery: String,
        intent: RequestIntent,
        reasoningIntensity: ReasoningIntensity = ReasoningIntensity.MEDIUM,
        explicitDepthOverride: ResearchDepthTier? = null,
        remainingBudgetUnits: Int = Int.MAX_VALUE
    ): AdaptiveResearchPlan {
        val clean = userQuery.replace(Regex("\\s+"), " ").trim()
        val words = clean.split(Regex("\\s+")).filter { it.isNotBlank() }
        val topics = extractTopics(clean)
        val regions = extractRegions(clean)
        val freshnessSensitive = FRESHNESS_REGEX.containsMatchIn(clean) ||
            intent == RequestIntent.LIVE_NEWS ||
            intent == RequestIntent.ONLINE_PRICE_RESEARCH
        val hasExtensiveSignals = EXTENSIVE_SIGNAL_REGEX.containsMatchIn(clean)
        val hasMultiTopicSignals = topics.size >= 2 || COMPARISON_OR_MULTI_TOPIC_REGEX.containsMatchIn(clean)

        var complexity = 18
        complexity += (words.size * 2).coerceAtMost(24)
        complexity += ((topics.size - 1).coerceAtLeast(0) * 14).coerceAtMost(28)
        complexity += (regions.size * 8).coerceAtMost(16)
        if (freshnessSensitive) complexity += 10
        if (hasMultiTopicSignals) complexity += 12
        if (hasExtensiveSignals) complexity += 22
        if (intent == RequestIntent.PRODUCT_RESEARCH) complexity += 10
        complexity = complexity.coerceIn(5, 100)

        val resolvedTier = explicitDepthOverride ?: when {
            words.size <= 6 && !hasExtensiveSignals && !hasMultiTopicSignals && regions.size <= 1 ->
                ResearchDepthTier.QUICK
            hasExtensiveSignals && (topics.size >= 3 || regions.size >= 2 || clean.contains("long-running", ignoreCase = true)) ->
                if (clean.contains("long-running", ignoreCase = true) || clean.contains("exhaustive", ignoreCase = true)) {
                    ResearchDepthTier.LONG_RUNNING
                } else {
                    ResearchDepthTier.EXTENSIVE
                }
            hasExtensiveSignals || (reasoningIntensity == ReasoningIntensity.HIGH && complexity >= 55) ->
                ResearchDepthTier.DEEP
            complexity >= 42 || hasMultiTopicSignals || reasoningIntensity == ReasoningIntensity.MEDIUM ->
                ResearchDepthTier.STANDARD
            else -> ResearchDepthTier.QUICK
        }

        // Respect remaining execution/cost budget dynamically
        val effectiveCostBudget = resolvedTier.defaultCostBudgetUnits.coerceAtMost(remainingBudgetUnits.coerceAtLeast(4))
        val scaleFactor = (effectiveCostBudget.toFloat() / resolvedTier.defaultCostBudgetUnits.toFloat()).coerceIn(0.15f, 1f)

        val maxSearchOps = when (resolvedTier) {
            ResearchDepthTier.QUICK -> (1 + topics.size).coerceIn(1, 3)
            ResearchDepthTier.STANDARD -> (3 + topics.size * 2 + regions.size).coerceIn(3, resolvedTier.defaultMaxQueries)
            ResearchDepthTier.DEEP -> (6 + topics.size * 3 + regions.size * 2).coerceIn(6, resolvedTier.defaultMaxQueries)
            ResearchDepthTier.EXTENSIVE -> (16 + topics.size * 6 + regions.size * 4).coerceIn(16, resolvedTier.defaultMaxQueries)
            ResearchDepthTier.LONG_RUNNING -> (40 + topics.size * 20 + regions.size * 15).coerceIn(40, resolvedTier.defaultMaxQueries)
        }.let { (it * scaleFactor).toInt().coerceAtLeast(1) }

        val maxPages = (resolvedTier.defaultMaxPages * scaleFactor).toInt().coerceAtLeast(2)
        val maxRounds = (resolvedTier.defaultMaxRounds * scaleFactor).toInt().coerceAtLeast(1)
        val maxQueriesPerRound = when (resolvedTier) {
            ResearchDepthTier.QUICK -> 3
            ResearchDepthTier.STANDARD -> 4
            ResearchDepthTier.DEEP -> 6
            ResearchDepthTier.EXTENSIVE -> 10
            ResearchDepthTier.LONG_RUNNING -> 16
        }

        val initialQueries = buildInitialQueries(
            cleanQuery = clean,
            topics = topics,
            regions = regions,
            freshnessSensitive = freshnessSensitive,
            tier = resolvedTier,
            limit = maxQueriesPerRound
        )

        val budget = ResearchBudget(
            maxSearchOperations = maxSearchOps,
            maxPagesToInspect = maxPages,
            maxRounds = maxRounds,
            maxDurationMs = when (resolvedTier) {
                ResearchDepthTier.QUICK -> 15_000L
                ResearchDepthTier.STANDARD -> 30_000L
                ResearchDepthTier.DEEP -> 60_000L
                ResearchDepthTier.EXTENSIVE -> 180_000L
                ResearchDepthTier.LONG_RUNNING -> 900_000L
            },
            costBudgetUnits = effectiveCostBudget,
            maxQueriesPerRound = maxQueriesPerRound
        )

        val rationale = buildString {
            append("${resolvedTier.displayLabel}: complexity=$complexity/100")
            append(", topics=${topics.size}")
            if (regions.isNotEmpty()) append(", regions=${regions.joinToString("/")}")
            if (freshnessSensitive) append(", freshness-sensitive")
            append(", maxQueries=$maxSearchOps, maxPages=$maxPages")
        }

        return AdaptiveResearchPlan(
            depthTier = resolvedTier,
            topics = topics,
            regions = regions,
            complexityScore = complexity,
            freshnessSensitive = freshnessSensitive,
            initialQueries = initialQueries,
            budget = budget,
            rationale = rationale
        )
    }

    private fun buildInitialQueries(
        cleanQuery: String,
        topics: List<String>,
        regions: List<String>,
        freshnessSensitive: Boolean,
        tier: ResearchDepthTier,
        limit: Int
    ): List<String> {
        val queries = LinkedHashSet<String>()
        val core = cleanQuery.take(120)
        if (core.isNotBlank()) queries.add(core)

        if (topics.size >= 2) {
            topics.forEach { topic ->
                val suffix = if (freshnessSensitive) " latest facts" else " overview specs"
                queries.add("$topic$suffix".trim())
            }
        }

        if (regions.size >= 2 && topics.isNotEmpty()) {
            val leadTopic = topics.first().take(60)
            regions.take(4).forEach { region ->
                queries.add("$leadTopic $region".trim())
            }
        }

        if (freshnessSensitive && tier != ResearchDepthTier.QUICK) {
            queries.add("$core latest update 2026 official".trim())
        }

        if (tier.ordinal >= ResearchDepthTier.DEEP.ordinal) {
            queries.add("$core primary source analysis data".trim())
            queries.add("$core criticism limitations comparison".trim())
        }

        return queries.map { it.replace(Regex("\\s+"), " ").trim() }
            .filter { it.isNotBlank() }
            .take(limit.coerceAtLeast(1))
    }

    /**
     * Generates next-round adaptive follow-up queries based on uncovered topics, weak source diversity,
     * or contradictory facts. Stops cleanly when research completeness is reached or budget is exhausted.
     */
    fun planNextRoundQueries(
        plan: AdaptiveResearchPlan,
        roundIndex: Int,
        alreadyExecutedQueries: Set<String>,
        inspectedPages: List<WebPageExtract>,
        contradictions: List<SourceContradiction>,
        remainingQueryBudget: Int
    ): List<String> {
        if (remainingQueryBudget <= 0 || roundIndex > plan.budget.maxRounds) return emptyList()

        val candidates = LinkedHashSet<String>()
        val coveredText = inspectedPages.filter { it.inspectionSucceeded }
            .joinToString(" ") { "${it.title} ${it.sanitizedText.take(600)}" }
            .lowercase(Locale.US)

        // 1. Target uncovered topics first
        for (topic in plan.topics) {
            val token = topic.lowercase(Locale.US).split(Regex("\\s+")).firstOrNull { it.length >= 4 } ?: continue
            if (!coveredText.contains(token)) {
                candidates.add("$topic detailed facts primary source")
                if (plan.freshnessSensitive) {
                    candidates.add("$topic latest news update 2026")
                }
            }
        }

        // 2. Cross-verify any contradictions detected across sources
        for (conflict in contradictions.take(3)) {
            candidates.add("${conflict.topic} official fact verification source")
        }

        // 3. Regional coverage gaps
        for (region in plan.regions) {
            if (!coveredText.contains(region.lowercase(Locale.US)) && plan.topics.isNotEmpty()) {
                candidates.add("${plan.topics.first()} $region latest data")
            }
        }

        // 4. Paginated / deeper domain exploration for DEEP+ tiers
        if (candidates.isEmpty() && plan.depthTier.supportsPagination && roundIndex <= plan.budget.maxRounds) {
            val lead = plan.topics.firstOrNull().orEmpty().take(70)
            if (lead.isNotBlank()) {
                when (roundIndex % 4) {
                    0 -> candidates.add("$lead official documentation report statistics")
                    1 -> candidates.add("$lead independent review benchmark methodology")
                    2 -> candidates.add("$lead timeline history developments")
                    else -> candidates.add("$lead expert analysis comparison")
                }
            }
        }

        val maxThisRound = remainingQueryBudget.coerceAtMost(plan.budget.maxQueriesPerRound)
        return candidates
            .map { it.replace(Regex("\\s+"), " ").trim() }
            .filter { q -> q.isNotBlank() && alreadyExecutedQueries.none { it.equals(q, ignoreCase = true) } }
            .take(maxThisRound)
    }

    /**
     * Checks whether distinct sources disagree on prices, percentages, or release years for the same topic.
     */
    fun detectContradictions(
        topic: String,
        pages: List<WebPageExtract>
    ): List<SourceContradiction> {
        val readable = pages.filter { it.inspectionSucceeded && it.sanitizedText.isNotBlank() }
        if (readable.size < 2) return emptyList()

        val contradictions = mutableListOf<SourceContradiction>()
        val priceRegex = Regex("(₹|\\$|€|£)\\s*([0-9][0-9,]*(?:\\.[0-9]{1,2})?)")
        val yearRegex = Regex("\\b(202[0-9])\\b")

        // Compare extracted price anchors across different domains
        val domainPrices = linkedMapOf<String, Pair<String, Double>>()
        for (page in readable) {
            val match = priceRegex.find(page.sanitizedText) ?: continue
            val symbol = match.groupValues[1]
            val num = match.groupValues[2].replace(",", "").toDoubleOrNull() ?: continue
            if (num > 0.0 && !domainPrices.containsKey(page.domain)) {
                domainPrices[page.domain] = "$symbol${match.groupValues[2]}" to num
            }
        }
        val priceEntries = domainPrices.entries.toList()
        if (priceEntries.size >= 2) {
            val minEntry = priceEntries.minByOrNull { it.value.second }!!
            val maxEntry = priceEntries.maxByOrNull { it.value.second }!!
            if (minEntry.value.second > 0.0 && maxEntry.value.second / minEntry.value.second >= 1.35) {
                contradictions.add(
                    SourceContradiction(
                        topic = "$topic pricing",
                        claimA = minEntry.value.first,
                        sourceA = minEntry.key,
                        claimB = maxEntry.value.first,
                        sourceB = maxEntry.key
                    )
                )
            }
        }

        // Compare release/fact years when query mentions release/version
        if (topic.contains("release", ignoreCase = true) || topic.contains("version", ignoreCase = true)) {
            val domainYears = linkedMapOf<String, String>()
            for (page in readable) {
                val yr = yearRegex.find(page.sanitizedText)?.groupValues?.get(1) ?: continue
                domainYears.putIfAbsent(page.domain, yr)
            }
            val uniqueYears = domainYears.entries.distinctBy { it.value }
            if (uniqueYears.size >= 2) {
                contradictions.add(
                    SourceContradiction(
                        topic = "$topic release date",
                        claimA = uniqueYears[0].value,
                        sourceA = uniqueYears[0].key,
                        claimB = uniqueYears[1].value,
                        sourceB = uniqueYears[1].key
                    )
                )
            }
        }

        return contradictions
    }
}

/**
 * Persists progressive research checkpoints to app-private filesDir so large/long-running
 * tasks can be inspected in real time and recovered after app restart or network drops.
 */
object ResearchCheckpointStore {
    private const val TAG = "ResearchCheckpoint"
    private const val DIR_NAME = "spark_research_checkpoints"

    private fun checkpointFile(context: Context, taskId: String): File {
        val safeId = taskId.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(64)
        val dir = File(context.applicationContext.filesDir, DIR_NAME).apply { mkdirs() }
        return File(dir, "$safeId.json")
    }

    fun save(context: Context, checkpoint: ResearchCheckpoint) {
        try {
            val file = checkpointFile(context, checkpoint.taskId)
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(checkpoint.toJson().toString(), Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                file.writeText(checkpoint.toJson().toString(), Charsets.UTF_8)
                tmp.delete()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed saving research checkpoint id=${checkpoint.taskId.take(8)}: ${e.javaClass.simpleName}")
        }
    }

    fun load(context: Context, taskId: String): ResearchCheckpoint? {
        return try {
            val file = checkpointFile(context, taskId)
            if (!file.exists()) return null
            ResearchCheckpoint.fromJson(JSONObject(file.readText(Charsets.UTF_8)))
        } catch (_: Exception) {
            null
        }
    }

    fun listRecent(context: Context, limit: Int = 20): List<ResearchCheckpoint> {
        val dir = File(context.applicationContext.filesDir, DIR_NAME)
        if (!dir.exists()) return emptyList()
        return dir.listFiles { f -> f.isFile && f.name.endsWith(".json") }
            ?.mapNotNull { file ->
                runCatching { ResearchCheckpoint.fromJson(JSONObject(file.readText(Charsets.UTF_8))) }.getOrNull()
            }
            ?.sortedByDescending { it.updatedAtMs }
            ?.take(limit)
            .orEmpty()
    }

    fun delete(context: Context, taskId: String) {
        runCatching { checkpointFile(context, taskId).delete() }
    }
}
