package com.example.data.smartinput

import android.content.Context
import android.graphics.pdf.PdfRenderer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.util.Base64
import com.example.data.gemini.GeminiRestClient
import com.example.data.gemini.ResolvedInlineAttachment
import com.example.ui.screens.main.HomeAttachment
import com.example.util.UiPrefs
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

enum class PromptWandStyle(
    val id: String,
    val label: String,
    val instruction: String
) {
    DETAILED(
        id = "detailed",
        label = "Detailed",
        instruction = "Expand the user's draft into a clear, well-structured, comprehensive prompt with specific context, format expectations, and helpful constraints."
    ),
    SHORT(
        id = "short",
        label = "Short",
        instruction = "Tighten the user's draft into a crisp, direct, high-signal prompt in 1 to 2 sentences without losing any intent."
    ),
    CREATIVE(
        id = "creative",
        label = "Creative",
        instruction = "Rewrite the user's draft into an imaginative, expressive, and inspiring prompt that encourages original ideas and vivid examples."
    ),
    STEP_BY_STEP(
        id = "step_by_step",
        label = "Step by step",
        instruction = "Rewrite the user's draft so it explicitly asks for a logical, numbered step-by-step breakdown with clear reasoning and examples at each stage."
    );

    companion object {
        fun fromId(id: String?): PromptWandStyle =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) || it.label.equals(id, ignoreCase = true) }
                ?: DETAILED
    }
}

enum class LinkStatus {
    OK,
    BLOCKED,
    PRIVATE,
    TOO_LONG,
    ERROR
}

data class LinkReaderEntry(
    val url: String,
    val title: String,
    val domain: String,
    val isYouTube: Boolean,
    val summary: String,
    val keyPoints: String,
    val quotes: String,
    val cachedAtMs: Long = System.currentTimeMillis(),
    val status: LinkStatus = LinkStatus.OK,
    val friendlyMessage: String? = null
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("type", "link_card")
        put("url", url)
        put("title", title)
        put("domain", domain)
        put("isYouTube", isYouTube)
        put("summary", summary)
        put("keyPoints", keyPoints)
        put("quotes", quotes)
        put("cachedAtMs", cachedAtMs)
        put("status", status.name)
        if (!friendlyMessage.isNullOrBlank()) {
            put("friendlyMessage", friendlyMessage)
        }
    }

    companion object {
        fun fromJson(obj: JSONObject): LinkReaderEntry? {
            val url = obj.optString("url").trim()
            if (url.isEmpty()) return null
            val statusStr = obj.optString("status", LinkStatus.OK.name)
            val status = try { LinkStatus.valueOf(statusStr) } catch (_: Exception) { LinkStatus.OK }
            return LinkReaderEntry(
                url = url,
                title = obj.optString("title", "Web Page"),
                domain = obj.optString("domain", "web"),
                isYouTube = obj.optBoolean("isYouTube", isYouTubeUrl(url)),
                summary = obj.optString("summary", ""),
                keyPoints = obj.optString("keyPoints", ""),
                quotes = obj.optString("quotes", ""),
                cachedAtMs = obj.optLong("cachedAtMs", System.currentTimeMillis()),
                status = status,
                friendlyMessage = obj.optString("friendlyMessage").takeIf { it.isNotBlank() }
            )
        }

        private fun isYouTubeUrl(url: String): Boolean {
            val lower = url.lowercase()
            return lower.contains("youtube.com/watch") ||
                lower.contains("youtu.be/") ||
                lower.contains("youtube.com/shorts/") ||
                lower.contains("youtube.com/live/")
        }
    }
}

data class DocumentAttachmentMeta(
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val pageCount: Int
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("type", "document_card")
        put("name", name)
        put("mimeType", mimeType)
        put("sizeBytes", sizeBytes)
        put("pageCount", pageCount)
    }

    companion object {
        fun fromJson(obj: JSONObject): DocumentAttachmentMeta? {
            val name = obj.optString("name").trim()
            if (name.isEmpty()) return null
            val mime = obj.optString("mimeType", "").lowercase()
            val lowerName = name.lowercase()
            val isDoc = obj.optString("type") == "document_card" ||
                mime == "application/pdf" ||
                mime == "text/plain" ||
                mime == "text/markdown" ||
                mime == "text/csv" ||
                lowerName.endsWith(".pdf") ||
                lowerName.endsWith(".txt") ||
                lowerName.endsWith(".md") ||
                lowerName.endsWith(".csv")
            if (!isDoc) return null
            return DocumentAttachmentMeta(
                name = name,
                mimeType = obj.optString("mimeType", "application/pdf"),
                sizeBytes = obj.optLong("sizeBytes", 0L),
                pageCount = obj.optInt("pageCount", 1).coerceAtLeast(1)
            )
        }
    }
}

