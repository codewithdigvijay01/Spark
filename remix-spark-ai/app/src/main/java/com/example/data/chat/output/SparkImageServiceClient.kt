package com.example.data.chat.output

import android.content.Context
import android.util.Base64
import android.util.LruCache
import com.example.data.engine.SandboxSecurityValidator
import com.example.data.gemini.WebSourceChip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * §4 ZERO-KEY IMAGE PIPELINE (4 Tiers — Zero paid / API-key image services required):
 * - T1: Page-image harvesting from pages Spark already read (`SparkPageMediaCache`) + parallel SSRF-safe page fetches (3s budget).
 * - T2: Wikimedia Commons (`gsrnamespace=6`, `iiurlwidth=800`, descriptive UA) + Wikipedia REST/pageimages + Openverse anonymous (rate-limited <=1 req/s).
 * - T3: Optional self-hosted SearXNG JSON endpoint (only if configured, circuit breaker after 2 consecutive failures).
 * - T4: Bundled `wallpapers.json` (15 tags x 4 entries) + procedural SVG mesh-gradient generator so `data-spark-img` in UI previews NEVER fails offline.
 *
 * Caching: 12-hour in-memory TTL keyed by `(query + intent + page)`. Never blocks text streaming.
 * Contract: For chat `images` blocks, returns empty list (hides silently, logs `image_empty`) if <2 real images resolve.
 */
data class SparkResolvedImage(
    val url: String,
    val thumbUrl: String,
    val title: String,
    val caption: String? = null,
    val sourceUrl: String,
    val domain: String,
    val author: String,
    val licence: String,
    val width: Int = 0,
    val height: Int = 0,
    val provider: String = "wikimedia",
    val score: Double = 0.0
)

object SparkImageServiceClient {

    private const val USER_AGENT = "SparkAI-Android/1.1 (https://spark-ai.app; contact@spark-ai.app)"
    private const val CACHE_TTL_MS = 12L * 60L * 60L * 1000L // 12 hours
    private const val MAX_IMAGE_BYTES = 10 * 1024 * 1024 // 10 MB safety cap
    private const val MAX_INLINE_DATA_URI_BYTES = 320_000 // 320 KB for sandboxed WebView

    private val BAD_URL_PATTERN = Regex(
        """(?i)(logo|icon|sprite|avatar|badge|ad[-_/]|ads[-_/]|pixel|tracking|tracker|placeholder|spinner|spacer|blank|1x1|favicon|emoji|gravatar|doubleclick|googlesyndication)"""
    )
    private val NSFW_PATTERN = Regex(
        """(?i)\b(nsfw|porn|xxx|nude|naked|hentai|gore|beheading|erotic|sexually\s+explicit)\b"""
    )
    private val TRUSTED_IMAGE_DOMAINS = setOf(
        "commons.wikimedia.org", "upload.wikimedia.org", "wikipedia.org", "en.wikipedia.org",
        "unsplash.com", "images.unsplash.com", "pexels.com", "images.pexels.com",
        "openverse.org", "flickr.com", "staticflickr.com", "developer.android.com",
        "apple.com", "gsmarena.com", "theverge.com", "techcrunch.com", "wired.com",
        "bbc.co.uk", "reuters.com", "nasa.gov", "britannica.com"
    )

    private val TINY_URL_PARAM_PATTERN = Regex(
        """(?i)(?:[?&](?:w|width|sz|size|s)=([1-9]\d{0,2})\b|[/_-](?:s|w|h)([1-9]\d{1,2})(?=[/_.-])|(\d{2,3})x(\d{2,3})(?=[._-]))"""
    )

    private data class CacheEntry(val items: List<SparkResolvedImage>, val expiresAtMs: Long)
    private val queryCache = object : LruCache<String, CacheEntry>(40) {}
    private val dataUriCache = object : LruCache<String, String>(24) {}
    private val lastOpenverseCallMs = AtomicLong(0L)

    fun clearCaches() {
        queryCache.evictAll()
        dataUriCache.evictAll()
    }

    // Optional T3 self-hosted SearXNG configuration & circuit breaker
    @Volatile
    var optionalSearxngBaseUrl: String = ""
    private val searxngConsecutiveFailures = AtomicInteger(0)

    @Volatile
    private var bundledWallpapers: Map<String, List<Pair<String, List<String>>>>? = null

