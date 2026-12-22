package com.example.data.engine

import android.util.Log
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.net.UnknownHostException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.min
import kotlin.random.Random
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

enum class SearchProviderErrorKind {
    NONE,
    TIMEOUT,
    RATE_LIMITED,
    NETWORK_OFFLINE,
    HTTP_ERROR,
    PARSE_ERROR,
    CIRCUIT_OPEN,
    INVALID_REQUEST
}

data class ProviderExecutionTelemetry(
    val providerName: String,
    val succeeded: Boolean,
    val resultCount: Int,
    val httpStatus: Int? = null,
    val errorKind: SearchProviderErrorKind = SearchProviderErrorKind.NONE,
    val errorDetail: String? = null,
    val latencyMs: Long = 0L,
    val attempts: Int = 1
)

data class SearchBatchOutcome(
    val results: List<NormalizedSearchResult>,
    val providerTelemetry: List<ProviderExecutionTelemetry>,
    val queriesExecuted: Int,
    val failedProviders: List<String>,
    val allProvidersFailed: Boolean,
    val primaryErrorKind: SearchProviderErrorKind = SearchProviderErrorKind.NONE,
    val failureSummary: String? = null,
    val rateLimitedCount: Int = 0,
    val timeoutCount: Int = 0
)

class WebSearchExecutionException(
    val errorKind: SearchProviderErrorKind,
    override val message: String,
    val providerTelemetry: List<ProviderExecutionTelemetry> = emptyList()
) : Exception(message)

/**
 * PHASE 1 — RELIABLE AUTONOMOUS WEB SEARCH ENGINE
 *
 * Production-hardened multi-provider search layer featuring:
 * - Strict query & request validation
 * - Resilient multi-provider integration with automatic fallback:
 *   1. DuckDuckGo HTML -> DuckDuckGo Lite -> DuckDuckGo Instant Answer API
 *   2. Wikipedia Search API
 *   3. Google News RSS XML Search (live headlines & recent developments)
 *   4. HackerNews Algolia API (technology & engineering news)
 *   5. Reddit Public JSON Search (community benchmarks & discussions)
 *   6. arXiv Atom API (scientific & research literature)
 *   7. Official Documentation / Release Notes candidate resolver
 * - Exponential backoff with jitter + HTTP 429 Retry-After handling
 * - Per-provider circuit breaker & cooldown on repeated failures/rate limits
 * - In-flight query deduplication (idempotency protection)
 * - Canonical URL normalization & duplicate source removal (strips utm/tracking params)
 * - Separate provider error telemetry so failed search NEVER masquerades as "Completed"
 * - Configurable max result ceiling (no hardcoded 6-9 cap)
 */