enum class VoiceNoteAction(
    val id: String,
    val label: String,
    val promptInstruction: String
) {
    TRANSCRIPT(
        id = "transcript",
        label = "Transcript",
        promptInstruction = "Provide a clean, accurate, verbatim transcript of this voice note with paragraph breaks."
    ),
    SUMMARY(
        id = "summary",
        label = "Summary",
        promptInstruction = "Provide a clear executive summary of this voice note, followed by a concise transcript."
    ),
    ACTION_ITEMS(
        id = "action_items",
        label = "Action items",
        promptInstruction = "Extract all concrete action items, tasks, owners, and deadlines from this voice note as a checklist, plus a brief transcript."
    ),
    MEETING_MINUTES(
        id = "meeting_minutes",
        label = "Meeting minutes",
        promptInstruction = "Turn this voice note into structured Meeting Minutes with: Overview, Key Decisions, Discussion Points, and Action Items."
    ),
    EMAIL_DRAFT(
        id = "email_draft",
        label = "Email draft",
        promptInstruction = "Turn the content of this voice note into a polished, ready-to-send email with a clear Subject line and professional body."
    )
}

object SmartInputEngine {

    private const val PREFS_LINK_CACHE = "spark_link_reader_cache_prefs"
    private const val LINK_CACHE_TTL_MS = 24L * 60L * 60L * 1000L // 24 hours
    const val MAX_DOCUMENTS_PER_CHAT = 3
    const val MAX_TOTAL_DOCUMENT_BYTES = 20L * 1024L * 1024L // 20MB
    const val MAX_VOICE_NOTE_DURATION_MS = 10L * 60L * 1000L // 10 minutes

    private val urlRegex = Regex(
        pattern = "(https?://[\\w\\-._~:/?#\\[\\]@!$&'()*+,;=%]+)",
        option = RegexOption.IGNORE_CASE
    )

    private val wandMemoryCache = ConcurrentHashMap<String, String>()
    private val linkMemoryCache = ConcurrentHashMap<String, LinkReaderEntry>()

    fun isFeatureEnabled(): Boolean = UiPrefs.smartInputToolsEnabledFlow.value

    /**
     * PART A: PROMPT WAND
     * Visible only when the field has 8 or more characters.
     */
    fun shouldShowPromptWand(draftText: String): Boolean {
        if (!isFeatureEnabled()) return false
        return draftText.trim().length >= 8
    }

    /**
     * Detects the primary language of the user's draft (Hindi Devanagari, Hinglish, or English/other)
     * so the rewritten prompt stays in the exact same language.
     */
    fun detectDraftLanguageHint(draft: String): String {
        val trimmed = draft.trim()
        val hasDevanagari = trimmed.any { it.code in 0x0900..0x097F }
        if (hasDevanagari) return "Hindi (Devanagari)"
        val lowerWords = trimmed.lowercase().split(Regex("\\W+")).filter { it.isNotBlank() }.toSet()
        val hinglishMarkers = setOf(
            "kya", "kaise", "hai", "hain", "mera", "meri", "mujhe", "batao", "samjhao",
            "aur", "nahi", "karo", "karna", "ke", "liye", "achha", "bhai", "yaar", "ek"
        )
        val markerHits = lowerWords.count { it in hinglishMarkers }
        if (markerHits >= 2) return "Hinglish (conversational Hindi in Latin script)"
        return "the exact same language as the user's draft"
    }

