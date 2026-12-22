package com.example.data.chat.output

import com.example.data.engine.SandboxSecurityValidator
import java.net.URI
import java.util.concurrent.ConcurrentHashMap

/**
 * §4 T1 + §5 S3/S4: Shared in-memory cache of media harvested from pages Spark already fetched
 * ("Read N pages"). Extracts `og:image`, `twitter:image`, JSON-LD images, `<link rel="icon">`,
 * and in-article `<img>` candidates in a single HTML pass with zero extra network round trips.
 */
data class HarvestedPageImage(
    val url: String,
    val alt: String = "",
    val width: Int = 0,
    val height: Int = 0,
    val isOgImage: Boolean = false,
    val sourceUrl: String,
    val domain: String,
    val pageTitle: String
)

data class HarvestedPageMedia(
    val pageUrl: String,
    val domain: String,
    val pageTitle: String,
    val ogImageUrl: String? = null,
    val faviconUrl: String? = null,
    val images: List<HarvestedPageImage> = emptyList(),
    val harvestedAtMs: Long = System.currentTimeMillis()
)

object SparkPageMediaCache {

    private const val MAX_ENTRIES = 120
    private val byUrl = ConcurrentHashMap<String, HarvestedPageMedia>()
    private val byDomain = ConcurrentHashMap<String, HarvestedPageMedia>()

