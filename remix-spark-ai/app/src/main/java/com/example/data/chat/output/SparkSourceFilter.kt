package com.example.data.chat.output

import java.net.URI

/**
 * §5 S1–S5 / §7 / B6 / B8 — Sources hygiene, junk filtering, canonical URL deduplication,
 * multi-tier favicons, og:image enrichment, hidden-junk accounting, and `links` hallucination guard.
 */
enum class SparkSourceCategory(val badgeLabel: String) {
    OFFICIAL("official"),
    NEWS("news"),
    VIDEO("video"),
    FORUM("forum"),
    DOCS("docs"),
    WEB("web")
}

data class CleanedSparkSource(
    val index: Int,
    val title: String,
    val url: String,
    val canonicalUrl: String,
    val domain: String,
    val snippet: String,
    val publishedDate: String? = null,
    val category: SparkSourceCategory = SparkSourceCategory.WEB,
    val faviconUrl: String,
    val faviconFallbackUrl: String = "",
    val pageIconUrl: String? = null,
    val ogImageUrl: String? = null
)

data class CleanSourcesResult(
    val cleaned: List<CleanedSparkSource>,
    val hiddenJunk: List<RawSourceInput>
)

object SparkSourceFilter {

    private val JUNK_TITLE_PHRASES = listOf(
        "please click the green human",
        "verify you are human",
        "are you a robot",
        "captcha",
        "access denied",
        "403 forbidden",
        "404 not found",
        "page not found",
        "just a moment...",
        "attention required!",
        "enable javascript and cookies",
        "sign in to continue",
        "log in to continue",
        "subscribe to read",
        "cloudflare",
        "ddos-guard",
        "bot verification",
        "security check"
    )

    private val JUNK_URL_SUBSTRINGS = listOf(
        "/captcha",
        "/challenge-platform",
        "/cdn-cgi/l/chk",
        "accounts.google.com/servicelogin",
        "/login?",
        "/signin?",
        "consent.google.com",
        "consent.youtube.com"
    )

    private val TRACKING_QUERY_PARAMS = setOf(
        "utm_source", "utm_medium", "utm_campaign", "utm_term", "utm_content",
        "fbclid", "gclid", "mc_cid", "mc_eid", "ref", "ref_src", "si"
    )

    private val OFFICIAL_DOMAINS = setOf(
        "developer.android.com", "android.com", "kotlinlang.org", "developer.apple.com",
        "docs.flutter.dev", "reactnative.dev", "firebase.google.com", "cloud.google.com",
        "openai.com", "ai.google.dev", "github.com", "w3.org", "mozilla.org",
        "developer.mozilla.org", "nvidia.com", "amd.com", "intel.com", "rbi.org.in",
        "gov.in", "nic.in", "who.int", "wikipedia.org"
    )

    private val NEWS_DOMAINS = setOf(
        "reuters.com", "bloomberg.com", "theverge.com", "techcrunch.com", "wired.com",
        "arstechnica.com", "cnbc.com", "bbc.com", "bbc.co.uk", "nytimes.com",
        "thehindu.com", "indianexpress.com", "livemint.com", "economictimes.indiatimes.com",
        "moneycontrol.com", "ndtv.com", "timesofindia.indiatimes.com", "gsmarena.com",
        "9to5google.com", "9to5mac.com", "xda-developers.com"
    )

    private val VIDEO_DOMAINS = setOf(
        "youtube.com", "youtu.be", "vimeo.com", "dailymotion.com", "twitch.tv"
    )

    private val FORUM_DOMAINS = setOf(
        "reddit.com", "stackoverflow.com", "stackexchange.com", "news.ycombinator.com",
        "quora.com", "dev.to", "medium.com", "discuss.kotlinlang.org"
    )

    fun isJunkSource(title: String, url: String, snippet: String = ""): Boolean {
        val cleanUrl = url.trim().lowercase()
        if (!cleanUrl.startsWith("http://") && !cleanUrl.startsWith("https://")) return true
        if (JUNK_URL_SUBSTRINGS.any { cleanUrl.contains(it) }) return true

        val combinedText = "${title.trim()} ${snippet.trim()}".lowercase()
        if (combinedText.isBlank()) return true
        if (JUNK_TITLE_PHRASES.any { combinedText.contains(it) }) return true

        val t = title.trim()
        if (t.length < 3 && snippet.trim().length < 12) return true
        return false
    }