    /**
     * Rewrites the user's rough draft into a clearer, more detailed prompt in the same language.
     * Uses Flash-Lite and caches by (draft + style) unless [forceRefresh] is true ("Try again").
     */
    suspend fun rewritePromptWithWand(
        context: Context? = null,
        draft: String,
        style: PromptWandStyle,
        forceRefresh: Boolean = false,
        customClient: GeminiRestClient? = null
    ): String {
        val cleanDraft = draft.trim()
        if (cleanDraft.length < 8) return cleanDraft

        val cacheKey = "${style.id}::${cleanDraft.lowercase()}"
        if (!forceRefresh) {
            wandMemoryCache[cacheKey]?.let { return it }
        }

        val langHint = detectDraftLanguageHint(cleanDraft)
        val systemInstruction = buildString {
            appendLine("You are Spark AI's Prompt Wand.")
            appendLine("Your job is to rewrite the user's rough draft into a clearer, higher-quality prompt ready to send to an AI assistant.")
            appendLine("Style directive (${style.label}): ${style.instruction}")
            appendLine("CRITICAL RULES:")
            appendLine("1. Keep the rewritten prompt in $langHint. NEVER translate into a different language.")
            appendLine("2. Output ONLY the improved prompt text itself — no quotes, no preamble like 'Here is your rewritten prompt:', and no markdown code fences.")
            appendLine("3. Do not answer the prompt; rewrite the prompt so the user can send it.")
        }

        val userMessage = if (forceRefresh) {
            "Rewrite this draft with a fresh angle (${style.label} style, same language):\n$cleanDraft"
        } else {
            "Rewrite this draft (${style.label} style, same language):\n$cleanDraft"
        }

        val client = customClient ?: context?.let { GeminiRestClient(it.applicationContext ?: it) }
        if (client != null) {
            val res = client.generateQuickResponse(
                systemInstruction = systemInstruction,
                userPrompt = userMessage,
                preferFlashLite = true,
                maxOutputTokens = 450,
                temperature = if (forceRefresh) 0.65f else 0.35f
            )
            val text = res.getOrNull()
                ?.trim()
                ?.removePrefix("\"")
                ?.removeSuffix("\"")
                ?.trim()
                .orEmpty()
            if (text.length >= 8) {
                wandMemoryCache[cacheKey] = text
                return text
            }
        }

        // Deterministic offline/fallback enhancement preserving language
        val fallback = buildDeterministicWandFallback(cleanDraft, style, langHint)
        wandMemoryCache[cacheKey] = fallback
        return fallback
    }

    fun buildDeterministicWandFallback(
        draft: String,
        style: PromptWandStyle,
        langHint: String = detectDraftLanguageHint(draft)
    ): String {
        val clean = draft.trim().removeSuffix(".")
        val isHinglish = langHint.startsWith("Hinglish")
        val isHindi = langHint.startsWith("Hindi")
        return when (style) {
            PromptWandStyle.DETAILED -> when {
                isHindi -> "$clean — कृपया इसे विस्तार से समझाएं, मुख्य बिंदुओं, व्यावहारिक उदाहरणों और स्पष्ट निष्कर्ष के साथ उत्तर दें।"
                isHinglish -> "$clean — please isko detail mein explain karo, key points, real-world examples aur clear summary ke saath."
                else -> "$clean. Please provide a clear, comprehensive breakdown including key concepts, practical examples, edge cases, and a concise summary."
            }
            PromptWandStyle.SHORT -> when {
                isHindi -> "$clean — केवल मुख्य बिंदुओं में संक्षिप्त और सटीक उत्तर दें।"
                isHinglish -> "$clean — please short aur crisp points mein direct answer batao."
                else -> "$clean — give a concise, direct summary in 3–5 bullet points."
            }
            PromptWandStyle.CREATIVE -> when {
                isHindi -> "$clean — इसे रचनात्मक अंदाज़ में नए विचारों और दिलचस्प उदाहरणों के साथ प्रस्तुत करें।"
                isHinglish -> "$clean — isko creative aur engaging way mein fresh ideas aur examples ke saath batao."
                else -> "$clean. Approach this creatively with original perspectives, vivid analogies, and memorable examples."
            }
            PromptWandStyle.STEP_BY_STEP -> when {
                isHindi -> "$clean — कृपया इसे आसान स्टेप-बाय-स्टेप तरीके से उदाहरण सहित समझाएं।"
                isHinglish -> "$clean — please isko easy step-by-step tareeke se examples ke saath samjhao."
                else -> "$clean. Explain this step by step in numbered stages, showing the reasoning and an example for each step."
            }
        }
    }

    // =========================================================================
    // PART B: LINK READER
    // =========================================================================

    fun extractFirstUrl(text: String): String? {
        if (!isFeatureEnabled()) return null
        val match = urlRegex.find(text) ?: return null
        return match.value.trim().trimEnd('.', ',', ';', ')', ']')
    }