    private val ICON_LINK_REGEX = Regex(
        """<link\b[^>]*rel\s*=\s*["']([^"']*(?:apple-touch-icon|icon)[^"']*)["'][^>]*>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val IMAGE_SRC_LINK_REGEX = Regex(
        """<link\b[^>]*rel\s*=\s*["']image_src["'][^>]*href\s*=\s*["']([^"']+)["']""",
        RegexOption.IGNORE_CASE
    )
    private val HREF_REGEX = Regex("""href\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val IMG_TAG_REGEX = Regex("""<img\b([^>]{4,1200})>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val JSON_LD_IMG_REGEX = Regex(
        """"image"\s*:\s*(?:"(https?://[^"]+)"|\{\s*"[^}]*"url"\s*:\s*"(https?://[^"]+)"|\[\s*"(https?://[^"]+)")""",
        RegexOption.IGNORE_CASE
    )

    fun getByUrl(url: String): HarvestedPageMedia? {
        val key = normalizeUrlKey(url)
        return byUrl[key]
    }

    fun getByDomain(domain: String): HarvestedPageMedia? {
        val clean = domain.lowercase().removePrefix("www.").trim()
        return byDomain[clean]
    }

    fun getFaviconFor(url: String, domain: String): String? {
        return getByUrl(url)?.faviconUrl ?: getByDomain(domain)?.faviconUrl
    }

    fun getOgImageFor(url: String, domain: String): String? {
        return getByUrl(url)?.ogImageUrl ?: getByDomain(domain)?.ogImageUrl
    }

    fun getRecentHarvestedMedia(maxPages: Int = 12): List<HarvestedPageMedia> {
        return byUrl.values
            .sortedByDescending { it.harvestedAtMs }
            .take(maxPages)
    }

    fun clearForTesting() {
        byUrl.clear()
        byDomain.clear()
    }

    fun clearAll() {
        byUrl.clear()
        byDomain.clear()
    }

    /**
     * Parses HTML from a fetched page in ONE pass, harvesting og:image, twitter:image,
     * JSON-LD images, `<link rel="icon">`, and in-article `<img>` candidates.
     */
    fun harvestFromHtml(
        html: String,
        pageUrl: String,
        domain: String,
        pageTitle: String
    ): HarvestedPageMedia {
        if (html.isBlank()) {
            return HarvestedPageMedia(pageUrl = pageUrl, domain = domain, pageTitle = pageTitle)
        }
        val cleanDomain = domain.lowercase().removePrefix("www.").trim()
        val seenImageUrls = LinkedHashSet<String>()
        val harvestedImages = mutableListOf<HarvestedPageImage>()

        fun addCandidate(
            rawUrl: String?,
            alt: String = "",
            width: Int = 0,
            height: Int = 0,
            isOg: Boolean = false
        ) {
            val resolved = resolveAbsoluteUrl(pageUrl, rawUrl) ?: return
            if (!isSafePublicImageUrl(resolved)) return
            val norm = resolved.substringBefore('#').lowercase()
            if (!seenImageUrls.add(norm)) return
            harvestedImages.add(
                HarvestedPageImage(
                    url = resolved,
                    alt = alt.trim().take(160),
                    width = width,
                    height = height,
                    isOgImage = isOg,
                    sourceUrl = pageUrl,
                    domain = cleanDomain,
                    pageTitle = pageTitle.ifBlank { cleanDomain }
                )
            )
        }

        // 1. Open Graph & Twitter Card metadata
        val ogImage = extractMeta(html, "og:image:secure_url")
            .ifBlank { extractMeta(html, "og:image") }
        val ogWidth = extractMeta(html, "og:image:width").toIntOrNull() ?: 0
        val ogHeight = extractMeta(html, "og:image:height").toIntOrNull() ?: 0
        val ogAlt = extractMeta(html, "og:image:alt").ifBlank { pageTitle }
        val resolvedOg = resolveAbsoluteUrl(pageUrl, ogImage)?.takeIf { isSafePublicImageUrl(it) }
        if (resolvedOg != null) {
            addCandidate(resolvedOg, alt = ogAlt, width = ogWidth, height = ogHeight, isOg = true)
        }

        val twImage = extractMeta(html, "twitter:image").ifBlank { extractMeta(html, "twitter:image:src") }
        if (twImage.isNotBlank()) {
            addCandidate(twImage, alt = pageTitle, isOg = true)
        }

        // 2. <link rel="image_src">
        IMAGE_SRC_LINK_REGEX.find(html)?.groupValues?.getOrNull(1)?.let {
            addCandidate(it, alt = pageTitle, isOg = true)
        }

        // 3. JSON-LD "image" URLs
        JSON_LD_IMG_REGEX.findAll(html).take(6).forEach { m ->
            val u = m.groupValues.drop(1).firstOrNull { it.isNotBlank() }
            if (!u.isNullOrBlank()) addCandidate(u, alt = pageTitle, isOg = true)
        }

        // 4. <link rel="icon" / "apple-touch-icon"> for §5 S3 favicons
        var bestFavicon: String? = null
        var bestFaviconScore = -1
        ICON_LINK_REGEX.findAll(html).take(8).forEach { m ->
            val tag = m.value
            val rel = m.groupValues[1].lowercase()
            val href = HREF_REGEX.find(tag)?.groupValues?.getOrNull(1) ?: return@forEach
            val resolved = resolveAbsoluteUrl(pageUrl, href) ?: return@forEach
            if (!SandboxSecurityValidator.validateExternalUrl(resolved, resolveDns = false).isSafe) return@forEach
            val score = when {
                rel.contains("apple-touch-icon") -> 3
                href.endsWith(".png", ignoreCase = true) -> 2
                else -> 1
            }
            if (score > bestFaviconScore) {
                bestFaviconScore = score
                bestFavicon = resolved
            }
        }

        // 5. In-article <img> tags (prefer largest srcset URL when available)
        IMG_TAG_REGEX.findAll(html).take(40).forEach { m ->
            if (harvestedImages.size >= 16) return@forEach
            val attrs = m.groupValues[1]
            val srcset = extractAttr(attrs, "srcset").ifBlank { extractAttr(attrs, "data-srcset") }
            val bestSrcFromSet = pickLargestSrcsetUrl(srcset)
            val src = bestSrcFromSet
                ?: extractAttr(attrs, "data-src").takeIf { it.isNotBlank() }
                ?: extractAttr(attrs, "data-original").takeIf { it.isNotBlank() }
                ?: extractAttr(attrs, "src")
            if (src.isBlank()) return@forEach
            val alt = extractAttr(attrs, "alt")
            val w = extractAttr(attrs, "width").filter { it.isDigit() }.toIntOrNull() ?: 0
            val h = extractAttr(attrs, "height").filter { it.isDigit() }.toIntOrNull() ?: 0
            if (w in 1 until 400 && h in 1 until 400) return@forEach
            if (w in 1 until 400 || h in 1 until 240) return@forEach
            addCandidate(src, alt = alt, width = w, height = h, isOg = false)
        }

        val media = HarvestedPageMedia(
            pageUrl = pageUrl,
            domain = cleanDomain,
            pageTitle = pageTitle.ifBlank { cleanDomain },
            ogImageUrl = resolvedOg ?: harvestedImages.firstOrNull { it.isOgImage }?.url,
            faviconUrl = bestFavicon,
            images = harvestedImages
        )
        putEntry(media)
        return media
    }

    private fun putEntry(media: HarvestedPageMedia) {
        if (byUrl.size >= MAX_ENTRIES) {
            val oldest = byUrl.entries.minByOrNull { it.value.harvestedAtMs }?.key
            if (oldest != null) byUrl.remove(oldest)
        }
        byUrl[normalizeUrlKey(media.pageUrl)] = media
        if (media.domain.isNotBlank()) {
            val existing = byDomain[media.domain]
            if (existing == null || media.faviconUrl != null || media.images.size > existing.images.size) {
                byDomain[media.domain] = media
            }
        }
    }

    private fun normalizeUrlKey(url: String): String {
        return url.trim().substringBefore('#').trimEnd('/').lowercase()
    }

    private fun extractMeta(html: String, key: String): String {
        val esc = Regex.escape(key)
        val rx = Regex(
            """<meta[^>]+(?:property|name)\s*=\s*["']$esc["'][^>]+content\s*=\s*["']([^"']+)["']|<meta[^>]+content\s*=\s*["']([^"']+)["'][^>]+(?:property|name)\s*=\s*["']$esc["']""",
            RegexOption.IGNORE_CASE
        )
        val m = rx.find(html) ?: return ""
        return m.groupValues.drop(1).firstOrNull { it.isNotBlank() }.orEmpty().trim()
    }

    private fun extractAttr(attrs: String, name: String): String {
        val esc = Regex.escape(name)
        val rx = Regex("""\b$esc\s*=\s*(?:"([^"]*)"|'([^']*)')""", RegexOption.IGNORE_CASE)
        val m = rx.find(attrs) ?: return ""
        return m.groupValues[1].ifEmpty { m.groupValues[2] }.trim()
    }

    private fun pickLargestSrcsetUrl(srcset: String): String? {
        if (srcset.isBlank()) return null
        var bestUrl: String? = null
        var bestWidth = -1
        srcset.split(',').forEach { part ->
            val tokens = part.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
            if (tokens.isEmpty()) return@forEach
            val u = tokens[0]
            val descriptor = tokens.getOrNull(1).orEmpty().lowercase()
            val widthScore = when {
                descriptor.endsWith("w") -> descriptor.dropLast(1).toIntOrNull() ?: 400
                descriptor.endsWith("x") -> ((descriptor.dropLast(1).toFloatOrNull() ?: 1f) * 600).toInt()
                else -> 400
            }
            if (widthScore > bestWidth) {
                bestWidth = widthScore
                bestUrl = u
            }
        }
        return bestUrl
    }

    fun resolveAbsoluteUrl(baseUrl: String, candidate: String?): String? {
        val raw = candidate?.trim().orEmpty()
        if (raw.isEmpty() || raw.startsWith("data:", ignoreCase = true) || raw.startsWith("javascript:", ignoreCase = true)) {
            return null
        }
        return runCatching {
            val resolved = when {
                raw.startsWith("https://", ignoreCase = true) || raw.startsWith("http://", ignoreCase = true) -> raw
                raw.startsWith("//") -> "https:$raw"
                else -> URI(baseUrl).resolve(raw).toString()
            }
            resolved.takeIf { it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true) }
        }.getOrNull()
    }

    private fun isSafePublicImageUrl(url: String): Boolean {
        if (url.startsWith("data:", ignoreCase = true)) return false
        if (url.substringBefore('?').endsWith(".svg", ignoreCase = true)) return false
        return SandboxSecurityValidator.validateExternalUrl(url, resolveDns = false).isSafe
    }
}
