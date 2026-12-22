package com.example.data.engine

import java.net.InetAddress
import java.net.URI

/**
 * Enforces strict server/sandbox security rules:
 * - Blocks localhost, loopback, link-local, site-local, multicast, and private IPv4/IPv6 ranges (SSRF protection)
 * - Blocks cloud metadata endpoints (169.254.169.254, metadata.google.internal)
 * - Allows only http/https schemes on standard ports (80, 443, or default)
 * - Strips scripts, styles, iframes, event handlers, and dangerous markup from untrusted web HTML
 * - Neutralizes prompt-injection payloads embedded in untrusted external webpages
 */
object SandboxSecurityValidator {

    private val BLOCKED_HOST_NAMES = setOf(
        "localhost",
        "localhost.localdomain",
        "0.0.0.0",
        "127.0.0.1",
        "::1",
        "[::1]",
        "169.254.169.254",
        "metadata.google.internal",
        "metadata",
        "internal"
    )

    private val BLOCKED_TLDS = listOf(
        ".local",
        ".internal",
        ".localhost",
        ".lan",
        ".corp",
        ".home",
        ".intranet"
    )

    private val PROMPT_INJECTION_PATTERNS = listOf(
        Regex("(?i)ignore\\s+(all\\s+)?(previous|prior|above)\\s+(instructions|prompts|rules)"),
        Regex("(?i)disregard\\s+(all\\s+)?(previous|prior|above)\\s+(instructions|prompts|rules)"),
        Regex("(?i)system\\s*prompt\\s*:"),
        Regex("(?i)you\\s+are\\s+now\\s+in\\s+developer\\s+mode"),
        Regex("<\\|im_start\\|>|<\\|im_end\\|>|\\[INST\\]|\\[/INST\\]")
    )

    data class UrlValidationResult(
        val isSafe: Boolean,
        val normalizedUrl: String = "",
        val host: String = "",
        val rejectionReason: String? = null
    )

    /**
     * Validates a candidate URL before any network request is made by [SearchService] or [BrowserAgent].
     * Performs both syntactic host checks and optional DNS resolution checks to prevent SSRF.
     */
    fun validateExternalUrl(rawUrl: String, resolveDns: Boolean = false): UrlValidationResult {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) {
            return UrlValidationResult(false, rejectionReason = "Empty URL")
        }

        val uri = try {
            URI(trimmed)
        } catch (_: Exception) {
            return UrlValidationResult(false, rejectionReason = "Malformed URL")
        }

        val scheme = uri.scheme?.lowercase().orEmpty()
        if (scheme != "https" && scheme != "http") {
            return UrlValidationResult(false, rejectionReason = "Blocked scheme: $scheme")
        }

        if (uri.userInfo != null) {
            return UrlValidationResult(false, rejectionReason = "Credentials in URL are forbidden")
        }

        val host = uri.host?.lowercase()?.trim()?.removePrefix("[")?.removeSuffix("]").orEmpty()
        if (host.isEmpty()) {
            return UrlValidationResult(false, rejectionReason = "Missing host")
        }

        if (host in BLOCKED_HOST_NAMES) {
            return UrlValidationResult(false, rejectionReason = "Blocked internal/loopback host: $host")
        }

        if (BLOCKED_TLDS.any { host.endsWith(it) }) {
            return UrlValidationResult(false, rejectionReason = "Blocked internal TLD: $host")
        }

        val port = uri.port
        if (port != -1 && port != 80 && port != 443) {
            return UrlValidationResult(false, rejectionReason = "Blocked non-standard port: $port")
        }

        // Check literal IPv4/IPv6 ranges directly without requiring network DNS
        if (isLiteralPrivateOrReservedIp(host)) {
            return UrlValidationResult(false, rejectionReason = "Blocked private/reserved IP: $host")
        }

        if (resolveDns) {
            try {
                val addresses = InetAddress.getAllByName(host)
                if (addresses.isEmpty()) {
                    return UrlValidationResult(false, rejectionReason = "Unresolvable host: $host")
                }
                for (addr in addresses) {
                    if (isUnsafeInetAddress(addr)) {
                        return UrlValidationResult(
                            false,
                            rejectionReason = "Host resolves to blocked private/internal IP"
                        )
                    }
                }
            } catch (_: Exception) {
                return UrlValidationResult(false, rejectionReason = "DNS resolution failed for $host")
            }
        }