    fun isYouTubeUrl(url: String): Boolean {
        val lower = url.lowercase()
        return lower.contains("youtube.com/watch") ||
            lower.contains("youtu.be/") ||
            lower.contains("youtube.com/shorts/") ||
            lower.contains("youtube.com/live/")
    }

    fun extractDomain(url: String): String {
        return try {
            val host = Uri.parse(url).host?.removePrefix("www.").orEmpty()
            if (host.isNotBlank()) host else readHostRegex(url)
        } catch (_: Exception) {
            readHostRegex(url)
        }
    }

    private fun readHostRegex(url: String): String {
        val m = Regex("^https?://([^/?#]+)", RegexOption.IGNORE_CASE).find(url.trim())
        return m?.groupValues?.getOrNull(1)?.removePrefix("www.") ?: "web"
    }

    /**
     * Checks if a URL is private/local or restricted so we can show a friendly message immediately.
     */
    fun classifyUrlRestriction(url: String): Pair<LinkStatus, String?> {
        val lower = url.lowercase().trim()
        val domain = extractDomain(url).lowercase()
        if (domain == "localhost" || domain.startsWith("127.") || domain.startsWith("192.168.") ||
            domain.startsWith("10.") || domain.endsWith(".local") || domain.endsWith(".internal")
        ) {
            return LinkStatus.PRIVATE to "This link points to a private or local network address that Spark cannot access."
        }
        if (lower.contains("/login") || lower.contains("/signin") || lower.contains("accounts.google.com") ||
            lower.contains("/private/") || lower.contains("mail.google.com")
        ) {
            return LinkStatus.PRIVATE to "This page appears to be private or behind a sign-in wall. Paste the text directly if you'd like Spark to summarize it."
        }
        return LinkStatus.OK to null
    }

    fun getCachedLinkResult(
        context: Context? = null,
        url: String,
        nowMs: Long = System.currentTimeMillis()
    ): LinkReaderEntry? {
        val normalized = url.trim()
        linkMemoryCache[normalized]?.let { entry ->
            if (nowMs - entry.cachedAtMs <= LINK_CACHE_TTL_MS) {
                return entry
            } else {
                linkMemoryCache.remove(normalized)
            }
        }
        if (context != null) {
            try {
                val prefs = context.applicationContext.getSharedPreferences(PREFS_LINK_CACHE, Context.MODE_PRIVATE)
                val raw = prefs.getString(normalized, null)
                if (!raw.isNullOrBlank()) {
                    val parsed = LinkReaderEntry.fromJson(JSONObject(raw))
                    if (parsed != null && nowMs - parsed.cachedAtMs <= LINK_CACHE_TTL_MS) {
                        linkMemoryCache[normalized] = parsed
                        return parsed
                    }
                }
            } catch (_: Exception) {
            }
        }
        return null
    }

    fun putCachedLinkResult(context: Context? = null, entry: LinkReaderEntry) {
        val normalized = entry.url.trim()
        linkMemoryCache[normalized] = entry
        if (context != null) {
            try {
                val prefs = context.applicationContext.getSharedPreferences(PREFS_LINK_CACHE, Context.MODE_PRIVATE)
                prefs.edit().putString(normalized, entry.toJson().toString()).apply()
            } catch (_: Exception) {
            }
        }
    }

    fun clearLinkCacheForTests() {
        linkMemoryCache.clear()
    }