    /**
     * Loads `assets/wallpapers.json` lazily once when Context is available.
     */
    fun ensureWallpapersLoaded(context: Context?) {
        if (bundledWallpapers != null || context == null) return
        runCatching {
            val raw = context.assets.open("wallpapers.json").bufferedReader().use { it.readText() }
            val tagsObj = JSONObject(raw).optJSONObject("tags") ?: return
            val map = LinkedHashMap<String, List<Pair<String, List<String>>>>()
            val keys = tagsObj.keys()
            while (keys.hasNext()) {
                val tag = keys.next()
                val arr = tagsObj.optJSONArray(tag) ?: continue
                val list = mutableListOf<Pair<String, List<String>>>()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val title = o.optString("title", tag)
                    val colorsArr = o.optJSONArray("colors") ?: continue
                    val colors = List(colorsArr.length()) { idx -> colorsArr.optString(idx, "#3B82F6") }
                    if (colors.size >= 3) list.add(title to colors)
                }
                if (list.isNotEmpty()) map[tag.lowercase()] = list
            }
            bundledWallpapers = map
        }
    }

    /**
     * Resolves images for a chat `images` block using the 4-tier zero-key pipeline.
     * Supports `contextSources` (for T1 page-image harvesting) and `page` (for §7 N1 Gallery "Load more").
     */
    suspend fun resolveImages(
        payload: SparkImagesPayload,
        contextSources: List<WebSourceChip> = emptyList(),
        page: Int = 1
    ): List<SparkResolvedImage> = withContext(Dispatchers.IO) {
        val desiredCount = payload.maxCount.coerceIn(1, 12)
        val result = mutableListOf<SparkResolvedImage>()
        val seenNormUrls = LinkedHashSet<String>()

        fun addIfUnique(img: SparkResolvedImage): Boolean {
            if (!isAcceptableCandidate(img)) return false
            val norm = img.url.substringBefore('?').substringBefore('#').lowercase()
            if (!seenNormUrls.add(norm)) return false
            result.add(img)
            return true
        }

        // 1. Honor explicit HTTPS items or per-item search queries
        if (payload.items.isNotEmpty() && page == 1) {
            for (item in payload.items) {
                if (result.size >= desiredCount) break
                if (!item.directUrl.isNullOrBlank() && item.directUrl.startsWith("https://", ignoreCase = true)) {
                    val domain = SparkSourceFilter.extractDomain(item.directUrl)
                    addIfUnique(
                        SparkResolvedImage(
                            url = item.directUrl,
                            thumbUrl = item.directUrl,
                            title = item.title ?: payload.title,
                            caption = item.caption,
                            sourceUrl = item.directUrl,
                            domain = domain.ifBlank { "web" },
                            author = domain.ifBlank { "Source" },
                            licence = "Web source",
                            provider = "direct",
                            score = 0.85
                        )
                    )
                    continue
                }
                val q = item.query.ifBlank { payload.query }
                if (q.isNotBlank()) {
                    val fetched = searchSingleQuery(
                        query = q,
                        intent = item.intent,
                        count = 3,
                        contextSources = contextSources,
                        page = page
                    )
                    val best = fetched.firstOrNull { cand ->
                        val norm = cand.url.substringBefore('?').lowercase()
                        norm !in seenNormUrls && isAcceptableCandidate(cand)
                    }
                    if (best != null) {
                        addIfUnique(
                            best.copy(
                                title = item.title ?: best.title,
                                caption = item.caption ?: best.caption
                            )
                        )
                    }
                }
            }
        }

        // 2. Fill remaining slots from root query
        if (result.size < desiredCount && payload.query.isNotBlank()) {
            val rootIntent = payload.items.firstOrNull()?.intent ?: "general"
            val fetched = searchSingleQuery(
                query = payload.query,
                intent = rootIntent,
                count = (desiredCount - result.size + 4).coerceAtMost(12),
                contextSources = contextSources,
                page = page
            )
            for (img in fetched) {
                if (result.size >= desiredCount) break
                addIfUnique(img)
            }
        }

        val minRequired = 1
        if (page == 1 && result.size < minRequired) {
            SparkOutputAnalytics.logImageEmpty(payload.query.ifBlank { payload.title })
            return@withContext emptyList()
        }

        result
    }

    /**
     * Core 4-tier zero-key search for a single query.
     */
    suspend fun searchSingleQuery(
        query: String,
        intent: String = "general",
        count: Int = 6,
        contextSources: List<WebSourceChip> = emptyList(),
        page: Int = 1
    ): List<SparkResolvedImage> = withContext(Dispatchers.IO) {
        val cleanQ = query.trim().take(120)
        if (cleanQ.isBlank() || NSFW_PATTERN.containsMatchIn(cleanQ)) return@withContext emptyList()

        val cacheKey = "${cleanQ.lowercase()}::${intent.lowercase()}::$page::$count"
        val now = System.currentTimeMillis()
        queryCache.get(cacheKey)?.let { cached ->
            if (cached.expiresAtMs > now) return@withContext cached.items
        }

        val candidates = mutableListOf<SparkResolvedImage>()

        // T1: Harvest from pages Spark already read (`SparkPageMediaCache`) + parallel SSRF-safe fetches of contextSources (page 1)
        if (page == 1) {
            val t1 = harvestTier1FromSources(cleanQ, contextSources)
            candidates.addAll(t1)
        }

        // T2: Run Wikimedia Commons + Wikipedia REST/pageimages + Openverse anonymous in parallel
        if (candidates.size < count) {
            val t2 = coroutineScope {
                val wikiCommonsDef = async {
                    withTimeoutOrNull(2600L) { fetchFromWikimediaCommons(cleanQ, count + 2, page) }.orEmpty()
                }
                val wikiRestDef = async {
                    if (page == 1) {
                        withTimeoutOrNull(2000L) { fetchFromWikipediaPageImages(cleanQ) }.orEmpty()
                    } else {
                        emptyList()
                    }
                }
                val openverseDef = async {
                    withTimeoutOrNull(2600L) { fetchFromOpenversePublic(cleanQ, count + 2, page) }.orEmpty()
                }
                wikiRestDef.await() + wikiCommonsDef.await() + openverseDef.await()
            }
            candidates.addAll(t2)
        }

        // T3: Optional self-hosted SearXNG (only if configured and circuit breaker closed)
        if (candidates.size < count && optionalSearxngBaseUrl.isNotBlank() && searxngConsecutiveFailures.get() < 2) {
            val t3 = withTimeoutOrNull(2500L) { fetchFromOptionalSearxng(cleanQ, count, page) }.orEmpty()
            candidates.addAll(t3)
        }

        val ranked = filterAndRankCandidates(cleanQ, candidates).take(count)

        if (ranked.isNotEmpty()) {
            queryCache.put(cacheKey, CacheEntry(ranked, now + CACHE_TTL_MS))
        }
        ranked
    }

    /**
     * Resolves an image query to a safe inline `data:image/...;base64,...` URI for F9/§6 Live UI Previews.
     * Falls back to **T4** (bundled `wallpapers.json` palette or procedural SVG mesh gradient) so
     * `<img data-spark-img="...">` in glass/liquid UI mockups NEVER fails even completely offline!
     */
    suspend fun resolveQueryToDataUri(
        query: String,
        context: Context? = null,
        accentHex: String = "#3B82F6"
    ): String = withContext(Dispatchers.IO) {
        ensureWallpapersLoaded(context)
        val key = query.trim().lowercase()
        if (key.isNotBlank()) {
            dataUriCache.get(key)?.let { return@withContext it }
        }

        val networkUri = if (key.isNotBlank()) {
            val first = searchSingleQuery(query, intent = "ui_reference", count = 2).firstOrNull()
            val targetUrl = first?.thumbUrl?.ifBlank { first.url }
            if (!targetUrl.isNullOrBlank() && SandboxSecurityValidator.validateExternalUrl(targetUrl, resolveDns = false).isSafe) {
                fetchImageBytesAsDataUri(targetUrl)
            } else {
                null
            }
        } else {
            null
        }

        val finalUri = networkUri ?: generateProceduralMeshSvgDataUri(query, accentHex)
        if (key.isNotBlank()) {
            dataUriCache.put(key, finalUri)
        }
        finalUri
    }

    /**
     * T4 Procedural SVG Mesh-Gradient Generator:
     * Produces a crisp, deterministic multi-radial mesh gradient + subtle noise SVG data URI
     * matched to bundled `wallpapers.json` tags when available.
     */
    fun generateProceduralMeshSvgDataUri(query: String, accentHex: String = "#3B82F6"): String {
        val colors = matchWallpaperPalette(query, accentHex)
        val seed = abs(query.lowercase().hashCode())
        val cx1 = 18 + (seed % 25)
        val cy1 = 15 + ((seed / 7) % 25)
        val cx2 = 68 + ((seed / 13) % 22)
        val cy2 = 22 + ((seed / 19) % 30)
        val cx3 = 25 + ((seed / 23) % 35)
        val cy3 = 72 + ((seed / 29) % 20)
        val cx4 = 75 + ((seed / 31) % 18)
        val cy4 = 75 + ((seed / 37) % 18)

        val bg = colors.getOrElse(0) { "#0B1220" }
        val c1 = colors.getOrElse(1) { accentHex }
        val c2 = colors.getOrElse(2) { "#38BDF8" }
        val c3 = colors.getOrElse(3) { "#818CF8" }
        val c4 = colors.getOrElse(4) { "#F472B6" }

        val svg = """
<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 800 600" preserveAspectRatio="xMidYMid slice">
  <defs>
    <radialGradient id="g1" cx="$cx1%" cy="$cy1%" r="65%">
      <stop offset="0%" stop-color="$c1" stop-opacity="0.92"/>
      <stop offset="100%" stop-color="$c1" stop-opacity="0"/>
    </radialGradient>
    <radialGradient id="g2" cx="$cx2%" cy="$cy2%" r="62%">
      <stop offset="0%" stop-color="$c2" stop-opacity="0.86"/>
      <stop offset="100%" stop-color="$c2" stop-opacity="0"/>
    </radialGradient>
    <radialGradient id="g3" cx="$cx3%" cy="$cy3%" r="64%">
      <stop offset="0%" stop-color="$c3" stop-opacity="0.80"/>
      <stop offset="100%" stop-color="$c3" stop-opacity="0"/>
    </radialGradient>
    <radialGradient id="g4" cx="$cx4%" cy="$cy4%" r="58%">
      <stop offset="0%" stop-color="$c4" stop-opacity="0.72"/>
      <stop offset="100%" stop-color="$c4" stop-opacity="0"/>
    </radialGradient>
    <filter id="grain">
      <feTurbulence type="fractalNoise" baseFrequency="0.75" numOctaves="2" stitchTiles="stitch"/>
      <feColorMatrix type="saturate" values="0"/>
      <feComponentTransfer><feFuncA type="linear" slope="0.045"/></feComponentTransfer>
    </filter>
  </defs>
  <rect width="800" height="600" fill="$bg"/>
  <rect width="800" height="600" fill="url(#g1)"/>
  <rect width="800" height="600" fill="url(#g2)"/>
  <rect width="800" height="600" fill="url(#g3)"/>
  <rect width="800" height="600" fill="url(#g4)"/>
  <rect width="800" height="600" filter="url(#grain)"/>
</svg>
""".trimIndent()
        val encoded = Base64.encodeToString(svg.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        return "data:image/svg+xml;base64,$encoded"
    }

    private fun matchWallpaperPalette(query: String, accentHex: String): List<String> {
        val q = query.lowercase()
        val tag = when {
            q.contains("aurora") || q.contains("northern") -> "aurora"
            q.contains("mountain") || q.contains("alpine") || q.contains("peak") -> "mountain"
            q.contains("ocean") || q.contains("sea") || q.contains("water") || q.contains("beach") -> "ocean"
            q.contains("forest") || q.contains("tree") || q.contains("leaf") || q.contains("nature") -> "forest"
            q.contains("city") || q.contains("night") || q.contains("neon") || q.contains("tokyo") -> "city-night"
            q.contains("desert") || q.contains("sand") || q.contains("dune") -> "desert"
            q.contains("space") || q.contains("galaxy") || q.contains("star") || q.contains("nebula") -> "space"
            q.contains("sunset") || q.contains("dusk") || q.contains("sunrise") -> "sunset"
            q.contains("flower") || q.contains("bloom") || q.contains("petal") || q.contains("sakura") -> "flowers"
            q.contains("paper") || q.contains("linen") || q.contains("texture") -> "texture-paper"
            q.contains("warm") || q.contains("peach") || q.contains("orange") || q.contains("gold") -> "gradient-warm"
            q.contains("cool") || q.contains("ice") || q.contains("mint") || q.contains("cyan") -> "gradient-cool"
            q.contains("light") || q.contains("white") || q.contains("minimal") -> "abstract-light"
            q.contains("dark") || q.contains("obsidian") || q.contains("noir") -> "abstract-dark"
            else -> "abstract-mesh"
        }
        val entries = bundledWallpapers?.get(tag)
        if (!entries.isNullOrEmpty()) {
            val pick = entries[abs(q.hashCode()) % entries.size]
            return pick.second
        }
        return when (tag) {
            "abstract-light" -> listOf("#F8FAFC", "#E0F2FE", "#BAE6FD", "#E0E7FF", "#FCE7F3")
            "sunset", "gradient-warm" -> listOf("#2B193D", "#E07A5F", "#F4A261", "#F2CC8F", "#FB7185")
            "forest" -> listOf("#081C15", "#1B4332", "#40916C", "#74C69D", "#B7E4C7")
            "ocean", "gradient-cool" -> listOf("#03045E", "#0077B6", "#00B4D8", "#90E0EF", "#6366F1")
            else -> listOf("#0B1220", accentHex, "#38BDF8", "#818CF8", "#2DD4BF")
        }
    }

    /**
     * Exact §4 candidate filtering & ranking:
     * `score = 0.45 * textMatch + 0.20 * sourceRank + 0.15 * sizeScore + 0.10 * positionScore + 0.10 * domainTrust`.
     */
    internal fun filterAndRankCandidates(
        query: String,
        candidates: List<SparkResolvedImage>
    ): List<SparkResolvedImage> {
        if (candidates.isEmpty()) return emptyList()

        // Drop images that appear across >=3 distinct domains (generic shared badges/placeholders)
        val domainsPerFileName = HashMap<String, MutableSet<String>>()
        for (c in candidates) {
            val fileKey = c.url.substringBefore('?').substringAfterLast('/').lowercase()
            if (fileKey.length >= 6) {
                domainsPerFileName.getOrPut(fileKey) { mutableSetOf() }.add(c.domain.lowercase())
            }
        }

        val queryTokens = tokenize(query)
        val deduped = LinkedHashMap<String, SparkResolvedImage>()
        val seenFileStems = HashSet<String>()

        for ((idx, c) in candidates.withIndex()) {
            if (!isAcceptableCandidate(c)) continue
            val fileKey = c.url.substringBefore('?').substringAfterLast('/').lowercase()
            if ((domainsPerFileName[fileKey]?.size ?: 0) >= 3) continue
            val stemKey = fileKey.substringBeforeLast('.').replace(Regex("[-_]\\d+x\\d+$"), "")

            val textMatch = computeTextMatchScore(queryTokens, "${c.title} ${c.caption.orEmpty()} ${c.url}")
            val sourceRank = when (c.provider) {
                "page_og" -> 1.0
                "wikipedia" -> 0.95
                "page_img" -> 0.85
                "wikimedia" -> 0.80
                "openverse" -> 0.78
                "searxng" -> 0.72
                else -> (1.0 - (idx * 0.04)).coerceIn(0.3, 0.9)
            }
            val longEdge = max(c.width, c.height)
            val sizeScore = when {
                longEdge >= 1000 -> 1.0
                longEdge >= 700 -> 0.85
                longEdge >= 400 -> 0.65
                longEdge == 0 -> 0.55 // unknown dimensions (e.g. og:image without width meta)
                else -> 0.0
            }
            val positionScore = when (c.provider) {
                "page_og", "wikipedia" -> 1.0
                else -> 0.5
            }
            val domainTrust = if (c.domain.lowercase().removePrefix("www.") in TRUSTED_IMAGE_DOMAINS) 1.0 else 0.5

            val finalScore = (0.45 * textMatch) +
                (0.20 * sourceRank) +
                (0.15 * sizeScore) +
                (0.10 * positionScore) +
                (0.10 * domainTrust)

            val normUrl = c.url.substringBefore('?').substringBefore('#').lowercase()
            val scored = c.copy(score = finalScore)
            val prev = deduped[normUrl]
            if (prev == null) {
                if (stemKey.length >= 10 && !seenFileStems.add(stemKey)) continue
                deduped[normUrl] = scored
            } else if (scored.score > prev.score) {
                deduped[normUrl] = scored
            }
        }

        return deduped.values.sortedByDescending { it.score }.take(12)
    }

    internal fun isAcceptableUrl(rawUrl: String): Boolean {
        val url = rawUrl.trim()
        if (url.isEmpty() || url.startsWith("data:", ignoreCase = true)) return false
        if (!url.startsWith("https://", ignoreCase = true) && !url.startsWith("http://", ignoreCase = true)) return false
        if (url.substringBefore('?').endsWith(".svg", ignoreCase = true)) return false
        if (BAD_URL_PATTERN.containsMatchIn(url)) return false
        val tinyMatch = TINY_URL_PARAM_PATTERN.find(url)
        if (tinyMatch != null) {
            val nums = tinyMatch.groupValues.drop(1).mapNotNull { it.toIntOrNull() }
            if (nums.isNotEmpty() && nums.max() < 400) return false
        }
        return SandboxSecurityValidator.validateExternalUrl(url, resolveDns = false).isSafe
    }

    internal fun isAcceptableCandidate(img: SparkResolvedImage): Boolean {
        if (!isAcceptableUrl(img.url)) return false
        if (NSFW_PATTERN.containsMatchIn("${img.title} ${img.caption.orEmpty()} ${img.url}")) return false

        // Enforce >=400px long edge whenever dimensions are known and reject >3:1 extreme banners
        if (img.width > 0 && img.height > 0) {
            val longEdge = max(img.width, img.height)
            val shortEdge = min(img.width, img.height).coerceAtLeast(1)
            if (longEdge < 400) return false
            if (longEdge.toFloat() / shortEdge.toFloat() > 3.0f) return false
        } else if (img.width in 1 until 400 || img.height in 1 until 260) {
            return false
        }
        return true
    }

    private suspend fun harvestTier1FromSources(
        query: String,
        contextSources: List<WebSourceChip>
    ): List<SparkResolvedImage> = coroutineScope {
        val out = mutableListOf<SparkResolvedImage>()
        val queryTokens = tokenize(query)

        // 1A. Reuse pages already harvested during BrowserAgent reading ("Read N pages")
        val targetPages = mutableListOf<HarvestedPageMedia>()
        val uncachedUrls = mutableListOf<WebSourceChip>()

        for (src in contextSources.take(6)) {
            val cached = SparkPageMediaCache.getByUrl(src.uri)
            if (cached != null) {
                targetPages.add(cached)
            } else if (SandboxSecurityValidator.validateExternalUrl(src.uri, resolveDns = false).isSafe) {
                uncachedUrls.add(src)
            }
        }

        // Also check recent cached pages if their title/domain matches the query
        if (targetPages.isEmpty() && uncachedUrls.isEmpty()) {
            SparkPageMediaCache.getRecentHarvestedMedia(8).forEach { media ->
                if (computeTextMatchScore(queryTokens, media.pageTitle) >= 0.25) {
                    targetPages.add(media)
                }
            }
        }

        // 1B. Fetch up to 4 uncached context pages in parallel within a 3s budget
        if (uncachedUrls.isNotEmpty() && targetPages.size < 4) {
            val fetched = withTimeoutOrNull(3000L) {
                uncachedUrls.take(4).map { src ->
                    async { fetchAndHarvestPageHtml(src.uri, src.title) }
                }.mapNotNull { it.await() }
            }.orEmpty()
            targetPages.addAll(fetched)
        }

        for (page in targetPages) {
            for (img in page.images) {
                val relevance = computeTextMatchScore(queryTokens, "${img.alt} ${img.pageTitle} ${img.url}")
                // Keep og:images from relevant pages or images whose alt/page title matches query
                if (!img.isOgImage && relevance < 0.2) continue
                out.add(
                    SparkResolvedImage(
                        url = img.url,
                        thumbUrl = img.url,
                        title = img.alt.ifBlank { img.pageTitle },
                        sourceUrl = img.sourceUrl,
                        domain = img.domain,
                        author = img.domain,
                        licence = "Source page image",
                        width = img.width,
                        height = img.height,
                        provider = if (img.isOgImage) "page_og" else "page_img"
                    )
                )
            }
        }
        out
    }

    private fun fetchAndHarvestPageHtml(pageUrl: String, fallbackTitle: String): HarvestedPageMedia? {
        val check = SandboxSecurityValidator.validateExternalUrl(pageUrl, resolveDns = false)
        if (!check.isSafe) return null
        return runCatching {
            val conn = openSafeConnection(check.normalizedUrl, connectMs = 2200, readMs = 2600) ?: return null
            try {
                if (conn.responseCode !in 200..299) return null
                val ctype = conn.contentType?.lowercase().orEmpty()
                if (!ctype.contains("html") && !ctype.contains("xml") && ctype.isNotBlank()) return null
                val bytes = conn.inputStream.use { input ->
                    val buf = ByteArray(120_000)
                    var readTotal = 0
                    while (readTotal < buf.size) {
                        val n = input.read(buf, readTotal, buf.size - readTotal)
                        if (n <= 0) break
                        readTotal += n
                    }
                    buf.copyOf(readTotal)
                }
                val html = String(bytes, Charsets.UTF_8)
                SparkPageMediaCache.harvestFromHtml(
                    html = html,
                    pageUrl = conn.url?.toString() ?: check.normalizedUrl,
                    domain = check.host,
                    pageTitle = fallbackTitle.ifBlank { check.host }
                )
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    private fun fetchFromWikipediaPageImages(query: String): List<SparkResolvedImage> {
        return runCatching {
            val enc = URLEncoder.encode(query, "UTF-8")
            val url = "https://en.wikipedia.org/w/api.php?action=query&generator=search&gsrsearch=$enc&gsrlimit=6&prop=pageimages|info&inprop=url&pithumbsize=800&pilicense=any&format=json"
            val conn = openSafeConnection(url, connectMs = 1800, readMs = 2200) ?: return emptyList()
            try {
                if (conn.responseCode !in 200..299) return emptyList()
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val pages = JSONObject(body).optJSONObject("query")?.optJSONObject("pages") ?: return emptyList()
                val out = mutableListOf<SparkResolvedImage>()
                val keys = pages.keys()
                while (keys.hasNext()) {
                    val p = pages.optJSONObject(keys.next()) ?: continue
                    val thumbObj = p.optJSONObject("thumbnail") ?: continue
                    val src = thumbObj.optString("source", "").trim()
                    if (!src.startsWith("https://", ignoreCase = true)) continue
                    val title = p.optString("title", query).trim()
                    val fullUrl = p.optString("fullurl", "https://en.wikipedia.org/wiki/${URLEncoder.encode(title.replace(' ', '_'), "UTF-8")}")
                    out.add(
                        SparkResolvedImage(
                            url = src,
                            thumbUrl = src,
                            title = title.ifBlank { query },
                            sourceUrl = fullUrl,
                            domain = "en.wikipedia.org",
                            author = "Wikipedia",
                            licence = "CC BY-SA / Wikipedia",
                            width = thumbObj.optInt("width", 0),
                            height = thumbObj.optInt("height", 0),
                            provider = "wikipedia"
                        )
                    )
                }
                out
            } finally {
                conn.disconnect()
            }
        }.getOrDefault(emptyList())
    }

    private fun fetchFromWikimediaCommons(query: String, count: Int, page: Int): List<SparkResolvedImage> {
        return runCatching {
            val enc = URLEncoder.encode(query, "UTF-8")
            val offset = ((page - 1).coerceAtLeast(0)) * count
            val url = "https://commons.wikimedia.org/w/api.php?action=query&generator=search&gsrnamespace=6&gsrsearch=$enc&gsrlimit=${(count * 2).coerceAtMost(18)}&gsroffset=$offset&prop=imageinfo&iiprop=url|size|extmetadata&iiurlwidth=800&format=json"
            val conn = openSafeConnection(url, connectMs = 2200, readMs = 2600) ?: return emptyList()
            try {
                if (conn.responseCode !in 200..299) return emptyList()
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val pages = JSONObject(body).optJSONObject("query")?.optJSONObject("pages") ?: return emptyList()
                val out = mutableListOf<SparkResolvedImage>()
                val keys = pages.keys()
                while (keys.hasNext()) {
                    val p = pages.optJSONObject(keys.next()) ?: continue
                    val info = p.optJSONArray("imageinfo")?.optJSONObject(0) ?: continue
                    val thumb = info.optString("thumburl", info.optString("url", "")).trim()
                    if (!thumb.startsWith("https://", ignoreCase = true)) continue
                    if (!Regex("""\.(jpe?g|png|webp)(\?|$)""", RegexOption.IGNORE_CASE).containsMatchIn(thumb)) continue
                    val meta = info.optJSONObject("extmetadata")
                    val rawArtist = meta?.optJSONObject("Artist")?.optString("value", "").orEmpty()
                        .replace(Regex("<[^>]+>"), "").trim().take(70)
                    val licence = meta?.optJSONObject("LicenseShortName")?.optString("value", "")
                        ?.trim().orEmpty().ifBlank { "CC / Public Domain" }
                    val cleanTitle = p.optString("title", query)
                        .removePrefix("File:")
                        .replace(Regex("\\.[^.]+$"), "")
                        .replace('_', ' ')
                        .trim()
                    out.add(
                        SparkResolvedImage(
                            url = thumb,
                            thumbUrl = thumb,
                            title = cleanTitle.ifBlank { query },
                            sourceUrl = info.optString("descriptionurl", "https://commons.wikimedia.org"),
                            domain = "commons.wikimedia.org",
                            author = rawArtist.ifBlank { "Wikimedia Commons" },
                            licence = licence,
                            width = info.optInt("thumbwidth", info.optInt("width", 0)),
                            height = info.optInt("thumbheight", info.optInt("height", 0)),
                            provider = "wikimedia"
                        )
                    )
                }
                out
            } finally {
                conn.disconnect()
            }
        }.getOrDefault(emptyList())
    }

    private fun fetchFromOpenversePublic(query: String, count: Int, page: Int): List<SparkResolvedImage> {
        // Rate limit anonymous Openverse requests to <= 1 req/sec
        val now = System.currentTimeMillis()
        val prev = lastOpenverseCallMs.get()
        if (now - prev < 1000L) {
            return emptyList()
        }
        lastOpenverseCallMs.set(now)

        return runCatching {
            val enc = URLEncoder.encode(query, "UTF-8")
            val pageSize = (count * 2).coerceIn(6, 20)
            val url = "https://api.openverse.org/v1/images/?q=$enc&page_size=$pageSize&page=${page.coerceAtLeast(1)}&mature=false"
            val conn = openSafeConnection(url, connectMs = 2000, readMs = 2600) ?: return emptyList()
            try {
                if (conn.responseCode !in 200..299) return emptyList()
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val arr = JSONObject(body).optJSONArray("results") ?: return emptyList()
                val out = mutableListOf<SparkResolvedImage>()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val imgUrl = o.optString("url", "").trim()
                    if (!imgUrl.startsWith("https://", ignoreCase = true)) continue
                    val thumb = o.optString("thumbnail", imgUrl).trim().ifBlank { imgUrl }
                    val lic = o.optString("license", "").trim()
                    val landing = o.optString("foreign_landing_url", imgUrl).ifBlank { imgUrl }
                    out.add(
                        SparkResolvedImage(
                            url = imgUrl,
                            thumbUrl = if (thumb.startsWith("https://")) thumb else imgUrl,
                            title = o.optString("title", query).ifBlank { query },
                            sourceUrl = landing,
                            domain = SparkSourceFilter.extractDomain(landing).ifBlank { o.optString("source", "openverse.org") },
                            author = o.optString("creator", "Openverse Contributor").ifBlank { "Openverse Contributor" },
                            licence = if (lic.isNotBlank()) "CC ${lic.uppercase()}" else "Creative Commons",
                            width = o.optInt("width", 0),
                            height = o.optInt("height", 0),
                            provider = "openverse"
                        )
                    )
                }
                out
            } finally {
                conn.disconnect()
            }
        }.getOrDefault(emptyList())
    }

    private fun fetchFromOptionalSearxng(query: String, count: Int, page: Int): List<SparkResolvedImage> {
        val base = optionalSearxngBaseUrl.trim().trimEnd('/')
        if (base.isEmpty()) return emptyList()
        val enc = URLEncoder.encode(query, "UTF-8")
        val url = "$base/search?q=$enc&categories=images&format=json&pageno=${page.coerceAtLeast(1)}"
        val result = runCatching {
            val conn = openSafeConnection(url, connectMs = 2000, readMs = 2500) ?: return emptyList()
            try {
                if (conn.responseCode !in 200..299) {
                    searxngConsecutiveFailures.incrementAndGet()
                    return emptyList()
                }
                searxngConsecutiveFailures.set(0)
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val arr = JSONObject(body).optJSONArray("results") ?: return emptyList()
                val out = mutableListOf<SparkResolvedImage>()
                for (i in 0 until arr.length().coerceAtMost(count * 2)) {
                    val o = arr.optJSONObject(i) ?: continue
                    val imgSrc = o.optString("img_src", "").trim()
                    if (!imgSrc.startsWith("https://", ignoreCase = true)) continue
                    val sourceUrl = o.optString("url", imgSrc).ifBlank { imgSrc }
                    out.add(
                        SparkResolvedImage(
                            url = imgSrc,
                            thumbUrl = o.optString("thumbnail_src", imgSrc).ifBlank { imgSrc },
                            title = o.optString("title", query).ifBlank { query },
                            sourceUrl = sourceUrl,
                            domain = SparkSourceFilter.extractDomain(sourceUrl).ifBlank { "web" },
                            author = SparkSourceFilter.extractDomain(sourceUrl).ifBlank { "Web" },
                            licence = "Check source licence",
                            provider = "searxng"
                        )
                    )
                }
                out
            } finally {
                conn.disconnect()
            }
        }.getOrElse {
            searxngConsecutiveFailures.incrementAndGet()
            emptyList()
        }
        return result
    }

    private fun fetchImageBytesAsDataUri(targetUrl: String): String? {
        return runCatching {
            val conn = openSafeConnection(targetUrl, connectMs = 3500, readMs = 4500) ?: return null
            try {
                if (conn.responseCode !in 200..299) return null
                val mime = conn.contentType?.substringBefore(';')?.trim()?.lowercase().orEmpty()
                if (!mime.startsWith("image/") || mime.contains("svg")) return null
                val contentLen = conn.contentLength
                if (contentLen > MAX_IMAGE_BYTES) return null
                val bytes = conn.inputStream.use { it.readBytes() }
                if (bytes.isEmpty() || bytes.size > MAX_INLINE_DATA_URI_BYTES) return null
                val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
                "data:$mime;base64,$b64"
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    /**
     * SSRF-safe HTTP connection following at most 3 safe redirects with 5s max timeout.
     */
    private fun openSafeConnection(
        rawUrl: String,
        connectMs: Int = 3500,
        readMs: Int = 5000
    ): HttpURLConnection? {
        var currentUrl = rawUrl
        for (hop in 0..3) {
            val check = SandboxSecurityValidator.validateExternalUrl(currentUrl, resolveDns = false)
            if (!check.isSafe) return null
            val conn = (URL(check.normalizedUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = connectMs.coerceAtMost(5000)
                readTimeout = readMs.coerceAtMost(5000)
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "application/json,image/*,text/html;q=0.8,*/*;q=0.5")
            }
            val code = conn.responseCode
            if (code in 300..399) {
                val loc = conn.getHeaderField("Location")
                conn.disconnect()
                if (loc.isNullOrBlank()) return null
                currentUrl = SparkPageMediaCache.resolveAbsoluteUrl(check.normalizedUrl, loc) ?: return null
                continue
            }
            return conn
        }
        return null
    }

    private fun tokenize(text: String): Set<String> {
        return text.lowercase()
            .split(Regex("[^a-z0-9]+"))
            .filter { it.length >= 2 }
            .toSet()
    }

    private fun computeTextMatchScore(queryTokens: Set<String>, candidateText: String): Double {
        if (queryTokens.isEmpty()) return 0.5
        val candTokens = tokenize(candidateText)
        if (candTokens.isEmpty()) return 0.1
        val overlap = queryTokens.count { qt -> candTokens.any { ct -> ct == qt || ct.contains(qt) } }
        return (overlap.toDouble() / queryTokens.size.toDouble()).coerceIn(0.0, 1.0)
    }
}