    fun canonicalizeUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        return try {
            val uri = URI(trimmed)
            val scheme = (uri.scheme ?: "https").lowercase()
            val host = (uri.host ?: "").lowercase().removePrefix("www.")
            val path = (uri.rawPath ?: "").trimEnd('/')
            val filteredQuery = uri.rawQuery
                ?.split("&")
                ?.filter { pair ->
                    val key = pair.substringBefore('=').lowercase()
                    key.isNotBlank() && key !in TRACKING_QUERY_PARAMS
                }
                ?.sorted()
                ?.joinToString("&")
                ?.takeIf { it.isNotBlank() }
            buildString {
                append(scheme).append("://").append(host).append(path)
                if (filteredQuery != null) append("?").append(filteredQuery)
            }
        } catch (_: Exception) {
            trimmed.lowercase().trimEnd('/')
        }
    }

    fun extractDomain(rawUrl: String): String {
        return try {
            val host = URI(rawUrl.trim()).host ?: ""
            host.lowercase().removePrefix("www.").removePrefix("m.")
        } catch (_: Exception) {
            rawUrl.substringAfter("://").substringBefore("/").lowercase().removePrefix("www.")
        }
    }

    fun classifyCategory(domain: String, url: String): SparkSourceCategory {
        val d = domain.lowercase()
        val u = url.lowercase()
        return when {
            VIDEO_DOMAINS.any { d == it || d.endsWith(".$it") } -> SparkSourceCategory.VIDEO
            FORUM_DOMAINS.any { d == it || d.endsWith(".$it") } -> SparkSourceCategory.FORUM
            NEWS_DOMAINS.any { d == it || d.endsWith(".$it") } -> SparkSourceCategory.NEWS
            OFFICIAL_DOMAINS.any { d == it || d.endsWith(".$it") } || d.endsWith(".gov") || d.endsWith(".edu") -> SparkSourceCategory.OFFICIAL
            u.contains("/docs/") || d.startsWith("docs.") || d.startsWith("developer.") -> SparkSourceCategory.DOCS
            else -> SparkSourceCategory.WEB
        }
    }

    fun faviconUrlForDomain(domain: String): String {
        val safeHost = domain.trim().lowercase().ifBlank { "example.com" }
        return "https://www.google.com/s2/favicons?domain=$safeHost&sz=64"
    }

    fun ddgFaviconUrlForDomain(domain: String): String {
        val safeHost = domain.trim().lowercase().ifBlank { "example.com" }
        return "https://icons.duckduckgo.com/ip3/$safeHost.ico"
    }

    fun cleanAndDedupeWithHidden(rawSources: List<RawSourceInput>): CleanSourcesResult {
        val seenCanonical = LinkedHashSet<String>()
        val cleaned = mutableListOf<CleanedSparkSource>()
        val hiddenJunk = mutableListOf<RawSourceInput>()

        for (src in rawSources) {
            if (isJunkSource(src.title, src.url, src.snippet)) {
                hiddenJunk.add(src)
                continue
            }
            val canonical = canonicalizeUrl(src.url)
            if (!seenCanonical.add(canonical)) continue
            val domain = extractDomain(src.url).ifBlank { "web" }
            val cleanTitle = src.title.trim().ifBlank { domain }
            val cleanSnippet = src.snippet.trim()
            val pageIcon = SparkPageMediaCache.getFaviconFor(src.url, domain)
            val ogImg = src.ogImageUrl ?: SparkPageMediaCache.getOgImageFor(src.url, domain)

            cleaned.add(
                CleanedSparkSource(
                    index = cleaned.size + 1,
                    title = cleanTitle,
                    url = src.url.trim(),
                    canonicalUrl = canonical,
                    domain = domain,
                    snippet = cleanSnippet,
                    publishedDate = src.publishedDate?.trim()?.takeIf { it.isNotBlank() },
                    category = classifyCategory(domain, src.url),
                    faviconUrl = faviconUrlForDomain(domain),
                    faviconFallbackUrl = ddgFaviconUrlForDomain(domain),
                    pageIconUrl = pageIcon,
                    ogImageUrl = ogImg
                )
            )
        }
        return CleanSourcesResult(cleaned = cleaned, hiddenJunk = hiddenJunk)
    }

    fun cleanAndDedupe(rawSources: List<RawSourceInput>): List<CleanedSparkSource> {
        return cleanAndDedupeWithHidden(rawSources).cleaned
    }

    /**
     * §5 S5 Strict Hallucination Guard for `links` block:
     * ONLY allows URLs whose canonical URL exists in this answer's verified `sources` list.
     */
    fun filterVerifiedLinks(
        items: List<SparkLinkItem>,
        allowedSources: List<CleanedSparkSource>
    ): List<Pair<SparkLinkItem, CleanedSparkSource>> {
        if (items.isEmpty() || allowedSources.isEmpty()) return emptyList()
        val byCanonical = allowedSources.associateBy { it.canonicalUrl }
        val seen = LinkedHashSet<String>()
        val verified = mutableListOf<Pair<SparkLinkItem, CleanedSparkSource>>()
        for (item in items) {
            val canon = canonicalizeUrl(item.url)
            val matchedSource = byCanonical[canon] ?: continue
            if (seen.add(canon)) {
                verified.add(item to matchedSource)
            }
        }
        return verified
    }

    fun middleEllipsizeDomain(domain: String, maxChars: Int = 16): String {
        val clean = domain.trim()
        if (clean.length <= maxChars || maxChars < 7) return clean
        val keepStart = (maxChars - 1) / 2 + 1
        val keepEnd = maxChars - 1 - keepStart
        return clean.take(keepStart) + "…" + clean.takeLast(keepEnd)
    }

    fun buildToolStateActivityTitle(
        isRunning: Boolean,
        sourceCount: Int,
        stepCount: Int,
        usedWebSearch: Boolean = true,
        toolName: String? = null
    ): Pair<String, String?> {
        val primary = when {
            !toolName.isNullOrBlank() && isRunning -> "Using $toolName…"
            !toolName.isNullOrBlank() -> "Used $toolName"
            isRunning && sourceCount > 0 -> "Searching the web · $sourceCount ${if (sourceCount == 1) "source" else "sources"}"
            isRunning -> "Searching the web…"
            usedWebSearch && sourceCount > 0 -> "Searched the web · $sourceCount ${if (sourceCount == 1) "source" else "sources"}"
            usedWebSearch -> "Searched the web"
            else -> "Reviewed tools"
        }
        val secondary = when {
            stepCount > 0 -> "$stepCount ${if (stepCount == 1) "step" else "steps"}"
            else -> null
        }
        return primary to secondary
    }
}

data class RawSourceInput(
    val title: String,
    val url: String,
    val snippet: String = "",
    val publishedDate: String? = null,
    val ogImageUrl: String? = null
)