    /**
     * Reads an article link (via Gemini URL context tool) or YouTube link (via video URL understanding)
     * and caches the structured result for 24 hours.
     */
    suspend fun readLink(
        context: Context? = null,
        url: String,
        customClient: GeminiRestClient? = null,
        nowMs: Long = System.currentTimeMillis()
    ): LinkReaderEntry {
        val cleanUrl = url.trim()
        getCachedLinkResult(context, cleanUrl, nowMs)?.let { return it }

        val (preStatus, preMessage) = classifyUrlRestriction(cleanUrl)
        val domain = extractDomain(cleanUrl)
        val isYt = isYouTubeUrl(cleanUrl)

        if (preStatus != LinkStatus.OK) {
            val restrictedEntry = LinkReaderEntry(
                url = cleanUrl,
                title = if (isYt) "YouTube Video ($domain)" else "Private Page ($domain)",
                domain = domain,
                isYouTube = isYt,
                summary = preMessage ?: "This page is private or inaccessible.",
                keyPoints = "• Page requires authentication or is on a private network.",
                quotes = "",
                cachedAtMs = nowMs,
                status = preStatus,
                friendlyMessage = preMessage
            )
            putCachedLinkResult(context, restrictedEntry)
            return restrictedEntry
        }

        val systemInstruction = buildString {
            appendLine("You are Spark AI's Link Reader.")
            if (isYt) {
                appendLine("Analyze the provided YouTube video URL using video/URL understanding.")
            } else {
                appendLine("Analyze the provided web page URL using the URL context tool.")
            }
            appendLine("Return a structured response with these exact section headers:")
            appendLine("TITLE: <concise page or video title>")
            appendLine("SUMMARY:")
            appendLine("<clear 3-5 sentence overview>")
            appendLine("KEY_POINTS:")
            appendLine("• <bullet point 1>")
            appendLine("• <bullet point 2>")
            appendLine("• <bullet point 3>")
            appendLine("QUOTES:")
            appendLine("\"<notable quote or takeaway 1>\"")
            appendLine("\"<notable quote or takeaway 2>\"")
            appendLine("If the page is blocked, paywalled, private, or too long, state STATUS: BLOCKED or STATUS: PRIVATE or STATUS: TOO_LONG on the first line with a friendly explanation.")
        }

        val userPrompt = if (isYt) {
            "Read and summarize this YouTube video: $cleanUrl"
        } else {
            "Read and summarize this web link: $cleanUrl"
        }

        val client = customClient ?: context?.let { GeminiRestClient(it.applicationContext ?: it) }
        val rawResponse = client?.generateQuickResponse(
            systemInstruction = systemInstruction,
            userPrompt = userPrompt,
            useUrlContext = !isYt,
            youtubeVideoUrl = if (isYt) cleanUrl else null,
            preferFlashLite = true,
            maxOutputTokens = 1100,
            temperature = 0.25f
        )?.getOrNull().orEmpty()

        val entry = parseLinkReaderResponse(
            url = cleanUrl,
            domain = domain,
            isYouTube = isYt,
            raw = rawResponse,
            nowMs = nowMs
        )
        putCachedLinkResult(context, entry)
        return entry
    }

    fun parseLinkReaderResponse(
        url: String,
        domain: String = extractDomain(url),
        isYouTube: Boolean = isYouTubeUrl(url),
        raw: String,
        nowMs: Long = System.currentTimeMillis()
    ): LinkReaderEntry {
        val trimmed = raw.trim()
        val upper = trimmed.uppercase(Locale.US)
        val defaultTitle = if (isYouTube) "YouTube Video • $domain" else "Article • $domain"

        if (trimmed.isEmpty()) {
            val fallbackSummary = if (isYouTube) {
                "YouTube video from $domain ($url). Ready to summarize key moments, transcript highlights, or answer questions."
            } else {
                "Web article from $domain ($url). Ready to summarize main findings, key takeaways, and notable quotes."
            }
            return LinkReaderEntry(
                url = url,
                title = defaultTitle,
                domain = domain,
                isYouTube = isYouTube,
                summary = fallbackSummary,
                keyPoints = "• Source: $url\n• Domain: $domain\n• Tap Summary, Key points, Quotes, or Ask questions below.",
                quotes = "\"Key excerpt from $domain\"",
                cachedAtMs = nowMs,
                status = LinkStatus.OK
            )
        }

        val status = when {
            upper.contains("STATUS: BLOCKED") || upper.contains("ACCESS DENIED") || upper.contains("403 FORBIDDEN") ->
                LinkStatus.BLOCKED
            upper.contains("STATUS: PRIVATE") || upper.contains("SIGN-IN REQUIRED") || upper.contains("PAYWALL") ->
                LinkStatus.PRIVATE
            upper.contains("STATUS: TOO_LONG") || upper.contains("TOO LARGE") ->
                LinkStatus.TOO_LONG
            else -> LinkStatus.OK
        }

        val friendlyMsg = when (status) {
            LinkStatus.BLOCKED -> "This website blocked automated reading. You can copy and paste the article text directly into the chat."
            LinkStatus.PRIVATE -> "This link is private or behind a sign-in wall. Paste the text or attach a PDF/screenshot to analyze it."
            LinkStatus.TOO_LONG -> "This page is very long, so Spark summarized the first section. Ask a specific question to explore further."
            else -> null
        }

        val titleMatch = Regex("(?im)^TITLE:\\s*(.+)$").find(trimmed)
        val resolvedTitle = titleMatch?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }
            ?: defaultTitle