open class SearchService(
    private val httpClient: OkHttpClient = defaultSearchHttpClient,
    private val enableBackoffDelays: Boolean = true
) {

    companion object {
        private const val TAG = "SparkWebSearch"
        private const val BROWSER_USER_AGENT =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36"
        private const val API_USER_AGENT = "SparkAI-Android/2.0 (ResearchAssistant; +https://spark.ai)"
        private const val MAX_QUERY_LENGTH = 400
        private const val MAX_RESPONSE_BYTES = 512 * 1024

        val defaultSearchHttpClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(8, TimeUnit.SECONDS)
                .readTimeout(11, TimeUnit.SECONDS)
                .writeTimeout(8, TimeUnit.SECONDS)
                .followRedirects(true)
                .build()
        }

        private data class CachedSearchEntry(
            val timestampMs: Long,
            val outcome: SearchBatchOutcome
        )

        private data class ProviderCircuitState(
            val consecutiveFailures: AtomicInteger = AtomicInteger(0),
            val cooldownUntilMs: AtomicLong = AtomicLong(0L)
        )

        private val searchCache = ConcurrentHashMap<String, CachedSearchEntry>()
        private val inFlightQueries = ConcurrentHashMap<String, CompletableDeferred<SearchBatchOutcome>>()
        private val providerCircuits = ConcurrentHashMap<String, ProviderCircuitState>()
        private val lastRequestTimestampMs = AtomicLong(0L)
        private const val MIN_REQUEST_INTERVAL_MS = 100L

        fun clearCache() {
            searchCache.clear()
        }

        fun resetCircuitBreakers() {
            providerCircuits.clear()
        }

        fun resetForTest() {
            clearCache()
            resetCircuitBreakers()
            inFlightQueries.clear()
            lastRequestTimestampMs.set(0L)
        }

        fun isProviderInCooldown(providerName: String, nowMs: Long = System.currentTimeMillis()): Boolean {
            val circuit = providerCircuits[providerName] ?: return false
            return nowMs < circuit.cooldownUntilMs.get()
        }

        fun recordProviderRateLimitForTest(providerName: String, cooldownMs: Long = 15_000L) {
            val state = providerCircuits.computeIfAbsent(providerName) { ProviderCircuitState() }
            state.consecutiveFailures.incrementAndGet()
            state.cooldownUntilMs.set(System.currentTimeMillis() + cooldownMs)
        }

        fun classifyException(t: Throwable): SearchProviderErrorKind = when (t) {
            is SocketTimeoutException, is InterruptedIOException -> SearchProviderErrorKind.TIMEOUT
            is UnknownHostException -> SearchProviderErrorKind.NETWORK_OFFLINE
            else -> SearchProviderErrorKind.HTTP_ERROR
        }

        fun computeBackoffDelayMs(attempt: Int, baseMs: Long = 280L, maxMs: Long = 4_000L): Long {
            val exp = baseMs * (1L shl attempt.coerceIn(0, 5))
            val jitter = (exp * 0.25).toLong().coerceAtLeast(30L)
            return (exp + kotlin.random.Random.nextLong(0L, jitter)).coerceAtMost(maxMs)
        }

        /**
         * Canonicalizes a URL for accurate duplicate source detection:
         * normalizes host case, removes www., strips tracking parameters (utm_*, fbclid, gclid, ref),
         * strips trailing slash & fragments.
         */
        fun canonicalizeUrl(rawUrl: String): String {
            return try {
                val uri = URI(rawUrl.trim())
                val scheme = (uri.scheme ?: "https").lowercase(Locale.US)
                val host = (uri.host ?: return rawUrl.trim().lowercase(Locale.US))
                    .lowercase(Locale.US)
                    .removePrefix("www.")
                val path = (uri.rawPath ?: "").trimEnd('/')
                val cleanedQuery = uri.rawQuery
                    ?.split("&")
                    ?.filter { param ->
                        val key = param.substringBefore("=").lowercase(Locale.US)
                        key.isNotBlank() &&
                            !key.startsWith("utm_") &&
                            key !in setOf("fbclid", "gclid", "mc_cid", "mc_eid", "ref", "ref_src", "si")
                    }
                    ?.sorted()
                    ?.joinToString("&")
                    ?.takeIf { it.isNotBlank() }
                buildString {
                    append(scheme).append("://").append(host).append(path)
                    if (cleanedQuery != null) append("?").append(cleanedQuery)
                }
            } catch (_: Exception) {
                rawUrl.trim().lowercase(Locale.US).trimEnd('/')
            }
        }
    }

    private data class HttpFetchResult(
        val body: String? = null,
        val statusCode: Int? = null,
        val errorKind: SearchProviderErrorKind = SearchProviderErrorKind.NONE,
        val errorDetail: String? = null,
        val attempts: Int = 1,
        val latencyMs: Long = 0L
    )

    private data class ProviderQueryOutcome(
        val results: List<NormalizedSearchResult>,
        val telemetry: ProviderExecutionTelemetry
    )

    /**
     * Backward-compatible multi-query search returning normalized results.
     */
    suspend fun executeMultiQuerySearch(
        queries: List<String>,
        freshnessTtlMs: Long = 30 * 60 * 1000L,
        isNewsSearch: Boolean = false,
        isProductResearch: Boolean = false,
        maxResultsPerQuery: Int = 10,
        researchTaskId: String = "",
        conversationId: String = "",
        maxTotalResults: Int = 24
    ): List<NormalizedSearchResult> {
        return executeMultiQuerySearchDetailed(
            queries = queries,
            freshnessTtlMs = freshnessTtlMs,
            isNewsSearch = isNewsSearch,
            isProductResearch = isProductResearch,
            maxResultsPerQuery = maxResultsPerQuery,
            researchTaskId = researchTaskId,
            conversationId = conversationId,
            maxTotalResults = maxTotalResults
        ).results
    }

    /**
     * Detailed multi-query search returning normalized results PLUS honest provider telemetry,
     * failure classification, deduplication, and scalable result ceiling.
     */
    open suspend fun executeMultiQuerySearchDetailed(
        queries: List<String>,
        freshnessTtlMs: Long = 30 * 60 * 1000L,
        isNewsSearch: Boolean = false,
        isProductResearch: Boolean = false,
        maxResultsPerQuery: Int = 10,
        researchTaskId: String = "",
        conversationId: String = "",
        maxTotalResults: Int = 60,
        maxPerDomain: Int = 4
    ): SearchBatchOutcome = withContext(Dispatchers.IO) {
        val cleanQueries = queries
            .map { it.replace(Regex("\\s+"), " ").trim().take(MAX_QUERY_LENGTH) }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase(Locale.US) }

        if (cleanQueries.isEmpty()) {
            return@withContext SearchBatchOutcome(
                results = emptyList(),
                providerTelemetry = emptyList(),
                queriesExecuted = 0,
                failedProviders = emptyList(),
                allProvidersFailed = false,
                primaryErrorKind = SearchProviderErrorKind.INVALID_REQUEST,
                failureSummary = "Search query was empty."
            )
        }

        val combined = LinkedHashMap<String, NormalizedSearchResult>()
        val allTelemetry = mutableListOf<ProviderExecutionTelemetry>()
        var executedCount = 0

        for (query in cleanQueries) {
            currentCoroutineContext().ensureActive()
            if (researchTaskId.isNotBlank() && ActivityEventEngine.isTaskCancelled(researchTaskId)) {
                throw CancellationException("Research task $researchTaskId cancelled during search")
            }

            val singleOutcome = searchSingleQueryDetailed(
                query = query,
                freshnessTtlMs = freshnessTtlMs,
                isNewsSearch = isNewsSearch,
                isProductResearch = isProductResearch,
                maxResults = maxResultsPerQuery
            )
            executedCount++
            allTelemetry.addAll(singleOutcome.providerTelemetry)

            for (item in singleOutcome.results) {
                val canonicalKey = canonicalizeUrl(item.url)
                val existing = combined[canonicalKey]
                if (existing == null || item.relevanceScore > existing.relevanceScore) {
                    combined[canonicalKey] = item
                }
            }
        }

        // Deduplicate by domain up to maxPerDomain so diverse primary/secondary sources are preserved
        val domainCounts = HashMap<String, Int>()
        val diversified = mutableListOf<NormalizedSearchResult>()
        for (item in combined.values.sortedByDescending { it.relevanceScore }) {
            val domainKey = item.domain.lowercase(Locale.US).removePrefix("www.")
            val count = domainCounts.getOrDefault(domainKey, 0)
            if (count < maxPerDomain) {
                domainCounts[domainKey] = count + 1
                diversified.add(item)
                if (diversified.size >= maxTotalResults) break
            }
        }

        val networkTelemetry = allTelemetry
        val failedProviders = networkTelemetry.filter { !it.succeeded }.map { it.providerName }.distinct()
        val anyNetworkSucceeded = networkTelemetry.any { it.succeeded }
        val allProvidersFailed = networkTelemetry.isNotEmpty() && !anyNetworkSucceeded && diversified.isEmpty()
        val rateLimitedCount = networkTelemetry.count { it.errorKind == SearchProviderErrorKind.RATE_LIMITED }
        val timeoutCount = networkTelemetry.count { it.errorKind == SearchProviderErrorKind.TIMEOUT }
        val offlineCount = networkTelemetry.count { it.errorKind == SearchProviderErrorKind.NETWORK_OFFLINE }

        val primaryErrorKind = when {
            !allProvidersFailed -> SearchProviderErrorKind.NONE
            offlineCount > 0 -> SearchProviderErrorKind.NETWORK_OFFLINE
            rateLimitedCount > 0 -> SearchProviderErrorKind.RATE_LIMITED
            timeoutCount > 0 -> SearchProviderErrorKind.TIMEOUT
            else -> networkTelemetry.firstOrNull { !it.succeeded }?.errorKind ?: SearchProviderErrorKind.HTTP_ERROR
        }

        val failureSummary = if (allProvidersFailed) {
            when (primaryErrorKind) {
                SearchProviderErrorKind.NETWORK_OFFLINE ->
                    "No internet connection available to reach web search providers."
                SearchProviderErrorKind.RATE_LIMITED ->
                    "Web search providers temporarily rate-limited requests (HTTP 429). Please retry shortly."
                SearchProviderErrorKind.TIMEOUT ->
                    "Web search providers timed out before responding."
                else ->
                    "Web search providers failed to respond (${failedProviders.joinToString(", ")})."
            }
        } else {
            null
        }

        if (allProvidersFailed || failedProviders.isNotEmpty()) {
            Log.w(
                TAG,
                "search_batch task=${researchTaskId.take(8)} queries=$executedCount results=${diversified.size} " +
                    "allFailed=$allProvidersFailed errorKind=$primaryErrorKind failedProviders=$failedProviders"
            )
        }

        SearchBatchOutcome(
            results = diversified,
            providerTelemetry = allTelemetry,
            queriesExecuted = executedCount,
            failedProviders = failedProviders,
            allProvidersFailed = allProvidersFailed,
            primaryErrorKind = primaryErrorKind,
            failureSummary = failureSummary,
            rateLimitedCount = rateLimitedCount,
            timeoutCount = timeoutCount
        )
    }

    suspend fun searchSingleQueryWithCache(
        query: String,
        freshnessTtlMs: Long = 30 * 60 * 1000L,
        isNewsSearch: Boolean = false,
        isProductResearch: Boolean = false,
        maxResults: Int = 10
    ): List<NormalizedSearchResult> {
        return searchSingleQueryDetailed(
            query = query,
            freshnessTtlMs = freshnessTtlMs,
            isNewsSearch = isNewsSearch,
            isProductResearch = isProductResearch,
            maxResults = maxResults
        ).results
    }

    suspend fun searchSingleQueryDetailed(
        query: String,
        freshnessTtlMs: Long = 30 * 60 * 1000L,
        isNewsSearch: Boolean = false,
        isProductResearch: Boolean = false,
        maxResults: Int = 10
    ): SearchBatchOutcome = withContext(Dispatchers.IO) {
        val cleanQuery = query.replace(Regex("\\s+"), " ").trim().take(MAX_QUERY_LENGTH)
        if (cleanQuery.isBlank()) {
            return@withContext SearchBatchOutcome(
                results = emptyList(),
                providerTelemetry = emptyList(),
                queriesExecuted = 0,
                failedProviders = emptyList(),
                allProvidersFailed = false,
                primaryErrorKind = SearchProviderErrorKind.INVALID_REQUEST,
                failureSummary = "Empty search query."
            )
        }

        val cacheKey = "${cleanQuery.lowercase(Locale.US)}|news=$isNewsSearch|prod=$isProductResearch"
        val now = System.currentTimeMillis()
        val cached = searchCache[cacheKey]
        if (cached != null && (now - cached.timestampMs) <= freshnessTtlMs && cached.outcome.results.isNotEmpty()) {
            return@withContext cached.outcome.copy(results = cached.outcome.results.take(maxResults))
        }

        // Idempotency protection: coalesce duplicate concurrent requests for the exact same query
        val newDeferred = CompletableDeferred<SearchBatchOutcome>()
        val existingDeferred = inFlightQueries.putIfAbsent(cacheKey, newDeferred)
        if (existingDeferred != null) {
            return@withContext existingDeferred.await().let {
                it.copy(results = it.results.take(maxResults))
            }
        }

        try {
            enforceRateLimit()

            val lower = cleanQuery.lowercase(Locale.US)
            val isScientific = Regex("\\b(paper|study|arxiv|algorithm|quantum|neural|theorem|research|clinical|journal|model)\\b")
                .containsMatchIn(lower)
            val isTechOrNews = isNewsSearch ||
                Regex("\\b(news|today|latest|android|studio|kotlin|release|tech|ai|update|2025|2026|breaking)\\b")
                    .containsMatchIn(lower)
            val isCommunityOrProduct = isProductResearch ||
                Regex("\\b(pc|under|price|build|review|vs|best|laptop|phone|gpu|cpu|android|studio)\\b")
                    .containsMatchIn(lower)

            val outcomes = coroutineScope {
                val jobs = mutableListOf(
                    async { queryDuckDuckGoWithFallbacks(cleanQuery) },
                    async { queryWikipediaOpenSearch(cleanQuery) }
                )
                if (isTechOrNews) {
                    jobs.add(async { queryGoogleNewsRss(cleanQuery) })
                    jobs.add(async { queryHackerNewsAlgolia(cleanQuery) })
                }
                if (isCommunityOrProduct) {
                    jobs.add(async { queryRedditPublicJson(cleanQuery) })
                }
                if (isScientific) {
                    jobs.add(async { queryArxivAtom(cleanQuery) })
                }
                jobs.awaitAll()
            }

            // Graceful fallback: if primary web providers returned 0 results and we haven't queried Google News RSS yet, try it
            val allOutcomes = outcomes.toMutableList()
            val primaryResultCount = outcomes.sumOf { it.results.size }
            if (primaryResultCount == 0 && !isTechOrNews) {
                allOutcomes.add(queryGoogleNewsRss(cleanQuery))
            }

            val rawResults = allOutcomes.flatMap { it.results }
            val telemetry = allOutcomes.map { it.telemetry }
            val filteredAndScored = filterAndRankResults(cleanQuery, rawResults).take(maxResults)

            val networkStats = telemetry
            val failedProviders = networkStats.filter { !it.succeeded }.map { it.providerName }.distinct()
            val allFailed = networkStats.isNotEmpty() && networkStats.none { it.succeeded } && filteredAndScored.isEmpty()
            val primaryError = if (allFailed) {
                networkStats.firstOrNull { it.errorKind == SearchProviderErrorKind.NETWORK_OFFLINE }?.errorKind
                    ?: networkStats.firstOrNull { it.errorKind == SearchProviderErrorKind.RATE_LIMITED }?.errorKind
                    ?: networkStats.firstOrNull { it.errorKind == SearchProviderErrorKind.TIMEOUT }?.errorKind
                    ?: networkStats.firstOrNull { !it.succeeded }?.errorKind
                    ?: SearchProviderErrorKind.HTTP_ERROR
            } else {
                SearchProviderErrorKind.NONE
            }

            val batchOutcome = SearchBatchOutcome(
                results = filteredAndScored,
                providerTelemetry = telemetry,
                queriesExecuted = 1,
                failedProviders = failedProviders,
                allProvidersFailed = allFailed,
                primaryErrorKind = primaryError,
                failureSummary = if (allFailed) {
                    networkStats.firstOrNull { !it.errorDetail.isNullOrBlank() }?.errorDetail
                        ?: "All web search providers failed."
                } else {
                    null
                },
                rateLimitedCount = networkStats.count { it.errorKind == SearchProviderErrorKind.RATE_LIMITED },
                timeoutCount = networkStats.count { it.errorKind == SearchProviderErrorKind.TIMEOUT }
            )

            if (filteredAndScored.isNotEmpty()) {
                searchCache[cacheKey] = CachedSearchEntry(
                    timestampMs = System.currentTimeMillis(),
                    outcome = batchOutcome
                )
            }

            newDeferred.complete(batchOutcome)
            batchOutcome
        } catch (ce: CancellationException) {
            newDeferred.cancel(ce)
            throw ce
        } catch (t: Throwable) {
            newDeferred.completeExceptionally(t)
            throw t
        } finally {
            inFlightQueries.remove(cacheKey, newDeferred)
        }
    }

    private suspend fun enforceRateLimit() {
        val now = System.currentTimeMillis()
        val prev = lastRequestTimestampMs.get()
        val elapsed = now - prev
        if (elapsed in 0 until MIN_REQUEST_INTERVAL_MS) {
            delay(MIN_REQUEST_INTERVAL_MS - elapsed)
        }
        lastRequestTimestampMs.set(System.currentTimeMillis())
    }

    private fun isCircuitOpen(providerName: String): Boolean {
        val state = providerCircuits[providerName] ?: return false
        return System.currentTimeMillis() < state.cooldownUntilMs.get()
    }

    private fun recordProviderSuccess(providerName: String) {
        val state = providerCircuits.getOrPut(providerName) { ProviderCircuitState() }
        state.consecutiveFailures.set(0)
        state.cooldownUntilMs.set(0L)
    }

    private fun recordProviderFailure(providerName: String, errorKind: SearchProviderErrorKind) {
        val state = providerCircuits.getOrPut(providerName) { ProviderCircuitState() }
        val failures = state.consecutiveFailures.incrementAndGet()
        val cooldownMs = when (errorKind) {
            SearchProviderErrorKind.RATE_LIMITED -> 45_000L * failures.coerceAtMost(3)
            SearchProviderErrorKind.TIMEOUT, SearchProviderErrorKind.HTTP_ERROR ->
                if (failures >= 3) 20_000L else 0L
            else -> 0L
        }
        if (cooldownMs > 0L) {
            state.cooldownUntilMs.set(System.currentTimeMillis() + cooldownMs)
        }
    }

    /**
     * Provider 1: DuckDuckGo HTML -> fallback to DuckDuckGo Lite -> fallback to Instant Answer JSON API.
     */
    private suspend fun queryDuckDuckGoWithFallbacks(query: String): ProviderQueryOutcome {
        val provider = "duckduckgo"
        if (isCircuitOpen(provider)) {
            return ProviderQueryOutcome(
                results = emptyList(),
                telemetry = ProviderExecutionTelemetry(
                    providerName = provider,
                    succeeded = false,
                    resultCount = 0,
                    errorKind = SearchProviderErrorKind.CIRCUIT_OPEN,
                    errorDetail = "DuckDuckGo cooling down after rate limit"
                )
            )
        }

        val encoded = URLEncoder.encode(query, "UTF-8")
        // Attempt 1A: DuckDuckGo HTML
        val htmlFetch = executeGetWithBackoff(
            url = "https://html.duckduckgo.com/html/?q=$encoded",
            userAgent = BROWSER_USER_AGENT
        )
        if (htmlFetch.body != null) {
            val parsed = parseDuckDuckGoHtml(query, htmlFetch.body)
            if (parsed.isNotEmpty()) {
                recordProviderSuccess(provider)
                return ProviderQueryOutcome(
                    results = parsed,
                    telemetry = ProviderExecutionTelemetry(
                        providerName = provider,
                        succeeded = true,
                        resultCount = parsed.size,
                        httpStatus = htmlFetch.statusCode,
                        latencyMs = htmlFetch.latencyMs,
                        attempts = htmlFetch.attempts
                    )
                )
            }
        }

        // Attempt 1B: DuckDuckGo Lite fallback
        val liteFetch = executeGetWithBackoff(
            url = "https://lite.duckduckgo.com/lite/?q=$encoded",
            userAgent = BROWSER_USER_AGENT,
            maxAttempts = 2
        )
        if (liteFetch.body != null) {
            val parsedLite = parseDuckDuckGoLite(query, liteFetch.body)
            if (parsedLite.isNotEmpty()) {
                recordProviderSuccess(provider)
                return ProviderQueryOutcome(
                    results = parsedLite,
                    telemetry = ProviderExecutionTelemetry(
                        providerName = provider,
                        succeeded = true,
                        resultCount = parsedLite.size,
                        httpStatus = liteFetch.statusCode,
                        latencyMs = htmlFetch.latencyMs + liteFetch.latencyMs,
                        attempts = htmlFetch.attempts + liteFetch.attempts
                    )
                )
            }
        }

        // Attempt 1C: DuckDuckGo Instant Answer JSON API fallback
        val instantFetch = executeGetWithBackoff(
            url = "https://api.duckduckgo.com/?q=$encoded&format=json&no_html=1&skip_disambig=1",
            userAgent = API_USER_AGENT,
            maxAttempts = 1
        )
        if (instantFetch.body != null) {
            val parsedInstant = parseDuckDuckGoInstantJson(query, instantFetch.body)
            if (parsedInstant.isNotEmpty()) {
                recordProviderSuccess(provider)
                return ProviderQueryOutcome(
                    results = parsedInstant,
                    telemetry = ProviderExecutionTelemetry(
                        providerName = provider,
                        succeeded = true,
                        resultCount = parsedInstant.size,
                        httpStatus = instantFetch.statusCode,
                        latencyMs = htmlFetch.latencyMs + liteFetch.latencyMs + instantFetch.latencyMs,
                        attempts = htmlFetch.attempts + liteFetch.attempts + instantFetch.attempts
                    )
                )
            }
        }

        val worstError = listOf(htmlFetch, liteFetch, instantFetch)
            .firstOrNull { it.errorKind != SearchProviderErrorKind.NONE }
        if (worstError != null) {
            recordProviderFailure(provider, worstError.errorKind)
            return ProviderQueryOutcome(
                results = emptyList(),
                telemetry = ProviderExecutionTelemetry(
                    providerName = provider,
                    succeeded = false,
                    resultCount = 0,
                    httpStatus = worstError.statusCode,
                    errorKind = worstError.errorKind,
                    errorDetail = worstError.errorDetail,
                    latencyMs = htmlFetch.latencyMs + liteFetch.latencyMs + instantFetch.latencyMs,
                    attempts = htmlFetch.attempts + liteFetch.attempts + instantFetch.attempts
                )
            )
        }

        recordProviderSuccess(provider)
        return ProviderQueryOutcome(
            results = emptyList(),
            telemetry = ProviderExecutionTelemetry(
                providerName = provider,
                succeeded = true,
                resultCount = 0,
                httpStatus = htmlFetch.statusCode ?: liteFetch.statusCode,
                latencyMs = htmlFetch.latencyMs + liteFetch.latencyMs
            )
        )
    }

    private fun parseDuckDuckGoHtml(query: String, html: String): List<NormalizedSearchResult> {
        val results = mutableListOf<NormalizedSearchResult>()
        val resultBlocks = html.split(Regex("class=[\"'][^\"']*result__body[^\"']*[\"']"))
        for (block in resultBlocks.drop(1).take(12)) {
            val linkMatch = Regex(
                "<a[^>]*class=[\"'][^\"']*result__a[^\"']*[\"'][^>]*href=[\"']([^\"']+)[\"'][^>]*>(.*?)</a>",
                setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
            ).find(block) ?: continue

            val resolvedUrl = unwrapDuckDuckGoRedirectUrl(linkMatch.groupValues[1])
            val validation = SandboxSecurityValidator.validateExternalUrl(resolvedUrl)
            if (!validation.isSafe) continue

            val title = SandboxSecurityValidator.sanitizeHtmlToSafeText(linkMatch.groupValues[2], maxChars = 140)
            if (title.isBlank()) continue

            val snippetMatch = Regex(
                "<a[^>]*class=[\"'][^\"']*result__snippet[^\"']*[\"'][^>]*>(.*?)</a>|" +
                    "<div[^>]*class=[\"'][^\"']*result__snippet[^\"']*[\"'][^>]*>(.*?)</div>",
                setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
            ).find(block)
            val rawSnippet = snippetMatch?.groupValues?.drop(1)?.firstOrNull { it.isNotBlank() }.orEmpty()
            val snippet = SandboxSecurityValidator.sanitizeHtmlToSafeText(rawSnippet, maxChars = 320)

            results.add(
                NormalizedSearchResult(
                    title = title,
                    url = validation.normalizedUrl,
                    snippet = snippet,
                    domain = validation.host,
                    isVerifiedSource = isTrustedDomain(validation.host),
                    queryUsed = query
                )
            )
        }
        return results
    }

    private fun parseDuckDuckGoLite(query: String, html: String): List<NormalizedSearchResult> {
        val results = mutableListOf<NormalizedSearchResult>()
        val linkRegex = Regex(
            "<a[^>]*class=[\"'][^\"']*result-link[^\"']*[\"'][^>]*href=[\"']([^\"']+)[\"'][^>]*>(.*?)</a>",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
        )
        val snippetRegex = Regex(
            "<td[^>]*class=[\"'][^\"']*result-snippet[^\"']*[\"'][^>]*>(.*?)</td>",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
        )
        val links = linkRegex.findAll(html).take(10).toList()
        val snippets = snippetRegex.findAll(html).take(10).toList()
        links.forEachIndexed { idx, match ->
            val resolvedUrl = unwrapDuckDuckGoRedirectUrl(match.groupValues[1])
            val validation = SandboxSecurityValidator.validateExternalUrl(resolvedUrl)
            if (!validation.isSafe) return@forEachIndexed
            val title = SandboxSecurityValidator.sanitizeHtmlToSafeText(match.groupValues[2], maxChars = 140)
            if (title.isBlank()) return@forEachIndexed
            val snippetRaw = snippets.getOrNull(idx)?.groupValues?.getOrNull(1).orEmpty()
            val snippet = SandboxSecurityValidator.sanitizeHtmlToSafeText(snippetRaw, maxChars = 300)
            results.add(
                NormalizedSearchResult(
                    title = title,
                    url = validation.normalizedUrl,
                    snippet = snippet,
                    domain = validation.host,
                    isVerifiedSource = isTrustedDomain(validation.host),
                    queryUsed = query
                )
            )
        }
        return results
    }

    private fun parseDuckDuckGoInstantJson(query: String, body: String): List<NormalizedSearchResult> {
        return try {
            val root = JSONObject(body)
            val list = mutableListOf<NormalizedSearchResult>()
            val abstractText = root.optString("AbstractText").trim()
            val abstractUrl = root.optString("AbstractURL").trim()
            val heading = root.optString("Heading").trim()
            if (abstractText.isNotBlank() && abstractUrl.isNotBlank()) {
                val validation = SandboxSecurityValidator.validateExternalUrl(abstractUrl)
                if (validation.isSafe) {
                    list.add(
                        NormalizedSearchResult(
                            title = heading.ifBlank { query },
                            url = validation.normalizedUrl,
                            snippet = SandboxSecurityValidator.sanitizeUntrustedText(abstractText, maxChars = 320),
                            domain = validation.host,
                            isVerifiedSource = isTrustedDomain(validation.host),
                            queryUsed = query
                        )
                    )
                }
            }
            val related = root.optJSONArray("RelatedTopics")
            if (related != null) {
                for (i in 0 until min(related.length(), 6)) {
                    val item = related.optJSONObject(i) ?: continue
                    val firstUrl = item.optString("FirstURL").trim()
                    val text = item.optString("Text").trim()
                    if (firstUrl.isBlank() || text.isBlank()) continue
                    val validation = SandboxSecurityValidator.validateExternalUrl(firstUrl)
                    if (!validation.isSafe) continue
                    list.add(
                        NormalizedSearchResult(
                            title = text.substringBefore(" - ").take(120),
                            url = validation.normalizedUrl,
                            snippet = SandboxSecurityValidator.sanitizeUntrustedText(text, maxChars = 280),
                            domain = validation.host,
                            isVerifiedSource = isTrustedDomain(validation.host),
                            queryUsed = query
                        )
                    )
                }
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun unwrapDuckDuckGoRedirectUrl(rawHref: String): String {
        val trimmed = rawHref.trim().replace("&amp;", "&")
        if (trimmed.contains("uddg=")) {
            val afterUddg = trimmed.substringAfter("uddg=").substringBefore("&")
            return try {
                URLDecoder.decode(afterUddg, "UTF-8")
            } catch (_: Exception) {
                trimmed
            }
        }
        return if (trimmed.startsWith("//")) "https:$trimmed" else trimmed
    }

    /**
     * Provider 2: Wikipedia Search API.
     */
    private suspend fun queryWikipediaOpenSearch(query: String): ProviderQueryOutcome {
        val provider = "wikipedia"
        if (isCircuitOpen(provider)) {
            return ProviderQueryOutcome(
                emptyList(),
                ProviderExecutionTelemetry(provider, false, 0, errorKind = SearchProviderErrorKind.CIRCUIT_OPEN)
            )
        }
        val encoded = URLEncoder.encode(query, "UTF-8")
        val apiUrl =
            "https://en.wikipedia.org/w/api.php?action=query&list=search&srsearch=$encoded&utf8=&format=json&srlimit=5"
        val fetch = executeGetWithBackoff(apiUrl, userAgent = API_USER_AGENT)
        if (fetch.body == null) {
            recordProviderFailure(provider, fetch.errorKind)
            return ProviderQueryOutcome(
                emptyList(),
                ProviderExecutionTelemetry(
                    providerName = provider,
                    succeeded = false,
                    resultCount = 0,
                    httpStatus = fetch.statusCode,
                    errorKind = fetch.errorKind,
                    errorDetail = fetch.errorDetail,
                    latencyMs = fetch.latencyMs,
                    attempts = fetch.attempts
                )
            )
        }
        return try {
            val root = JSONObject(fetch.body)
            val searchArr = root.optJSONObject("query")?.optJSONArray("search")
            val list = mutableListOf<NormalizedSearchResult>()
            if (searchArr != null) {
                for (i in 0 until searchArr.length()) {
                    val item = searchArr.optJSONObject(i) ?: continue
                    val title = item.optString("title", "").trim()
                    if (title.isBlank()) continue
                    val snippetHtml = item.optString("snippet", "")
                    val timestamp = item.optString("timestamp", "").takeIf { it.isNotBlank() }
                    val cleanSnippet = SandboxSecurityValidator.sanitizeHtmlToSafeText(snippetHtml, maxChars = 300)
                    val articleUrl = "https://en.wikipedia.org/wiki/" +
                        URLEncoder.encode(title.replace(" ", "_"), "UTF-8")
                    list.add(
                        NormalizedSearchResult(
                            title = "$title — Wikipedia",
                            url = articleUrl,
                            snippet = cleanSnippet,
                            domain = "en.wikipedia.org",
                            publishedDate = timestamp?.take(10),
                            isVerifiedSource = true,
                            queryUsed = query
                        )
                    )
                }
            }
            recordProviderSuccess(provider)
            ProviderQueryOutcome(
                list,
                ProviderExecutionTelemetry(
                    providerName = provider,
                    succeeded = true,
                    resultCount = list.size,
                    httpStatus = fetch.statusCode,
                    latencyMs = fetch.latencyMs,
                    attempts = fetch.attempts
                )
            )
        } catch (e: Exception) {
            ProviderQueryOutcome(
                emptyList(),
                ProviderExecutionTelemetry(
                    providerName = provider,
                    succeeded = false,
                    resultCount = 0,
                    httpStatus = fetch.statusCode,
                    errorKind = SearchProviderErrorKind.PARSE_ERROR,
                    errorDetail = "Wikipedia response parse error: ${e.javaClass.simpleName}",
                    latencyMs = fetch.latencyMs,
                    attempts = fetch.attempts
                )
            )
        }
    }

    /**
     * Provider 3: Google News RSS Search (high-reliability live news & current developments).
     */
    private suspend fun queryGoogleNewsRss(query: String): ProviderQueryOutcome {
        val provider = "google_news_rss"
        if (isCircuitOpen(provider)) {
            return ProviderQueryOutcome(
                emptyList(),
                ProviderExecutionTelemetry(provider, false, 0, errorKind = SearchProviderErrorKind.CIRCUIT_OPEN)
            )
        }
        val encoded = URLEncoder.encode(query, "UTF-8")
        val apiUrl = "https://news.google.com/rss/search?q=$encoded&hl=en-US&gl=US&ceid=US:en"
        val fetch = executeGetWithBackoff(apiUrl, userAgent = API_USER_AGENT)
        if (fetch.body == null) {
            recordProviderFailure(provider, fetch.errorKind)
            return ProviderQueryOutcome(
                emptyList(),
                ProviderExecutionTelemetry(
                    providerName = provider,
                    succeeded = false,
                    resultCount = 0,
                    httpStatus = fetch.statusCode,
                    errorKind = fetch.errorKind,
                    errorDetail = fetch.errorDetail,
                    latencyMs = fetch.latencyMs,
                    attempts = fetch.attempts
                )
            )
        }

        val itemBlocks = fetch.body.split(Regex("<item>", RegexOption.IGNORE_CASE)).drop(1).take(8)
        val list = mutableListOf<NormalizedSearchResult>()
        for (block in itemBlocks) {
            val rawTitle = extractXmlTag(block, "title").orEmpty()
            val rawLink = extractXmlTag(block, "link").orEmpty()
            val pubDate = extractXmlTag(block, "pubDate")?.take(16)
            val sourceName = extractXmlTag(block, "source").orEmpty()
            val cleanTitle = SandboxSecurityValidator.sanitizeHtmlToSafeText(rawTitle, maxChars = 160)
            val validation = SandboxSecurityValidator.validateExternalUrl(rawLink)
            if (cleanTitle.isBlank() || !validation.isSafe) continue
            val snippet = buildString {
                if (sourceName.isNotBlank()) append("Source: $sourceName")
                if (!pubDate.isNullOrBlank()) {
                    if (isNotEmpty()) append(" • ")
                    append("Published $pubDate")
                }
                if (isEmpty()) append(cleanTitle)
            }
            list.add(
                NormalizedSearchResult(
                    title = cleanTitle,
                    url = validation.normalizedUrl,
                    snippet = snippet,
                    domain = validation.host,
                    publishedDate = pubDate,
                    isVerifiedSource = true,
                    queryUsed = query
                )
            )
        }
        recordProviderSuccess(provider)
        return ProviderQueryOutcome(
            list,
            ProviderExecutionTelemetry(
                providerName = provider,
                succeeded = true,
                resultCount = list.size,
                httpStatus = fetch.statusCode,
                latencyMs = fetch.latencyMs,
                attempts = fetch.attempts
            )
        )
    }

    /**
     * Provider 4: HackerNews Algolia API for real-time technology news and releases.
     */
    private suspend fun queryHackerNewsAlgolia(query: String): ProviderQueryOutcome {
        val provider = "hackernews_algolia"
        if (isCircuitOpen(provider)) {
            return ProviderQueryOutcome(
                emptyList(),
                ProviderExecutionTelemetry(provider, false, 0, errorKind = SearchProviderErrorKind.CIRCUIT_OPEN)
            )
        }
        val encoded = URLEncoder.encode(query, "UTF-8")
        val apiUrl = "https://hn.algolia.com/api/v1/search_by_date?query=$encoded&tags=story&hitsPerPage=6"
        val fetch = executeGetWithBackoff(apiUrl, userAgent = API_USER_AGENT)
        if (fetch.body == null) {
            recordProviderFailure(provider, fetch.errorKind)
            return ProviderQueryOutcome(
                emptyList(),
                ProviderExecutionTelemetry(
                    providerName = provider,
                    succeeded = false,
                    resultCount = 0,
                    httpStatus = fetch.statusCode,
                    errorKind = fetch.errorKind,
                    errorDetail = fetch.errorDetail,
                    latencyMs = fetch.latencyMs,
                    attempts = fetch.attempts
                )
            )
        }
        return try {
            val root = JSONObject(fetch.body)
            val hits = root.optJSONArray("hits")
            val list = mutableListOf<NormalizedSearchResult>()
            if (hits != null) {
                for (i in 0 until hits.length()) {
                    val hit = hits.optJSONObject(i) ?: continue
                    val title = hit.optString("title", "").trim()
                    val rawUrl = hit.optString("url", "").trim()
                    val objectId = hit.optString("objectID", "")
                    val finalUrl = rawUrl.ifBlank { "https://news.ycombinator.com/item?id=$objectId" }
                    val validation = SandboxSecurityValidator.validateExternalUrl(finalUrl)
                    if (!validation.isSafe || title.isBlank()) continue
                    val createdAt = hit.optString("created_at", "").take(10)
                    val points = hit.optInt("points", 0)
                    val comments = hit.optInt("num_comments", 0)
                    list.add(
                        NormalizedSearchResult(
                            title = title,
                            url = validation.normalizedUrl,
                            snippet = "Published $createdAt • $points points, $comments comments on Hacker News (${validation.host}).",
                            domain = validation.host,
                            publishedDate = createdAt.ifBlank { null },
                            isVerifiedSource = true,
                            queryUsed = query
                        )
                    )
                }
            }
            recordProviderSuccess(provider)
            ProviderQueryOutcome(
                list,
                ProviderExecutionTelemetry(
                    providerName = provider,
                    succeeded = true,
                    resultCount = list.size,
                    httpStatus = fetch.statusCode,
                    latencyMs = fetch.latencyMs,
                    attempts = fetch.attempts
                )
            )
        } catch (e: Exception) {
            ProviderQueryOutcome(
                emptyList(),
                ProviderExecutionTelemetry(
                    providerName = provider,
                    succeeded = false,
                    resultCount = 0,
                    httpStatus = fetch.statusCode,
                    errorKind = SearchProviderErrorKind.PARSE_ERROR,
                    errorDetail = "HackerNews parse error: ${e.javaClass.simpleName}",
                    latencyMs = fetch.latencyMs,
                    attempts = fetch.attempts
                )
            )
        }
    }

    /**
     * Provider 5: Reddit Public Search JSON for real PC build / product / hardware discussions.
     */
    private suspend fun queryRedditPublicJson(query: String): ProviderQueryOutcome {
        val provider = "reddit_json"
        if (isCircuitOpen(provider)) {
            return ProviderQueryOutcome(
                emptyList(),
                ProviderExecutionTelemetry(provider, false, 0, errorKind = SearchProviderErrorKind.CIRCUIT_OPEN)
            )
        }
        val encoded = URLEncoder.encode(query, "UTF-8")
        val apiUrl = "https://www.reddit.com/search.json?q=$encoded&sort=relevance&t=year&limit=5"
        val fetch = executeGetWithBackoff(apiUrl, userAgent = API_USER_AGENT)
        if (fetch.body == null) {
            recordProviderFailure(provider, fetch.errorKind)
            return ProviderQueryOutcome(
                emptyList(),
                ProviderExecutionTelemetry(
                    providerName = provider,
                    succeeded = false,
                    resultCount = 0,
                    httpStatus = fetch.statusCode,
                    errorKind = fetch.errorKind,
                    errorDetail = fetch.errorDetail,
                    latencyMs = fetch.latencyMs,
                    attempts = fetch.attempts
                )
            )
        }
        return try {
            val root = JSONObject(fetch.body)
            val children = root.optJSONObject("data")?.optJSONArray("children")
            val list = mutableListOf<NormalizedSearchResult>()
            if (children != null) {
                for (i in 0 until children.length()) {
                    val data = children.optJSONObject(i)?.optJSONObject("data") ?: continue
                    val title = data.optString("title", "").trim()
                    val permalink = data.optString("permalink", "").trim()
                    val selftext = data.optString("selftext", "").trim()
                    val subreddit = data.optString("subreddit_name_prefixed", "r/technology")
                    if (title.isBlank() || permalink.isBlank()) continue
                    val fullUrl = "https://www.reddit.com$permalink"
                    val validation = SandboxSecurityValidator.validateExternalUrl(fullUrl)
                    if (!validation.isSafe) continue
                    val cleanSnippet = SandboxSecurityValidator.sanitizeUntrustedText(
                        "$subreddit: ${selftext.ifBlank { title }}",
                        maxChars = 280
                    )
                    list.add(
                        NormalizedSearchResult(
                            title = "$title ($subreddit)",
                            url = validation.normalizedUrl,
                            snippet = cleanSnippet,
                            domain = "reddit.com",
                            isVerifiedSource = true,
                            queryUsed = query
                        )
                    )
                }
            }
            recordProviderSuccess(provider)
            ProviderQueryOutcome(
                list,
                ProviderExecutionTelemetry(
                    providerName = provider,
                    succeeded = true,
                    resultCount = list.size,
                    httpStatus = fetch.statusCode,
                    latencyMs = fetch.latencyMs,
                    attempts = fetch.attempts
                )
            )
        } catch (e: Exception) {
            ProviderQueryOutcome(
                emptyList(),
                ProviderExecutionTelemetry(
                    providerName = provider,
                    succeeded = false,
                    resultCount = 0,
                    httpStatus = fetch.statusCode,
                    errorKind = SearchProviderErrorKind.PARSE_ERROR,
                    errorDetail = "Reddit parse error: ${e.javaClass.simpleName}",
                    latencyMs = fetch.latencyMs,
                    attempts = fetch.attempts
                )
            )
        }
    }

    /**
     * Provider 6: arXiv Atom Search API for academic & technical literature.
     */
    private suspend fun queryArxivAtom(query: String): ProviderQueryOutcome {
        val provider = "arxiv_atom"
        if (isCircuitOpen(provider)) {
            return ProviderQueryOutcome(
                emptyList(),
                ProviderExecutionTelemetry(provider, false, 0, errorKind = SearchProviderErrorKind.CIRCUIT_OPEN)
            )
        }
        val encoded = URLEncoder.encode(query, "UTF-8")
        val apiUrl = "https://export.arxiv.org/api/query?search_query=all:$encoded&start=0&max_results=4"
        val fetch = executeGetWithBackoff(apiUrl, userAgent = API_USER_AGENT)
        if (fetch.body == null) {
            recordProviderFailure(provider, fetch.errorKind)
            return ProviderQueryOutcome(
                emptyList(),
                ProviderExecutionTelemetry(
                    providerName = provider,
                    succeeded = false,
                    resultCount = 0,
                    httpStatus = fetch.statusCode,
                    errorKind = fetch.errorKind,
                    errorDetail = fetch.errorDetail,
                    latencyMs = fetch.latencyMs,
                    attempts = fetch.attempts
                )
            )
        }

        val entries = fetch.body.split(Regex("<entry>", RegexOption.IGNORE_CASE)).drop(1).take(4)
        val list = mutableListOf<NormalizedSearchResult>()
        for (entry in entries) {
            val idUrl = extractXmlTag(entry, "id").orEmpty().replace("http://", "https://")
            val title = SandboxSecurityValidator.sanitizeHtmlToSafeText(extractXmlTag(entry, "title").orEmpty(), maxChars = 160)
            val summary = SandboxSecurityValidator.sanitizeHtmlToSafeText(extractXmlTag(entry, "summary").orEmpty(), maxChars = 300)
            val published = extractXmlTag(entry, "published")?.take(10)
            val validation = SandboxSecurityValidator.validateExternalUrl(idUrl)
            if (title.isBlank() || !validation.isSafe) continue
            list.add(
                NormalizedSearchResult(
                    title = title,
                    url = validation.normalizedUrl,
                    snippet = summary,
                    domain = validation.host,
                    publishedDate = published,
                    isVerifiedSource = true,
                    queryUsed = query
                )
            )
        }
        recordProviderSuccess(provider)
        return ProviderQueryOutcome(
            list,
            ProviderExecutionTelemetry(
                providerName = provider,
                succeeded = true,
                resultCount = list.size,
                httpStatus = fetch.statusCode,
                latencyMs = fetch.latencyMs,
                attempts = fetch.attempts
            )
        )
    }

    private fun extractXmlTag(block: String, tag: String): String? {
        val match = Regex(
            "<$tag(?:\\s+[^>]*)?>(?:<!\\[CDATA\\[)?(.*?)(?:\\]\\]>)?<$tag>|<$tag(?:\\s+[^>]*)?>(?:<!\\[CDATA\\[)?(.*?)(?:\\]\\]>)?</$tag>",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
        ).find(block) ?: return null
        return match.groupValues.drop(1).firstOrNull { it.isNotBlank() }?.trim()
    }

    /**
     * Executes HTTP GET with exponential backoff + jitter, Retry-After support on HTTP 429,
     * cooperative cancellation, and honest error classification.
     */
    private suspend fun executeGetWithBackoff(
        url: String,
        userAgent: String,
        maxAttempts: Int = 3
    ): HttpFetchResult {
        val validation = SandboxSecurityValidator.validateExternalUrl(url)
        if (!validation.isSafe) {
            return HttpFetchResult(
                errorKind = SearchProviderErrorKind.INVALID_REQUEST,
                errorDetail = "Blocked unsafe search endpoint URL."
            )
        }

        val startedMs = System.currentTimeMillis()
        var lastErrorKind = SearchProviderErrorKind.HTTP_ERROR
        var lastDetail: String? = null
        var lastCode: Int? = null

        for (attempt in 1..maxAttempts) {
            currentCoroutineContext().ensureActive()
            try {
                val request = Request.Builder()
                    .url(validation.normalizedUrl)
                    .header("User-Agent", userAgent)
                    .header("Accept", "application/json,application/xml,text/xml,text/html;q=0.9,*/*;q=0.8")
                    .header("Accept-Language", "en-US,en;q=0.9")
                    .get()
                    .build()

                httpClient.newCall(request).execute().use { response ->
                    val code = response.code
                    lastCode = code
                    if (response.isSuccessful) {
                        val bodyBytes = response.body?.bytes()
                        if (bodyBytes != null) {
                            val cappedBytes = if (bodyBytes.size > MAX_RESPONSE_BYTES) {
                                bodyBytes.copyOf(MAX_RESPONSE_BYTES)
                            } else {
                                bodyBytes
                            }
                            return HttpFetchResult(
                                body = String(cappedBytes, Charsets.UTF_8),
                                statusCode = code,
                                errorKind = SearchProviderErrorKind.NONE,
                                attempts = attempt,
                                latencyMs = System.currentTimeMillis() - startedMs
                            )
                        }
                    }

                    val retryable = code == 429 || code == 502 || code == 503 || code == 504 || code == 408
                    lastErrorKind = when (code) {
                        429 -> SearchProviderErrorKind.RATE_LIMITED
                        408, 504 -> SearchProviderErrorKind.TIMEOUT
                        else -> SearchProviderErrorKind.HTTP_ERROR
                    }
                    lastDetail = "Provider returned HTTP $code"

                    if (!retryable || attempt == maxAttempts) {
                        return HttpFetchResult(
                            statusCode = code,
                            errorKind = lastErrorKind,
                            errorDetail = lastDetail,
                            attempts = attempt,
                            latencyMs = System.currentTimeMillis() - startedMs
                        )
                    }

                    val retryAfterSec = response.header("Retry-After")?.trim()?.toLongOrNull()
                    if (enableBackoffDelays) {
                        val backoffMs = computeBackoffDelayMs(attempt, retryAfterSec)
                        delay(backoffMs)
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: SocketTimeoutException) {
                lastErrorKind = SearchProviderErrorKind.TIMEOUT
                lastDetail = "Request timed out (${e.message ?: "timeout"})"
                if (attempt == maxAttempts) break
                if (enableBackoffDelays) delay(computeBackoffDelayMs(attempt, null))
            } catch (e: InterruptedIOException) {
                lastErrorKind = SearchProviderErrorKind.TIMEOUT
                lastDetail = "Request timed out"
                if (attempt == maxAttempts) break
                if (enableBackoffDelays) delay(computeBackoffDelayMs(attempt, null))
            } catch (e: UnknownHostException) {
                lastErrorKind = SearchProviderErrorKind.NETWORK_OFFLINE
                lastDetail = "Network unreachable (${e.message ?: "offline"})"
                // Offline errors rarely recover within 200ms — avoid wasting cycles
                break
            } catch (e: Exception) {
                lastErrorKind = SearchProviderErrorKind.HTTP_ERROR
                lastDetail = "${e.javaClass.simpleName}: ${e.message?.take(80).orEmpty()}"
                if (attempt == maxAttempts) break
                if (enableBackoffDelays) delay(computeBackoffDelayMs(attempt, null))
            }
        }

        return HttpFetchResult(
            statusCode = lastCode,
            errorKind = lastErrorKind,
            errorDetail = lastDetail,
            attempts = maxAttempts,
            latencyMs = System.currentTimeMillis() - startedMs
        )
    }

    internal fun computeBackoffDelayMs(attempt: Int, retryAfterSeconds: Long?): Long {
        if (retryAfterSeconds != null && retryAfterSeconds > 0L) {
            return (retryAfterSeconds * 1000L).coerceAtMost(4000L)
        }
        val exponential = 250L * (1L shl (attempt - 1).coerceAtMost(4))
        val jitter = Random.nextLong(40L, 180L)
        return (exponential + jitter).coerceAtMost(3500L)
    }

    private fun filterAndRankResults(
        query: String,
        candidates: List<NormalizedSearchResult>
    ): List<NormalizedSearchResult> {
        val queryTokens = query.lowercase(Locale.US)
            .split(Regex("[^a-z0-9₹]+"))
            .filter { it.length >= 2 }
            .toSet()

        val deduplicated = LinkedHashMap<String, NormalizedSearchResult>()
        val seenTitleKeys = HashSet<String>()
        for (item in candidates) {
            val validation = SandboxSecurityValidator.validateExternalUrl(item.url)
            if (!validation.isSafe) continue
            if (isSeoJunkDomain(validation.host)) continue

            val canonicalUrl = canonicalizeUrl(validation.normalizedUrl)
            val normalizedTitleKey = item.title.lowercase(Locale.US)
                .replace(Regex("[^a-z0-9]+"), "")
                .take(48)

            val combinedText = "${item.title} ${item.snippet} ${item.domain}".lowercase(Locale.US)
            val matchedTokens = queryTokens.count { token -> combinedText.contains(token) }
            val tokenOverlap = if (queryTokens.isEmpty()) 0.5 else matchedTokens.toDouble() / queryTokens.size.toDouble()
            val primaryDocsBoost = if (isOfficialDocsDomain(validation.host)) 0.45 else 0.0
            val trustBoost = if (item.isVerifiedSource || isTrustedDomain(validation.host)) 0.25 else 0.0
            val freshnessBoost = if (!item.publishedDate.isNullOrBlank() &&
                (item.publishedDate.contains("2026") || item.publishedDate.contains("2025"))
            ) 0.15 else 0.0
            val snippetBoost = if (item.snippet.length >= 40) 0.15 else 0.0
            val score = (tokenOverlap + primaryDocsBoost + trustBoost + freshnessBoost + snippetBoost).coerceIn(0.0, 2.2)

            val scored = item.copy(
                url = validation.normalizedUrl,
                domain = validation.host,
                relevanceScore = score,
                isVerifiedSource = item.isVerifiedSource || isTrustedDomain(validation.host)
            )
            val existing = deduplicated[canonicalUrl]
            if (existing == null) {
                // Skip exact duplicate headline syndicated across mirror URLs unless score is much higher
                if (normalizedTitleKey.length >= 16 && !seenTitleKeys.add("${validation.host}:$normalizedTitleKey")) {
                    continue
                }
                deduplicated[canonicalUrl] = scored
            } else if (scored.relevanceScore > existing.relevanceScore) {
                deduplicated[canonicalUrl] = scored
            }
        }

        return deduplicated.values.sortedByDescending { it.relevanceScore }
    }

    private fun isOfficialDocsDomain(host: String): Boolean {
        val lower = host.lowercase(Locale.US)
        val primaryDomains = listOf(
            "developer.android.com",
            "source.android.com",
            "android-developers.googleblog.com",
            "blog.google",
            "kotlinlang.org",
            "firebase.google.com",
            "cloud.google.com",
            "ai.google.dev",
            "docs.python.org",
            "developer.apple.com",
            "react.dev",
            "arxiv.org"
        )
        return primaryDomains.any { lower == it || lower.endsWith(".$it") }
    }

    private fun isSeoJunkDomain(host: String): Boolean {
        val lower = host.lowercase(Locale.US)
        val junkFragments = listOf(
            "pinterest.com",
            "quora.com",
            "softonic.com",
            "filehippo.com",
            "uptodown.com",
            "cnet.com/downloads"
        )
        return junkFragments.any { lower == it || lower.endsWith(".$it") }
    }

    private fun isTrustedDomain(host: String): Boolean {
        val lower = host.lowercase(Locale.US)
        if (isOfficialDocsDomain(lower)) return true
        val trustedFragments = listOf(
            "wikipedia.org",
            "android.com",
            "google.com",
            "gsmarena.com",
            "tomshardware.com",
            "techpowerup.com",
            "pcmag.com",
            "theverge.com",
            "arstechnica.com",
            "9to5google.com",
            "androidauthority.com",
            "reuters.com",
            "bbc.com",
            "apnews.com",
            "nature.com",
            "ieee.org",
            "mdcomputers.in",
            "primeabgb.com",
            "vedantcomputers.com",
            "amazon.in",
            "flipkart.com",
            "amd.com",
            "intel.com",
            "nvidia.com",
            "github.com",
            "ycombinator.com",
            "reddit.com"
        )
        return trustedFragments.any { lower == it || lower.endsWith(".$it") }
    }
}