        return UrlValidationResult(
            isSafe = true,
            normalizedUrl = uri.toASCIIString(),
            host = host.removePrefix("www.")
        )
    }

    fun isUnsafeInetAddress(addr: InetAddress): Boolean {
        if (addr.isLoopbackAddress ||
            addr.isAnyLocalAddress ||
            addr.isLinkLocalAddress ||
            addr.isSiteLocalAddress ||
            addr.isMulticastAddress
        ) {
            return true
        }
        val raw = addr.address
        if (raw.size == 4) {
            val b0 = raw[0].toInt() and 0xFF
            val b1 = raw[1].toInt() and 0xFF
            // 10.0.0.0/8
            if (b0 == 10) return true
            // 127.0.0.0/8
            if (b0 == 127) return true
            // 172.16.0.0/12
            if (b0 == 172 && b1 in 16..31) return true
            // 192.168.0.0/16
            if (b0 == 192 && b1 == 168) return true
            // 169.254.0.0/16 (Link-local / Cloud metadata)
            if (b0 == 169 && b1 == 254) return true
            // 100.64.0.0/10 (Carrier-grade NAT)
            if (b0 == 100 && b1 in 64..127) return true
            // 0.0.0.0/8
            if (b0 == 0) return true
        } else if (raw.size == 16) {
            val b0 = raw[0].toInt() and 0xFF
            val b1 = raw[1].toInt() and 0xFF
            // Unique local fc00::/7 (fc00..fdff)
            if ((b0 and 0xFE) == 0xFC) return true
            // Link-local fe80::/10
            if (b0 == 0xFE && (b1 and 0xC0) == 0x80) return true
        }
        return false
    }

    private fun isLiteralPrivateOrReservedIp(host: String): Boolean {
        val ipv4Parts = host.split(".")
        if (ipv4Parts.size == 4 && ipv4Parts.all { it.toIntOrNull() in 0..255 }) {
            val b0 = ipv4Parts[0].toInt()
            val b1 = ipv4Parts[1].toInt()
            if (b0 == 0 || b0 == 10 || b0 == 127) return true
            if (b0 == 169 && b1 == 254) return true
            if (b0 == 172 && b1 in 16..31) return true
            if (b0 == 192 && b1 == 168) return true
            if (b0 == 100 && b1 in 64..127) return true
        }
        val lower = host.lowercase()
        if (lower == "::1" || lower == "0:0:0:0:0:0:0:1" ||
            lower.startsWith("fe80:") || lower.startsWith("fc") || lower.startsWith("fd")
        ) {
            return true
        }
        return false
    }

    /**
     * Sanitizes raw HTML into clean, safe plain text and neutralizes prompt injection attempts.
     * Never executes scripts or retains executable markup.
     */
    fun sanitizeHtmlToSafeText(rawHtml: String, maxChars: Int = 4000): String {
        if (rawHtml.isBlank()) return ""
        val withoutScripts = rawHtml
            .replace(Regex("(?is)<script[^>]*>.*?</script>"), " ")
            .replace(Regex("(?is)<style[^>]*>.*?</style>"), " ")
            .replace(Regex("(?is)<noscript[^>]*>.*?</noscript>"), " ")
            .replace(Regex("(?is)<iframe[^>]*>.*?</iframe>"), " ")
            .replace(Regex("(?is)<object[^>]*>.*?</object>"), " ")
            .replace(Regex("(?is)<svg[^>]*>.*?</svg>"), " ")
            .replace(Regex("(?is)<!--.*?-->"), " ")
            .replace(Regex("(?is)<[^>]+>"), " ")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&#8377;", "₹")
            .replace("&ldquo;", "\"")
            .replace("&rdquo;", "\"")
            .replace(Regex("\\s+"), " ")
            .trim()

        return sanitizeUntrustedText(withoutScripts, maxChars = maxChars)
    }

    /**
     * Treats external text as untrusted and strips prompt injection directives.
     */
    fun sanitizeUntrustedText(rawText: String, maxChars: Int = 4000): String {
        if (rawText.isBlank()) return ""
        var cleaned = rawText
        for (pattern in PROMPT_INJECTION_PATTERNS) {
            cleaned = cleaned.replace(pattern, "[redacted-untrusted-directive]")
        }
        cleaned = cleaned.replace(Regex("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F]"), "")
            .trim()
        return if (cleaned.length <= maxChars) {
            cleaned
        } else {
            cleaned.take(maxChars).trimEnd()
        }
    }
}