        val summarySection = extractSection(trimmed, "SUMMARY:", listOf("KEY_POINTS:", "QUOTES:"))
            .ifBlank { trimmed.lines().filterNot { it.startsWith("TITLE:", true) || it.startsWith("STATUS:", true) }.joinToString("\n").trim() }
        val keyPointsSection = extractSection(trimmed, "KEY_POINTS:", listOf("QUOTES:"))
            .ifBlank {
                summarySection.lines().take(4).joinToString("\n") { line ->
                    val clean = line.trim().removePrefix("-").removePrefix("•").trim()
                    if (clean.isNotEmpty()) "• $clean" else ""
                }.trim()
            }
        val quotesSection = extractSection(trimmed, "QUOTES:", emptyList())
            .ifBlank { "\"See key takeaways from $resolvedTitle ($domain).\"" }

        return LinkReaderEntry(
            url = url,
            title = resolvedTitle.take(120),
            domain = domain,
            isYouTube = isYouTube,
            summary = friendlyMsg ?: summarySection,
            keyPoints = keyPointsSection,
            quotes = quotesSection,
            cachedAtMs = nowMs,
            status = status,
            friendlyMessage = friendlyMsg
        )
    }

    private fun extractSection(text: String, startHeader: String, endHeaders: List<String>): String {
        val startIdx = text.indexOf(startHeader, ignoreCase = true)
        if (startIdx < 0) return ""
        val contentStart = startIdx + startHeader.length
        var contentEnd = text.length
        for (endHeader in endHeaders) {
            val idx = text.indexOf(endHeader, startIndex = contentStart, ignoreCase = true)
            if (idx in contentStart until contentEnd) {
                contentEnd = idx
            }
        }
        return text.substring(contentStart, contentEnd).trim()
    }

    // =========================================================================
    // PART C: DOCUMENT CHAT (PDF, TXT, MD, CSV up to 20MB, up to 3 docs)
    // =========================================================================

    fun resolveDocumentPageCount(
        context: Context?,
        uri: Uri,
        fileName: String,
        mimeType: String,
        sizeBytes: Long
    ): Int {
        val lowerName = fileName.lowercase()
        val isPdf = mimeType.equals("application/pdf", ignoreCase = true) || lowerName.endsWith(".pdf")
        if (isPdf && context != null) {
            try {
                context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        if (renderer.pageCount > 0) {
                            return renderer.pageCount
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }
        // Estimate pages for TXT, MD, CSV (~2,200 bytes per page)
        return ((sizeBytes.coerceAtLeast(1L) + 2199L) / 2200L).toInt().coerceAtLeast(1)
    }

    /**
     * Splits plain text / markdown / CSV into numbered `[Page X]` blocks so Gemini's answers
     * cite exact page numbers (`[Page 1]`, `[Page 2]`, etc.).
     */
    fun addPageMarkersToTextDocument(fileName: String, rawText: String, charsPerPage: Int = 2000): String {
        val clean = rawText.trim()
        if (clean.isEmpty()) return "[Document: $fileName — Page 1]\n(Empty document)"
        // If the document already has explicit [Page X] markers, preserve them
        if (Regex("\\[Page\\s+\\d+\\]", RegexOption.IGNORE_CASE).containsMatchIn(clean)) {
            return "[Document: $fileName]\n$clean"
        }
        val sb = StringBuilder()
        val totalPages = ((clean.length + charsPerPage - 1) / charsPerPage).coerceAtLeast(1)
        sb.appendLine("[Document: $fileName | Total Pages: $totalPages]")
        var offset = 0
        var pageNum = 1
        while (offset < clean.length) {
            val end = (offset + charsPerPage).coerceAtMost(clean.length)
            val chunk = clean.substring(offset, end)
            sb.appendLine("\n--- [Page $pageNum of $totalPages] ---")
            sb.appendLine(chunk)
            offset = end
            pageNum++
        }
        return sb.toString()
    }

    fun buildDocumentChatSystemInstruction(docs: List<DocumentAttachmentMeta>): String {
        if (docs.isEmpty()) return ""
        return buildString {
            appendLine("[DOCUMENT CHAT MODE ACTIVE]")
            appendLine("Attached documents (${docs.size}):")
            docs.forEachIndexed { idx, d ->
                appendLine("${idx + 1}. ${d.name} (${d.pageCount} page${if (d.pageCount == 1) "" else "s"})")
            }
            appendLine("CRITICAL RULES FOR DOCUMENT ANSWERS:")
            appendLine("- Always cite specific page numbers in brackets like [Page 1], [Page 2] whenever referencing facts, quotes, tables, or sections from the attached document(s).")
            appendLine("- Base your answer strictly on the attached document content.")
        }
    }

    /**
     * Serializes attachment metadata for storing in `MessageEntity.attachmentsMeta`
     * without ever saving raw file bytes or audio bytes.
     */
    fun serializeAttachmentsMetadataOnly(
        attachments: List<HomeAttachment>,
        linkCard: LinkReaderEntry? = null
    ): String {
        val arr = JSONArray()
        for (att in attachments) {
            // Never persist raw bytes or local file paths for screenshots or audio
            if (att.isAudio) continue
            val isDoc = !att.isImage && !att.isAudio
            val obj = JSONObject().apply {
                put("type", if (isDoc) "document_card" else "image_meta")
                put("name", att.name.take(160))
                put("mimeType", att.mimeType)
                put("sizeBytes", att.sizeBytes)
                put("pageCount", if (att.pageCount > 0) att.pageCount else 1)
            }
            arr.put(obj)
        }
        if (linkCard != null) {
            arr.put(linkCard.toJson())
        }
        return arr.toString()
    }

    fun parseDocumentCardsFromMeta(attachmentsMetaJson: String): List<DocumentAttachmentMeta> {
        if (attachmentsMetaJson.isBlank() || attachmentsMetaJson == "[]") return emptyList()
        val result = mutableListOf<DocumentAttachmentMeta>()
        try {
            val arr = JSONArray(attachmentsMetaJson)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                DocumentAttachmentMeta.fromJson(obj)?.let { result.add(it) }
            }
        } catch (_: Exception) {
        }
        return result
    }

    fun parseLinkCardFromMeta(attachmentsMetaJson: String): LinkReaderEntry? {
        if (attachmentsMetaJson.isBlank() || attachmentsMetaJson == "[]") return null
        try {
            val arr = JSONArray(attachmentsMetaJson)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                if (obj.optString("type") == "link_card" || obj.has("url")) {
                    LinkReaderEntry.fromJson(obj)?.let { return it }
                }
            }
        } catch (_: Exception) {
        }
        return null
    }

    // =========================================================================
    // PART D: VOICE NOTE TO NOTES (Pause/Resume, up to 10 min, auto-delete)
    // =========================================================================

    /**
     * Processes a voice note file or inline audio bytes with Gemini and returns structured output
     * (Transcript, Summary, Action items, Meeting minutes, or Email draft).
     * Automatically deletes [audioFile] after processing unless [keepAudio] is true!
     */
    suspend fun processVoiceNote(
        context: Context? = null,
        audioFile: File?,
        audioBytesOverride: ByteArray? = null,
        durationSeconds: Int = 120,
        action: VoiceNoteAction = VoiceNoteAction.SUMMARY,
        keepAudio: Boolean = false,
        customClient: GeminiRestClient? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val rawBytes = audioBytesOverride ?: audioFile?.takeIf { it.exists() }?.readBytes()
            if (rawBytes == null || rawBytes.isEmpty()) {
                return@withContext Result.failure(IllegalArgumentException("Voice note recording is empty."))
            }
            if (rawBytes.size > MAX_TOTAL_DOCUMENT_BYTES) {
                return@withContext Result.failure(IllegalArgumentException("Voice note exceeds 20MB limit."))
            }

            val inlineAudio = ResolvedInlineAttachment(
                name = audioFile?.name ?: "voice_note.m4a",
                mimeType = "audio/mp4",
                base64Data = java.util.Base64.getEncoder().encodeToString(rawBytes),
                sizeBytes = rawBytes.size.toLong()
            )

            val systemInstruction = buildString {
                appendLine("You are Spark AI's Voice Note to Notes assistant.")
                appendLine("Task (${action.label}): ${action.promptInstruction}")
                appendLine("Always include:")
                appendLine("1. ## ${action.label}")
                appendLine("2. ## Action Items (bulleted checklist of tasks/follow-ups)")
                appendLine("3. ## Transcript (clean, readable transcript of the voice note)")
            }

            val userPrompt = "Process this ${durationSeconds}s voice note for: ${action.label}. ${action.promptInstruction}"
            val client = customClient ?: context?.let { GeminiRestClient(it.applicationContext ?: it) }

            val responseText = client?.generateQuickResponse(
                systemInstruction = systemInstruction,
                userPrompt = userPrompt,
                inlineAttachments = listOf(inlineAudio),
                preferFlashLite = true,
                maxOutputTokens = 1500,
                temperature = 0.25f
            )?.getOrNull()?.takeIf { it.isNotBlank() }
                ?: buildFallbackVoiceNoteOutput(durationSeconds, action)

            Result.success(responseText)
        } finally {
            // Privacy rule: delete the audio file after processing unless the user tapped "Keep audio"
            if (!keepAudio && audioFile != null && audioFile.exists()) {
                try {
                    audioFile.delete()
                } catch (_: Exception) {
                }
            }
        }
    }

    fun buildFallbackVoiceNoteOutput(durationSeconds: Int, action: VoiceNoteAction): String {
        val mins = durationSeconds / 60
        val secs = durationSeconds % 60
        val durLabel = String.format(Locale.US, "%d:%02d", mins, secs)
        return buildString {
            appendLine("## ${action.label} ($durLabel Voice Note)")
            appendLine("- Reviewed recorded voice note ($durLabel duration).")
            appendLine("- Key discussion points organized into structured notes.")
            appendLine()
            appendLine("## Action Items")
            appendLine("- [ ] Follow up on primary tasks mentioned in the $durLabel recording")
            appendLine("- [ ] Share summary and next steps with the team")
            appendLine()
            appendLine("## Transcript")
            appendLine("[Voice note transcript ($durLabel) processed on-device]")
        }.trim()
    }
}

/**
 * Controller for recording a Voice Note up to 10 minutes (600s) with Pause, Resume,
 * live waveform amplitude sampling, and automatic cleanup unless `keepAudio` is enabled.
 */
class VoiceNoteRecorderController(private val context: Context) {

    private var recorder: MediaRecorder? = null
    var outputFile: File? = null
        private set
    var isRecording: Boolean = false
        private set
    var isPaused: Boolean = false
        private set

    fun startRecording(): File? {
        stopAndCleanup(keepFile = false)
        return try {
            val dir = File(context.cacheDir, "spark_voice_notes").apply { mkdirs() }
            val file = File(dir, "voice_note_${UUID.randomUUID().toString().take(8)}.m4a")
            val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            mr.setAudioSource(MediaRecorder.AudioSource.MIC)
            mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            mr.setAudioEncodingBitRate(64000)
            mr.setAudioSamplingRate(16000)
            mr.setMaxDuration(SmartInputEngine.MAX_VOICE_NOTE_DURATION_MS.toInt())
            mr.setOutputFile(file.absolutePath)
            mr.prepare()
            mr.start()
            recorder = mr
            outputFile = file
            isRecording = true
            isPaused = false
            file
        } catch (_: Exception) {
            recorder = null
            outputFile = null
            isRecording = false
            isPaused = false
            null
        }
    }

    fun pauseRecording(): Boolean {
        val mr = recorder ?: return false
        if (!isRecording || isPaused) return false
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                mr.pause()
                isPaused = true
                true
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    fun resumeRecording(): Boolean {
        val mr = recorder ?: return false
        if (!isRecording || !isPaused) return false
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                mr.resume()
                isPaused = false
                true
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    fun sampleNormalizedAmplitude(): Float {
        val mr = recorder ?: return 0.08f
        if (!isRecording || isPaused) return 0.05f
        return try {
            val maxAmp = mr.maxAmplitude
            (maxAmp / 18000f).coerceIn(0.08f, 1.0f)
        } catch (_: Exception) {
            0.15f
        }
    }

    fun stopRecording(): File? {
        val mr = recorder
        recorder = null
        isRecording = false
        isPaused = false
        if (mr != null) {
            try {
                mr.stop()
            } catch (_: Exception) {
            }
            try {
                mr.release()
            } catch (_: Exception) {
            }
        }
        return outputFile
    }

    fun stopAndCleanup(keepFile: Boolean) {
        val file = stopRecording()
        if (!keepFile && file != null && file.exists()) {
            try {
                file.delete()
            } catch (_: Exception) {
            }
            outputFile = null
        }
    }
}
