package com.example.data.chat.output

import android.util.Log
import com.example.BuildConfig
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

/**
 * Incremental, chunk-safe parser for Spark Output Protocol v1 / v1.1 (`blocks_v11`).
 *
 * v1.1 Guarantees (§3 SH1–SH4):
 * - Chunk-safe state-machine extractor: splitting a reply at ANY character index produces
 *   zero raw JSON flicker while streaming and identical final segments when complete.
 * - Handles normal tags, self-closing tags with `data='...'` / `query='...'`, JSON in fenced
 *   code blocks inside OR right after a tag, HTML-entity-escaped tags (`&lt;spark-block`),
 *   BOM / zero-width chars, smart quotes, CRLF, and case-insensitive tag names.
 * - Tolerant JSON5/jsonrepair pre-parser (trailing commas, comments, single quotes, unquoted keys)
 *   + flexible numeric coercion (`"1,200"`, `"₹45,000"`).
 * - Full SH3 alias map (`type="line"` -> CHART with variant LINE; `pie` -> DONUT; `photos` -> IMAGES, etc.).
 * - [SparkBlockRecovery] provides deterministic fallbacks so production users never see red error cards.
 */
object SparkBlockParser {

    private const val TAG = "SparkBlockParser"
    private const val MAX_UI_HTML_BYTES = 60 * 1024

    private val OPEN_TAG_REGEX = Regex(
        """<spark-block(?:\s+([^>]*?))?\s*(/?)>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val CLOSE_TAG_REGEX = Regex(
        """</spark-block\s*>""",
        setOf(RegexOption.IGNORE_CASE)
    )
    private val ATTR_REGEX = Regex(
        """([a-zA-Z0-9_-]+)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'=<>`/]+))""",
        setOf(RegexOption.DOT_MATCHES_ALL)
    )
    private val FOLLOWING_FENCE_REGEX = Regex(
        """^\s*```(?:json|json5|html|xml)?\s*\n([\s\S]*?)\n?```""",
        setOf(RegexOption.IGNORE_CASE)
    )
    private val ZERO_WIDTH_REGEX = Regex("""[\uFEFF\u200B\u200C\u200D\u2060]""")

    fun containsSparkBlock(raw: String): Boolean {
        return raw.contains("<spark-block", ignoreCase = true) ||
            raw.contains("&lt;spark-block", ignoreCase = true)
    }

    /**
     * Pre-normalizes BOM, zero-width chars, CRLF, and HTML-entity-escaped `<spark-block>` tags.
     */
    internal fun normalizeEnvelopeText(raw: String): String {
        if (raw.isEmpty()) return raw
        var s = raw.replace("\r\n", "\n").replace('\r', '\n')
        s = ZERO_WIDTH_REGEX.replace(s, "")
        if (s.contains("&lt;spark-block", ignoreCase = true) || s.contains("&lt;/spark-block", ignoreCase = true)) {
            s = s.replace(Regex("""&lt;(\s*/?\s*spark-block\b[^&]*?)&gt;""", RegexOption.IGNORE_CASE)) { m ->
                "<" + unescapeHtmlEntities(m.groupValues[1]) + ">"
            }
        }
        return s
    }

    fun parse(raw: String, isStreaming: Boolean = false): List<SparkContentSegment> {
        if (raw.isEmpty()) return emptyList()
        val normalized = normalizeEnvelopeText(raw)
        if (!containsSparkBlock(normalized)) {
            // While streaming, guard against a trailing partial tag like "<spark-" or "<spark-bl"
            if (isStreaming) {
                val partialIdx = findTrailingPartialOpenTag(normalized, 0)
                if (partialIdx >= 0) {
                    val out = mutableListOf<SparkContentSegment>()
                    val before = normalized.substring(0, partialIdx)
                    if (before.isNotBlank()) out.add(SparkContentSegment.Markdown(before))
                    out.add(SparkContentSegment.StreamingSkeleton(SparkBlockType.UNKNOWN))
                    return out
                }
            }
            return listOf(SparkContentSegment.Markdown(normalized))
        }

        val segments = mutableListOf<SparkContentSegment>()
        var cursor = 0
        var blockCounter = 0

        while (cursor < normalized.length) {
            val openMatch = OPEN_TAG_REGEX.find(normalized, startIndex = cursor)
            if (openMatch == null) {
                val partialIdx = if (isStreaming) findTrailingPartialOpenTag(normalized, cursor) else -1
                if (partialIdx >= cursor) {
                    val before = normalized.substring(cursor, partialIdx)
                    if (before.isNotBlank()) segments.add(SparkContentSegment.Markdown(before))
                    segments.add(SparkContentSegment.StreamingSkeleton(SparkBlockType.UNKNOWN))
                } else {
                    val tail = normalized.substring(cursor)
                    if (tail.isNotBlank()) segments.add(SparkContentSegment.Markdown(tail))
                }
                break
            }

            if (openMatch.range.first > cursor) {
                val md = normalized.substring(cursor, openMatch.range.first)
                if (md.isNotBlank()) {
                    segments.add(SparkContentSegment.Markdown(md))
                }
            }

            val attrsRaw = openMatch.groupValues[1]
            val isSelfClosing = openMatch.groupValues[2] == "/"
            val attrs = parseAttributes(attrsRaw)
            val rawType = attrs["type"] ?: attrs["kind"] ?: ""
            val (blockType, aliasVariant) = SparkBlockType.fromWireWithVariant(rawType)
            val attrTitle = attrs["title"]?.trim()?.takeIf { it.isNotBlank() }
            val attrId = attrs["id"]?.trim()?.takeIf { it.isNotBlank() }
            val attrData = (attrs["data"] ?: attrs["payload"] ?: attrs["json"])
                ?.let { unescapeHtmlEntities(it).trim() }
                ?.takeIf { it.isNotBlank() }
            val attrQuery = attrs["query"]?.let { unescapeHtmlEntities(it).trim() }?.takeIf { it.isNotBlank() }
            val contentStart = openMatch.range.last + 1

            if (isSelfClosing) {
                blockCounter += 1
                val blockId = attrId ?: "${blockType.wireName}_$blockCounter"
                var nextCursor = contentStart
                var payloadRaw = attrData.orEmpty()
                if (payloadRaw.isBlank()) {
                    // Check for a fenced JSON/HTML block placed right after a self-closing tag
                    val fenceMatch = FOLLOWING_FENCE_REGEX.find(normalized.substring(contentStart))
                    if (fenceMatch != null) {
                        payloadRaw = fenceMatch.groupValues[1].trim()
                        nextCursor = contentStart + fenceMatch.range.last + 1
                    } else if (blockType == SparkBlockType.IMAGES && !attrQuery.isNullOrBlank()) {
                        payloadRaw = JSONObject().put("query", attrQuery).put("layout", attrs["layout"] ?: "mosaic").toString()
                    }
                }
                segments.add(
                    parseSingleBlock(
                        blockId = blockId,
                        rawType = rawType,
                        blockType = blockType,
                        aliasVariant = aliasVariant,
                        attrTitle = attrTitle,
                        attrQuery = attrQuery,
                        payloadRaw = payloadRaw,
                        wasTruncated = false
                    )
                )
                cursor = nextCursor
                continue
            }

            val closeMatch = CLOSE_TAG_REGEX.find(normalized, startIndex = contentStart)
            if (closeMatch == null) {
                if (isStreaming) {
                    if (blockType != SparkBlockType.SUGGEST) {
                        segments.add(SparkContentSegment.StreamingSkeleton(blockType, attrTitle))
                    }
                } else {
                    val unclosedPayload = normalized.substring(contentStart).trim().ifBlank { attrData.orEmpty() }
                    blockCounter += 1
                    val blockId = attrId ?: "${blockType.wireName}_$blockCounter"
                    // Attempt to salvage complete or repairable payload even if closing tag was truncated
                    val salvaged = if (unclosedPayload.isNotBlank()) {
                        parseSingleBlock(
                            blockId = blockId,
                            rawType = rawType,
                            blockType = blockType,
                            aliasVariant = aliasVariant,
                            attrTitle = attrTitle,
                            attrQuery = attrQuery,
                            payloadRaw = unclosedPayload,
                            wasTruncated = true
                        )
                    } else {
                        SparkContentSegment.MalformedBlock(
                            rawType = rawType.ifBlank { blockType.wireName },
                            rawPayload = unclosedPayload,
                            reason = "incomplete",
                            resolvedType = blockType
                        )
                    }
                    if (salvaged is SparkContentSegment.RenderedBlock) {
                        SparkOutputAnalytics.logBlockRepaired(blockType.wireName, "unclosed_tag_salvage")
                        segments.add(salvaged.copy(wasRecovered = true))
                    } else {
                        val mal = salvaged as SparkContentSegment.MalformedBlock
                        logDebugParseFailure(rawType, mal.reason, normalized)
                        segments.add(mal.copy(reason = "incomplete"))
                    }
                }
                break
            }

            var payloadRaw = normalized.substring(contentStart, closeMatch.range.first).trim()
            var nextCursor = closeMatch.range.last + 1
            if (payloadRaw.isBlank()) {
                if (!attrData.isNullOrBlank()) {
                    payloadRaw = attrData
                } else {
                    val tailSlice = normalized.substring(nextCursor)
                    val fenceMatch = FOLLOWING_FENCE_REGEX.find(tailSlice)
                    if (fenceMatch != null) {
                        payloadRaw = fenceMatch.groupValues[1].trim()
                        nextCursor += fenceMatch.range.last + 1
                    } else if (blockType == SparkBlockType.IMAGES && !attrQuery.isNullOrBlank()) {
                        payloadRaw = JSONObject().put("query", attrQuery).put("layout", attrs["layout"] ?: "mosaic").toString()
                    }
                }
            }

            blockCounter += 1
            val blockId = attrId ?: "${blockType.wireName}_$blockCounter"
            val parsed = parseSingleBlock(
                blockId = blockId,
                rawType = rawType,
                blockType = blockType,
                aliasVariant = aliasVariant,
                attrTitle = attrTitle,
                attrQuery = attrQuery,
                payloadRaw = payloadRaw,
                wasTruncated = false
            )
            if (parsed is SparkContentSegment.MalformedBlock) {
                logDebugParseFailure(rawType, parsed.reason, normalized)
                SparkOutputAnalytics.recordBlockOutcome(false, rawType.ifBlank { blockType.wireName }, parsed.reason)
            } else if (parsed is SparkContentSegment.RenderedBlock) {
                SparkOutputAnalytics.recordBlockOutcome(true, parsed.payload.blockType.wireName)
            }
            segments.add(parsed)
            cursor = nextCursor
        }

        return segments
    }

    /**
     * Checks if `text` ends with an incomplete opening tag prefix such as `<`, `<s`, `<spark-block type="chart"`.
     */
    private fun findTrailingPartialOpenTag(text: String, fromIndex: Int): Int {
        val lastLt = text.lastIndexOf('<')
        if (lastLt < fromIndex) return -1
        val tail = text.substring(lastLt)
        if (tail.contains('>')) return -1
        val lowerTail = tail.lowercase()
        val prefix = "<spark-block"
        val isPrefixOfTag = prefix.startsWith(lowerTail) || lowerTail.startsWith(prefix)
        return if (isPrefixOfTag) lastLt else -1
    }

    /**
     * Produces clean, natural spoken text for Read-Aloud (TTS), skipping raw JSON/HTML payloads
     * and summarizing each structured block in one crisp sentence.
     */
    fun stripBlocksForTts(raw: String): String {
        if (raw.isBlank()) return ""
        val segments = parse(raw, isStreaming = false)
        return segments.mapNotNull { seg ->
            when (seg) {
                is SparkContentSegment.Markdown -> seg.text.trim().takeIf { it.isNotBlank() }
                is SparkContentSegment.RenderedBlock -> {
                    val p = seg.payload
                    val title = p.title.takeIf { it.isNotBlank() }
                    when (p) {
                        is SparkChartPayload -> title?.let { "Chart: $it." } ?: "Interactive chart shown."
                        is SparkImagesPayload -> title?.let { "Images: $it." } ?: "Visual gallery shown."
                        is SparkComparePayload -> p.verdict?.takeIf { it.isNotBlank() }
                            ?: title?.let { "Comparison: $it." }
                            ?: "Comparison table shown."
                        is SparkAskPayload -> title?.let { "Quick questions: $it." } ?: "Quick questions shown."
                        is SparkForkPayload -> title?.let { "Options to choose: $it." } ?: "Choice options shown."
                        is SparkFileTreePayload -> title?.let { "Project roadmap: $it." } ?: "Project roadmap shown."
                        is SparkUiPreviewPayload -> title?.let { "Interactive UI preview: $it." } ?: "Interactive UI preview shown."
                        is SparkLinksPayload -> title?.let { "Verified links: $it." } ?: "Verified links shown."
                        is SparkSuggestPayload -> null
                    }
                }
                is SparkContentSegment.StreamingSkeleton -> null
                is SparkContentSegment.MalformedBlock -> null
            }
        }.joinToString("\n\n").trim()
    }

    private fun parseAttributes(attrText: String): Map<String, String> {
        val out = mutableMapOf<String, String>()
        val clean = normalizeSmartQuotes(unescapeHtmlEntities(attrText))
        ATTR_REGEX.findAll(clean).forEach { match ->
            val key = match.groupValues[1].lowercase()
            val value = match.groupValues[2].ifEmpty {
                match.groupValues[3].ifEmpty { match.groupValues[4] }
            }
            out[key] = value
        }
        return out
    }

    private fun parseSingleBlock(
        blockId: String,
        rawType: String,
        blockType: SparkBlockType,
        aliasVariant: SparkChartType?,
        attrTitle: String?,
        attrQuery: String?,
        payloadRaw: String,
        wasTruncated: Boolean
    ): SparkContentSegment {
        if (payloadRaw.isBlank()) {
            // If images tag had query attribute we already converted it; otherwise mark empty/incomplete
            return SparkContentSegment.MalformedBlock(
                rawType = rawType.ifBlank { blockType.wireName },
                rawPayload = payloadRaw,
                reason = if (wasTruncated) "incomplete" else "Empty block payload",
                resolvedType = blockType
            )
        }

        if (blockType == SparkBlockType.UI) {
            return parseUiBlock(blockId, attrTitle, payloadRaw)
        }

        if (blockType == SparkBlockType.UNKNOWN) {
            // Try inferring type from JSON payload structure when model used an unknown type attribute
            val inferred = tryInferPayloadFromJson(blockId, attrTitle, payloadRaw)
            if (inferred != null) {
                SparkOutputAnalytics.logBlockRepaired(inferred.blockType.wireName, "inferred_from_payload")
                return SparkContentSegment.RenderedBlock(blockId = blockId, payload = inferred, wasRecovered = true)
            }
            return SparkContentSegment.MalformedBlock(
                rawType = rawType.ifBlank { "unknown" },
                rawPayload = payloadRaw,
                reason = "Unsupported block type '$rawType'",
                resolvedType = SparkBlockType.UNKNOWN
            )
        }

        val cleanedJson = stripOptionalCodeFences(payloadRaw)
        val obj = parseTolerantJsonObject(cleanedJson)
            ?: return SparkContentSegment.MalformedBlock(
                rawType = rawType.ifBlank { blockType.wireName },
                rawPayload = payloadRaw,
                reason = if (wasTruncated) "incomplete" else "Invalid JSON payload",
                resolvedType = blockType
            )

        return try {
            val payload: SparkBlockPayload? = when (blockType) {
                SparkBlockType.ASK -> parseAsk(blockId, attrTitle, obj)
                SparkBlockType.FORK -> parseFork(blockId, attrTitle, obj)
                SparkBlockType.IMAGES -> parseImages(attrTitle, attrQuery, obj)
                SparkBlockType.CHART -> parseChart(blockId, attrTitle, obj, aliasVariant)
                SparkBlockType.COMPARE -> parseCompare(attrTitle, obj)
                SparkBlockType.FILETREE -> parseFileTree(attrTitle, obj)
                SparkBlockType.LINKS -> parseLinks(attrTitle, obj)
                SparkBlockType.SUGGEST -> parseSuggest(attrTitle, obj)
                SparkBlockType.UI, SparkBlockType.UNKNOWN -> null
            }
            if (payload != null) {
                SparkContentSegment.RenderedBlock(blockId = blockId, payload = payload)
            } else {
                SparkContentSegment.MalformedBlock(
                    rawType = rawType.ifBlank { blockType.wireName },
                    rawPayload = payloadRaw,
                    reason = "Missing required fields for '${blockType.wireName}' block",
                    resolvedType = blockType
                )
            }
        } catch (e: Exception) {
            SparkContentSegment.MalformedBlock(
                rawType = rawType.ifBlank { blockType.wireName },
                rawPayload = payloadRaw,
                reason = e.message ?: "Block validation failed",
                resolvedType = blockType
            )
        }
    }

    private fun tryInferPayloadFromJson(blockId: String, attrTitle: String?, raw: String): SparkBlockPayload? {
        val obj = parseTolerantJsonObject(stripOptionalCodeFences(raw)) ?: return null
        return when {
            obj.has("series") -> parseChart(blockId, attrTitle, obj, null)
            obj.has("questions") || obj.has("groups") && obj.optJSONArray("items") == null -> parseAsk(blockId, attrTitle, obj)
            obj.has("nodes") || obj.has("phases") -> parseFileTree(attrTitle, obj)
            obj.has("items") && (obj.has("rows") || obj.has("groups")) -> parseCompare(attrTitle, obj)
            obj.has("items") && obj.optJSONArray("items")?.opt(0) is String -> parseSuggest(attrTitle, obj)
            obj.has("items") && obj.optJSONArray("items")?.optJSONObject(0)?.has("url") == true -> parseLinks(attrTitle, obj)
            obj.has("items") || obj.has("query") -> parseImages(attrTitle, null, obj)
            obj.has("options") -> parseFork(blockId, attrTitle, obj)
            else -> null
        }
    }

    /**
     * SH2 Tolerant JSON5 / jsonrepair parser.
     * Handles smart quotes, HTML entities, comments, trailing commas, single-quoted strings,
     * unquoted keys, top-level arrays (wrapped into `{"items": ...}`), and minor truncation.
     */
    fun parseTolerantJsonObject(raw: String): JSONObject? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null

        // Fast path: strict JSON
        if (trimmed.startsWith("{")) {
            try {
                return JSONObject(trimmed)
            } catch (_: Exception) {
            }
        }

        val repaired = repairJsonPayload(trimmed)
        if (repaired.startsWith("[")) {
            try {
                val arr = JSONArray(repaired)
                return JSONObject().put("items", arr)
            } catch (_: Exception) {
            }
        }
        return try {
            JSONObject(repaired)
        } catch (_: Exception) {
            // Try extracting the outermost `{ ... }` substring if model included stray text
            val firstBrace = repaired.indexOf('{')
            val lastBrace = repaired.lastIndexOf('}')
            if (firstBrace >= 0 && lastBrace > firstBrace) {
                try {
                    JSONObject(repaired.substring(firstBrace, lastBrace + 1))
                } catch (_: Exception) {
                    null
                }
            } else {
                null
            }
        }
    }

    fun repairJsonPayload(raw: String): String {
        var s = normalizeSmartQuotes(unescapeHtmlEntities(raw.trim()))
        s = ZERO_WIDTH_REGEX.replace(s, "")
        s = stripJsonComments(s)
        s = convertSingleQuotedStringsToDouble(s)
        // Quote unquoted object keys: { key: ... or , key: ...
        s = Regex("""([{,]\s*)([A-Za-z_][A-Za-z0-9_-]*)(\s*:)""").replace(s) { m ->
            "${m.groupValues[1]}\"${m.groupValues[2]}\"${m.groupValues[3]}"
        }
        // Remove trailing commas before } or ]
        s = Regex(""",(\s*[}\]])""").replace(s, "$1")
        // Balance minor unclosed braces/brackets (e.g. stream truncated by 1-2 chars)
        s = balanceMinorUnclosedDelimiters(s)
        return s.trim()
    }

    private fun normalizeSmartQuotes(input: String): String {
        return input
            .replace('\u201C', '"')
            .replace('\u201D', '"')
            .replace('\u201E', '"')
            .replace('\u2018', '\'')
            .replace('\u2019', '\'')
    }

    private fun unescapeHtmlEntities(input: String): String {
        if (!input.contains('&')) return input
        return input
            .replace("&quot;", "\"")
            .replace("&#34;", "\"")
            .replace("&apos;", "'")
            .replace("&#39;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&amp;", "&")
    }

    private fun stripJsonComments(input: String): String {
        val sb = StringBuilder(input.length)
        var i = 0
        var inDouble = false
        var inSingle = false
        while (i < input.length) {
            val ch = input[i]
            val next = input.getOrNull(i + 1)
            if (inDouble) {
                sb.append(ch)
                if (ch == '\\' && next != null) {
                    sb.append(next)
                    i += 2
                    continue
                }
                if (ch == '"') inDouble = false
                i++
                continue
            }
            if (inSingle) {
                sb.append(ch)
                if (ch == '\\' && next != null) {
                    sb.append(next)
                    i += 2
                    continue
                }
                if (ch == '\'') inSingle = false
                i++
                continue
            }
            if (ch == '"') {
                inDouble = true
                sb.append(ch)
                i++
            } else if (ch == '\'') {
                inSingle = true
                sb.append(ch)
                i++
            } else if (ch == '/' && next == '/') {
                i += 2
                while (i < input.length && input[i] != '\n') i++
            } else if (ch == '/' && next == '*') {
                i += 2
                while (i + 1 < input.length && !(input[i] == '*' && input[i + 1] == '/')) i++
                i += 2
            } else {
                sb.append(ch)
                i++
            }
        }
        return sb.toString()
    }

    private fun convertSingleQuotedStringsToDouble(input: String): String {
        if (!input.contains('\'')) return input
        val sb = StringBuilder(input.length)
        var i = 0
        var inDouble = false
        while (i < input.length) {
            val ch = input[i]
            if (inDouble) {
                sb.append(ch)
                if (ch == '\\' && i + 1 < input.length) {
                    sb.append(input[i + 1])
                    i += 2
                    continue
                }
                if (ch == '"') inDouble = false
                i++
            } else if (ch == '"') {
                inDouble = true
                sb.append(ch)
                i++
            } else if (ch == '\'') {
                sb.append('"')
                i++
                while (i < input.length && input[i] != '\'') {
                    val inner = input[i]
                    when {
                        inner == '\\' && i + 1 < input.length -> {
                            val escaped = input[i + 1]
                            if (escaped == '\'') {
                                sb.append('\'')
                            } else {
                                sb.append('\\').append(escaped)
                            }
                            i += 2
                        }
                        inner == '"' -> {
                            sb.append("\\\"")
                            i++
                        }
                        else -> {
                            sb.append(inner)
                            i++
                        }
                    }
                }
                if (i < input.length && input[i] == '\'') i++
                sb.append('"')
            } else {
                sb.append(ch)
                i++
            }
        }
        return sb.toString()
    }

    private fun balanceMinorUnclosedDelimiters(input: String): String {
        val stack = ArrayDeque<Char>()
        var inString = false
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            if (inString) {
                if (ch == '\\' && i + 1 < input.length) {
                    i += 2
                    continue
                }
                if (ch == '"') inString = false
            } else {
                when (ch) {
                    '"' -> inString = true
                    '{' -> stack.addLast('}')
                    '[' -> stack.addLast(']')
                    '}', ']' -> if (stack.lastOrNull() == ch) stack.removeLast()
                }
            }
            i++
        }
        if (stack.isEmpty() || stack.size > 3 || inString) return input
        val sb = StringBuilder(input.trimEnd().trimEnd(','))
        while (stack.isNotEmpty()) sb.append(stack.removeLast())
        return sb.toString()
    }

    private fun stripOptionalCodeFences(raw: String): String {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("```")) return trimmed
        val firstNewline = trimmed.indexOf('\n')
        if (firstNewline < 0) return trimmed
        var inner = trimmed.substring(firstNewline + 1)
        if (inner.trimEnd().endsWith("```")) {
            inner = inner.trimEnd().removeSuffix("```")
        }
        return inner.trim()
    }

    private fun parseUiBlock(
        blockId: String,
        attrTitle: String?,
        payloadRaw: String
    ): SparkContentSegment {
        var html = stripOptionalCodeFences(payloadRaw)
        var title = attrTitle ?: "Interactive UI"
        var id = blockId
        var version = 1
        var note = "Concept UI · Illustrative data"

        if (html.startsWith("{")) {
            val obj = parseTolerantJsonObject(html)
            if (obj != null) {
                val extractedHtml = obj.optString("html", "").trim()
                if (extractedHtml.isNotBlank()) {
                    html = extractedHtml
                    title = obj.optString("title", title).ifBlank { title }
                    id = obj.optString("id", id).ifBlank { id }
                    version = obj.optInt("version", 1).coerceAtLeast(1)
                    note = obj.optString("note", note).ifBlank { note }
                }
            }
        } else if (attrTitle.isNullOrBlank()) {
            val htmlTitle = Regex("<title[^>]*>([^<]{1,64})</title>", RegexOption.IGNORE_CASE)
                .find(html)?.groupValues?.getOrNull(1)?.trim()
            if (!htmlTitle.isNullOrBlank()) {
                title = htmlTitle
            }
        }

        if (!html.contains("<") || !html.contains(">")) {
            return SparkContentSegment.MalformedBlock(
                rawType = "ui",
                rawPayload = payloadRaw,
                reason = "UI block does not contain valid HTML markup",
                resolvedType = SparkBlockType.UI
            )
        }

        if (html.toByteArray(Charsets.UTF_8).size > MAX_UI_HTML_BYTES) {
            return SparkContentSegment.MalformedBlock(
                rawType = "ui",
                rawPayload = payloadRaw.take(1200) + "\n… [truncated over 60 KB limit]",
                reason = "UI mockup exceeds 60 KB safety limit",
                resolvedType = SparkBlockType.UI
            )
        }

        return SparkContentSegment.RenderedBlock(
            blockId = id,
            payload = SparkUiPreviewPayload(
                id = id,
                title = title,
                html = html,
                version = version,
                note = note
            )
        )
    }

    private fun parseAsk(blockId: String, attrTitle: String?, obj: JSONObject): SparkAskPayload? {
        val groupsArr = obj.optJSONArray("groups") ?: obj.optJSONArray("questions") ?: return null
        val groups = mutableListOf<AskQuestionGroup>()
        for (i in 0 until groupsArr.length().coerceAtMost(6)) {
            val g = groupsArr.optJSONObject(i) ?: continue
            val label = g.optString("label", g.optString("question", "")).trim()
            if (label.isBlank()) continue
            val key = g.optString("id", g.optString("key", "q${i + 1}")).trim().ifBlank { "q${i + 1}" }
            val rawType = g.optString("type", "single").trim().lowercase()

            val optionsArr = g.optJSONArray("options")
            val optionLabels = mutableListOf<String>()
            val optionHints = linkedMapOf<String, String>()
            val optionIds = linkedMapOf<String, String>()
            var recommendedFromOption: String? = null

            if (optionsArr != null) {
                for (j in 0 until optionsArr.length().coerceAtMost(8)) {
                    val optObj = optionsArr.optJSONObject(j)
                    if (optObj != null) {
                        val optLabel = optObj.optString("label", optObj.optString("title", "")).trim()
                        if (optLabel.isBlank()) continue
                        optionLabels.add(optLabel)
                        val optId = optObj.optString("id", optObj.optString("value", "")).trim()
                        if (optId.isNotBlank()) optionIds[optLabel] = optId
                        val hint = optObj.optString("hint", "").trim()
                        if (hint.isNotBlank()) optionHints[optLabel] = hint
                        if (optObj.optBoolean("recommended", false) && recommendedFromOption == null) {
                            recommendedFromOption = optLabel
                        }
                    } else {
                        val str = optionsArr.optString(j, "").trim()
                        if (str.isNotBlank()) optionLabels.add(str)
                    }
                }
            }

            if (rawType != "text" && rawType != "input" && rawType != "free_text" && optionLabels.isEmpty()) continue
            val type = when (rawType) {
                "text", "input", "free_text" -> AskGroupType.TEXT
                "multi", "checkbox", "checkboxes" -> AskGroupType.MULTI
                "pills", "chips" -> AskGroupType.PILLS
                else -> if (optionLabels.size <= 3 && optionHints.isEmpty() && optionLabels.all { it.length <= 18 }) {
                    AskGroupType.PILLS
                } else {
                    AskGroupType.SINGLE
                }
            }
            val recommended = g.optString("recommended", "").trim().takeIf { it.isNotBlank() }
                ?: recommendedFromOption
            val allowOther = when {
                g.has("allow_other") -> g.optBoolean("allow_other", true)
                g.has("allowOther") -> g.optBoolean("allowOther", true)
                else -> type != AskGroupType.TEXT
            }
            groups.add(
                AskQuestionGroup(
                    key = key,
                    label = label,
                    type = type,
                    required = g.optBoolean("required", true),
                    recommended = recommended,
                    allowOther = allowOther,
                    multiline = g.optBoolean("multiline", false),
                    placeholder = g.optString("placeholder", "").trim().takeIf { it.isNotBlank() },
                    options = optionLabels,
                    optionHints = optionHints,
                    optionIds = optionIds
                )
            )
        }
        if (groups.isEmpty()) return null
        return SparkAskPayload(
            id = obj.optString("id", blockId).ifBlank { blockId },
            title = obj.optString("title", attrTitle ?: "Quick Preferences").ifBlank { "Quick Preferences" },
            subtitle = obj.optString("subtitle", "").trim().takeIf { it.isNotBlank() },
            groups = groups,
            submitLabel = obj.optString("submit_label", obj.optString("submitLabel", "Continue")).trim().ifBlank { "Continue" },
            skipLabel = obj.optString("skip_label", obj.optString("skipLabel", "Skip — Spark decide kare")).trim().ifBlank { "Skip — Spark decide kare" }
        )
    }

    private fun parseFork(blockId: String, attrTitle: String?, obj: JSONObject): SparkForkPayload? {
        val optsArr = obj.optJSONArray("options") ?: obj.optJSONArray("paths") ?: return null
        val options = mutableListOf<ForkOption>()
        for (i in 0 until optsArr.length().coerceAtMost(4)) {
            val o = optsArr.optJSONObject(i) ?: continue
            val title = o.optString("title", "").trim()
            if (title.isBlank()) continue
            val id = o.optString("id", "opt_${i + 1}").trim().ifBlank { "opt_${i + 1}" }
            val summary = o.optString("summary", o.optString("meaning", "")).trim()
            val previewRaw = o.opt("preview")
            val preview = when (previewRaw) {
                is String -> previewRaw.trim().takeIf { it.isNotBlank() }
                is JSONObject -> {
                    val pType = previewRaw.optString("type", "").trim()
                    val pData = previewRaw.opt("data")
                    val pTitle = (pData as? JSONObject)?.optString("title", "")?.trim()
                    when {
                        !pTitle.isNullOrBlank() -> "$pTitle (${pType.ifBlank { "preview" }})"
                        pType.isNotBlank() -> "Includes $pType preview"
                        else -> previewRaw.toString().take(180)
                    }
                }
                else -> {
                    val lines = o.optJSONArray("preview_lines").toStringList()
                    if (lines.isNotEmpty()) lines.joinToString("\n• ", prefix = "• ") else null
                }
            }
            val why = o.optString("why", "").trim().takeIf { it.isNotBlank() }
            val badge = o.optString("badge", "").trim().takeIf { it.isNotBlank() }
            options.add(
                ForkOption(
                    id = id,
                    title = title,
                    summary = summary,
                    preview = preview,
                    why = why,
                    badge = badge
                )
            )
        }
        if (options.size < 2) return null
        val forkTitle = obj.optString("question", obj.optString("title", attrTitle ?: "Choose a direction"))
            .trim().ifBlank { "Choose a direction" }
        return SparkForkPayload(
            id = obj.optString("id", blockId).ifBlank { blockId },
            title = forkTitle,
            options = options,
            allowBoth = obj.optBoolean("allow_both", obj.optBoolean("allowBoth", true)),
            allowOther = obj.optBoolean("allow_other", obj.optBoolean("allowOther", true))
        )
    }

    private fun parseImages(attrTitle: String?, attrQuery: String?, obj: JSONObject): SparkImagesPayload? {
        val layoutStr = obj.optString("layout", "mosaic").trim().lowercase()
        val layout = when (layoutStr) {
            "hero" -> ImageBlockLayout.HERO
            "pair" -> ImageBlockLayout.PAIR
            "thumbs", "list" -> ImageBlockLayout.THUMBS
            "carousel" -> ImageBlockLayout.CAROUSEL
            else -> ImageBlockLayout.MOSAIC
        }
        val rootQuery = obj.optString("query", attrQuery.orEmpty()).trim()
        val rootIntent = obj.optString("intent", "general").trim().ifBlank { "general" }
        val itemsArr = obj.optJSONArray("items") ?: obj.optJSONArray("images")
        val items = mutableListOf<ImageQueryItem>()
        if (itemsArr != null) {
            for (i in 0 until itemsArr.length().coerceAtMost(10)) {
                val itemObj = itemsArr.optJSONObject(i)
                if (itemObj != null) {
                    val q = itemObj.optString("query", itemObj.optString("q", rootQuery)).trim()
                    val intent = itemObj.optString("intent", rootIntent).trim().ifBlank { rootIntent }
                    val direct = itemObj.optString("url", "").trim().takeIf {
                        it.startsWith("https://", ignoreCase = true)
                    }
                    if (q.isNotBlank() || direct != null) {
                        items.add(
                            ImageQueryItem(
                                query = q.ifBlank { rootQuery },
                                title = itemObj.optString("title", "").trim().takeIf { it.isNotBlank() },
                                caption = itemObj.optString("caption", "").trim().takeIf { it.isNotBlank() },
                                intent = intent,
                                directUrl = direct
                            )
                        )
                    }
                } else {
                    val str = itemsArr.optString(i, "").trim()
                    if (str.isNotBlank()) items.add(ImageQueryItem(query = str, intent = rootIntent))
                }
            }
        }
        if (rootQuery.isBlank() && items.isEmpty()) return null
        return SparkImagesPayload(
            title = obj.optString("title", attrTitle ?: rootQuery).ifBlank { "Visual References" },
            layout = layout,
            query = rootQuery.ifBlank { items.firstOrNull()?.query.orEmpty() },
            items = items,
            maxCount = obj.optInt("count", 6).coerceIn(1, 10)
        )
    }

    private fun parseChart(
        blockId: String,
        attrTitle: String?,
        obj: JSONObject,
        aliasVariant: SparkChartType?
    ): SparkChartPayload? {
        val xObj = obj.optJSONObject("x")
        val yObj = obj.optJSONObject("y")
        val rootLabels = (obj.optJSONArray("labels") ?: obj.optJSONArray("x") ?: obj.optJSONArray("categories"))
            .toStringList().toMutableList()
        val inferredLabels = mutableListOf<String>()

        val seriesArr = obj.optJSONArray("series") ?: obj.optJSONArray("datasets")
        val seriesList = mutableListOf<SparkChartSeries>()

        if (seriesArr != null) {
            for (i in 0 until seriesArr.length().coerceAtMost(6)) {
                val s = seriesArr.optJSONObject(i) ?: continue
                val name = s.optString("name", s.optString("label", "Series ${i + 1}")).trim().ifBlank { "Series ${i + 1}" }
                val values = mutableListOf<Double>()
                val xValues = mutableListOf<Double>()
                val bubbleSizes = mutableListOf<Double>()
                val secondaryValues = mutableListOf<Double>()

                val pointsArr = s.optJSONArray("points") ?: s.optJSONArray("data")
                if (pointsArr != null && pointsArr.length() > 0 && (pointsArr.optJSONArray(0) != null || pointsArr.optJSONObject(0) != null)) {
                    for (j in 0 until pointsArr.length()) {
                        val pair = pointsArr.optJSONArray(j)
                        if (pair != null && pair.length() >= 2) {
                            val rawX = pair.opt(0)
                            val xNum = coerceDouble(rawX)
                            val xLabelVal = pair.optString(0, "").trim()
                            val yNum = coerceDouble(pair.opt(1))
                            val rNum = if (pair.length() >= 3) coerceDouble(pair.opt(2)) else null
                            if (yNum != null) {
                                values.add(yNum)
                                if (xNum != null) xValues.add(xNum)
                                if (rNum != null) bubbleSizes.add(rNum)
                                if (i == 0 && rootLabels.isEmpty()) {
                                    inferredLabels.add(xLabelVal.ifBlank { "${j + 1}" })
                                }
                            }
                        } else {
                            val ptObj = pointsArr.optJSONObject(j) ?: continue
                            val xNum = coerceDouble(ptObj.opt("x"))
                            val xLabelVal = ptObj.optString("x", ptObj.optString("label", "")).trim()
                            val yNum = coerceDouble(ptObj.opt("y") ?: ptObj.opt("value"))
                            val rNum = coerceDouble(ptObj.opt("r") ?: ptObj.opt("size") ?: ptObj.opt("z"))
                            if (yNum != null) {
                                values.add(yNum)
                                if (xNum != null) xValues.add(xNum)
                                if (rNum != null) bubbleSizes.add(rNum)
                                if (i == 0 && rootLabels.isEmpty()) {
                                    inferredLabels.add(xLabelVal.ifBlank { "${j + 1}" })
                                }
                            }
                        }
                    }
                } else {
                    val valsArr = s.optJSONArray("values") ?: s.optJSONArray("data") ?: continue
                    for (j in 0 until valsArr.length()) {
                        val num = coerceDouble(valsArr.opt(j))
                        if (num != null) values.add(num)
                    }
                }
                s.optJSONArray("secondary")?.let { secArr ->
                    for (j in 0 until secArr.length()) {
                        coerceDouble(secArr.opt(j))?.let { secondaryValues.add(it) }
                    }
                }
                if (values.isEmpty()) continue
                val proj = if (s.has("projectedFrom") && !s.isNull("projectedFrom")) {
                    s.optInt("projectedFrom", -1).takeIf { it in 0 until values.size }
                } else {
                    null
                }
                val colorHex = s.optString("color", "").trim().takeIf { it.startsWith("#") }
                seriesList.add(
                    SparkChartSeries(
                        name = name,
                        values = values,
                        projectedFromIndex = proj,
                        colorHex = colorHex,
                        secondaryValues = secondaryValues,
                        bubbleSizes = bubbleSizes,
                        xValues = xValues
                    )
                )
            }
        } else {
            val flatPoints = obj.optJSONArray("points") ?: obj.optJSONArray("data")
            if (flatPoints != null && flatPoints.length() > 0) {
                val values = mutableListOf<Double>()
                val xValues = mutableListOf<Double>()
                val bubbleSizes = mutableListOf<Double>()
                for (j in 0 until flatPoints.length()) {
                    val pair = flatPoints.optJSONArray(j)
                    val ptObj = flatPoints.optJSONObject(j)
                    when {
                        pair != null && pair.length() >= 2 -> {
                            val yNum = coerceDouble(pair.opt(1)) ?: continue
                            values.add(yNum)
                            coerceDouble(pair.opt(0))?.let { xValues.add(it) }
                            if (pair.length() >= 3) coerceDouble(pair.opt(2))?.let { bubbleSizes.add(it) }
                            if (rootLabels.isEmpty()) inferredLabels.add(pair.optString(0, "${j + 1}").trim())
                        }
                        ptObj != null -> {
                            val yNum = coerceDouble(ptObj.opt("y") ?: ptObj.opt("value")) ?: continue
                            values.add(yNum)
                            coerceDouble(ptObj.opt("x"))?.let { xValues.add(it) }
                            coerceDouble(ptObj.opt("r") ?: ptObj.opt("size"))?.let { bubbleSizes.add(it) }
                            if (rootLabels.isEmpty()) {
                                inferredLabels.add(ptObj.optString("x", ptObj.optString("label", "${j + 1}")).trim())
                            }
                        }
                        else -> {
                            val yNum = coerceDouble(flatPoints.opt(j)) ?: continue
                            values.add(yNum)
                        }
                    }
                }
                if (values.isNotEmpty()) {
                    seriesList.add(
                        SparkChartSeries(
                            name = obj.optString("seriesName", "Value"),
                            values = values,
                            bubbleSizes = bubbleSizes,
                            xValues = xValues
                        )
                    )
                }
            }
        }

        // Parse specialized chart datasets: OHLC / Candlestick, Box Plot, Heatmap, Treemap, Gauge, Annotations
        val ohlcBars = mutableListOf<SparkOhlcBar>()
        obj.optJSONArray("ohlc")?.let { arr ->
            for (i in 0 until arr.length()) {
                val barObj = arr.optJSONObject(i)
                val barArr = arr.optJSONArray(i)
                if (barObj != null) {
                    val o = coerceDouble(barObj.opt("open") ?: barObj.opt("o")) ?: continue
                    val h = coerceDouble(barObj.opt("high") ?: barObj.opt("h")) ?: continue
                    val l = coerceDouble(barObj.opt("low") ?: barObj.opt("l")) ?: continue
                    val c = coerceDouble(barObj.opt("close") ?: barObj.opt("c")) ?: continue
                    val lbl = barObj.optString("label", barObj.optString("t", "${i + 1}")).trim()
                    val vol = coerceDouble(barObj.opt("volume") ?: barObj.opt("v"))
                    ohlcBars.add(SparkOhlcBar(lbl.ifBlank { "${i + 1}" }, o, h, l, c, vol))
                } else if (barArr != null && barArr.length() >= 5) {
                    val lbl = barArr.optString(0, "${i + 1}").trim()
                    val o = coerceDouble(barArr.opt(1)) ?: continue
                    val h = coerceDouble(barArr.opt(2)) ?: continue
                    val l = coerceDouble(barArr.opt(3)) ?: continue
                    val c = coerceDouble(barArr.opt(4)) ?: continue
                    val vol = if (barArr.length() >= 6) coerceDouble(barArr.opt(5)) else null
                    ohlcBars.add(SparkOhlcBar(lbl.ifBlank { "${i + 1}" }, o, h, l, c, vol))
                }
            }
        }
        if (seriesList.isEmpty() && ohlcBars.isNotEmpty()) {
            seriesList.add(SparkChartSeries(name = "Close", values = ohlcBars.map { it.close }))
            if (rootLabels.isEmpty()) rootLabels.addAll(ohlcBars.map { it.label })
        }

        val boxStats = mutableListOf<SparkBoxStat>()
        obj.optJSONArray("box_stats")?.let { arr ->
            for (i in 0 until arr.length()) {
                val b = arr.optJSONObject(i) ?: continue
                val minV = coerceDouble(b.opt("min")) ?: continue
                val q1 = coerceDouble(b.opt("q1")) ?: continue
                val med = coerceDouble(b.opt("median") ?: b.opt("q2")) ?: continue
                val q3 = coerceDouble(b.opt("q3")) ?: continue
                val maxV = coerceDouble(b.opt("max")) ?: continue
                val lbl = b.optString("label", "${i + 1}").trim().ifBlank { "${i + 1}" }
                boxStats.add(SparkBoxStat(lbl, minV, q1, med, q3, maxV))
            }
        }
        if (seriesList.isEmpty() && boxStats.isNotEmpty()) {
            seriesList.add(SparkChartSeries(name = "Median", values = boxStats.map { it.median }))
            if (rootLabels.isEmpty()) rootLabels.addAll(boxStats.map { it.label })
        }

        val heatmapData = obj.optJSONObject("heatmap")?.let { hm ->
            val xL = hm.optJSONArray("xLabels").toStringList()
            val yL = hm.optJSONArray("yLabels").toStringList()
            val matArr = hm.optJSONArray("matrix")
            val matrix = mutableListOf<List<Double>>()
            if (matArr != null) {
                for (r in 0 until matArr.length()) {
                    val rowArr = matArr.optJSONArray(r) ?: continue
                    val row = mutableListOf<Double>()
                    for (c in 0 until rowArr.length()) {
                        coerceDouble(rowArr.opt(c))?.let { row.add(it) }
                    }
                    if (row.isNotEmpty()) matrix.add(row)
                }
            }
            if (matrix.isNotEmpty()) SparkHeatmapData(xL, yL, matrix) else null
        }
        if (seriesList.isEmpty() && heatmapData != null) {
            seriesList.add(SparkChartSeries(name = "Heatmap", values = heatmapData.matrix.flatten()))
            if (rootLabels.isEmpty()) rootLabels.addAll(heatmapData.xLabels)
        }

        val treemapNodes = mutableListOf<SparkTreemapNode>()
        obj.optJSONArray("treemap")?.let { arr ->
            for (i in 0 until arr.length()) {
                val n = arr.optJSONObject(i) ?: continue
                val lbl = n.optString("label", n.optString("name", "")).trim()
                val v = coerceDouble(n.opt("value")) ?: continue
                if (lbl.isNotBlank()) {
                    treemapNodes.add(SparkTreemapNode(lbl, kotlin.math.abs(v), n.optString("color", "").takeIf { it.startsWith("#") }))
                }
            }
        }
        if (seriesList.isEmpty() && treemapNodes.isNotEmpty()) {
            seriesList.add(SparkChartSeries(name = "Share", values = treemapNodes.map { it.value }))
            if (rootLabels.isEmpty()) rootLabels.addAll(treemapNodes.map { it.label })
        }

        val gaugeValue = coerceDouble(obj.opt("value"))
        if (seriesList.isEmpty() && gaugeValue != null) {
            seriesList.add(SparkChartSeries(name = obj.optString("title", "Value"), values = listOf(gaugeValue)))
            if (rootLabels.isEmpty()) rootLabels.add("Current")
        }

        val annotations = mutableListOf<SparkChartAnnotation>()
        obj.optJSONArray("annotations")?.let { arr ->
            for (i in 0 until arr.length()) {
                val a = arr.optJSONObject(i) ?: continue
                val lbl = a.optString("label", "").trim()
                if (lbl.isBlank()) continue
                val idx = if (a.has("index")) a.optInt("index", -1).takeIf { it >= 0 } else null
                val yVal = coerceDouble(a.opt("y") ?: a.opt("value"))
                annotations.add(SparkChartAnnotation(lbl, idx, yVal))
            }
        }

        if (seriesList.isEmpty()) return null
        val labelsSource = if (rootLabels.isNotEmpty()) rootLabels else inferredLabels
        val maxLen = seriesList.maxOf { it.values.size }.coerceAtLeast(1)
        val safeLabels = if (labelsSource.size >= maxLen) {
            labelsSource.take(maxLen)
        } else {
            labelsSource + List(maxLen - labelsSource.size) { idx -> "${labelsSource.size + idx + 1}" }
        }
        val rawChartType = obj.optString("variant", "")
            .ifBlank { obj.optString("type", "") }
            .ifBlank { obj.optString("chart_type", "") }
            .ifBlank { aliasVariant?.wire ?: if (ohlcBars.isNotEmpty()) "candlestick" else if (heatmapData != null) "heatmap" else "line" }
        var resolvedChartType = SparkChartType.fromWire(rawChartType)
        if (resolvedChartType == SparkChartType.LINE && seriesList.size > 1 && ohlcBars.isEmpty()) {
            resolvedChartType = SparkChartType.MULTI_LINE
        }
        val xLabel = xObj?.optString("label", "")?.trim().orEmpty()
            .ifBlank { obj.optString("xLabel", "").trim() }
        val yLabel = yObj?.optString("label", "")?.trim().orEmpty()
            .ifBlank { obj.optString("yLabel", "").trim() }
        val unit = yObj?.optString("unit", "")?.trim().orEmpty()
            .ifBlank { obj.optString("unit", "").trim() }
        val titleStr = obj.optString("title", attrTitle ?: "Chart").ifBlank { "Chart" }
        val hasMixedSign = seriesList.any { s -> s.values.any { it < 0.0 } && s.values.any { it > 0.0 } }
        val pnlCues = titleStr.contains("profit", ignoreCase = true) ||
            titleStr.contains("p&l", ignoreCase = true) ||
            titleStr.contains("pnl", ignoreCase = true) ||
            titleStr.contains("loss", ignoreCase = true)
        val isProfitLoss = obj.optBoolean("profit_loss", obj.optBoolean("isProfitLoss", hasMixedSign || pnlCues))

        return SparkChartPayload(
            id = obj.optString("id", blockId).ifBlank { blockId },
            title = titleStr,
            chartType = resolvedChartType,
            xLabel = xLabel,
            yLabel = yLabel,
            unit = unit,
            isSampleData = obj.optBoolean("sample", false),
            source = obj.optString("source", "").trim().takeIf { it.isNotBlank() },
            stacked = obj.optBoolean("stacked", resolvedChartType == SparkChartType.STACKED_BAR || resolvedChartType == SparkChartType.STACKED_AREA || resolvedChartType == SparkChartType.STACKED_100_BAR),
            labels = safeLabels,
            series = seriesList,
            subtitle = obj.optString("subtitle", "").trim().takeIf { it.isNotBlank() },
            isProfitLoss = isProfitLoss,
            secondaryYLabel = obj.optString("secondaryYLabel", ""),
            secondaryUnit = obj.optString("secondaryUnit", ""),
            ohlcBars = ohlcBars,
            boxStats = boxStats,
            heatmap = heatmapData,
            treemapNodes = treemapNodes,
            annotations = annotations,
            gaugeMin = coerceDouble(obj.opt("min")) ?: 0.0,
            gaugeMax = coerceDouble(obj.opt("max")) ?: 100.0,
            targetValue = coerceDouble(obj.opt("target"))
        )
    }

    private fun parseCompare(attrTitle: String?, obj: JSONObject): SparkComparePayload? {
        val itemsArr = obj.optJSONArray("items") ?: return null
        val items = mutableListOf<CompareItemHeader>()
        for (i in 0 until itemsArr.length().coerceAtMost(4)) {
            val itObj = itemsArr.optJSONObject(i)
            if (itObj != null) {
                val name = itObj.optString("name", "").trim()
                if (name.isBlank()) continue
                val imgQ = itObj.optString("image_query", itObj.optString("imageQuery", ""))
                    .trim().takeIf { it.isNotBlank() }
                items.add(
                    CompareItemHeader(
                        name = name,
                        imageQuery = imgQ,
                        subtitle = itObj.optString("subtitle", "").trim().takeIf { it.isNotBlank() },
                        bestFor = itObj.optString("bestFor", itObj.optString("badge", "")).trim().takeIf { it.isNotBlank() },
                        isWinner = itObj.optBoolean("winner", false)
                    )
                )
            } else {
                val str = itemsArr.optString(i, "").trim()
                if (str.isNotBlank()) items.add(CompareItemHeader(name = str))
            }
        }
        if (items.size < 2) return null

        val rows = mutableListOf<CompareMetricRow>()

        fun appendRowObject(r: JSONObject, defaultCategory: String) {
            val metric = r.optString("metric", r.optString("label", "")).trim()
            if (metric.isBlank()) return
            val values = r.optJSONArray("values").toStringList()
            if (values.isEmpty()) return
            val paddedValues = List(items.size) { idx -> values.getOrElse(idx) { "—" } }
            val scoresArr = r.optJSONArray("scores") ?: r.optJSONArray("numeric")
            val scores = if (scoresArr != null && scoresArr.length() >= items.size) {
                val rawNums = List(items.size) { idx -> coerceDouble(scoresArr.opt(idx)) ?: 0.0 }
                val maxNum = rawNums.maxOrNull()?.takeIf { it > 0.0 } ?: 1.0
                if (maxNum > 100.0) {
                    rawNums.map { ((it / maxNum) * 100.0).toFloat().coerceIn(0f, 100f) }
                } else {
                    rawNums.map { it.toFloat().coerceIn(0f, 100f) }
                }
            } else {
                null
            }
            val winnerKey = when {
                r.has("winner") && !r.isNull("winner") -> "winner"
                r.has("winnerIndex") && !r.isNull("winnerIndex") -> "winnerIndex"
                r.has("winner_index") && !r.isNull("winner_index") -> "winner_index"
                else -> null
            }
            val winnerIdx = winnerKey?.let { k ->
                r.optInt(k, -1).takeIf { it in items.indices }
            }
            val cat = r.optString("category", r.optString("group", defaultCategory))
                .trim().ifBlank { defaultCategory }
            rows.add(
                CompareMetricRow(
                    category = cat,
                    metric = metric,
                    values = paddedValues,
                    scores = scores,
                    winnerIndex = winnerIdx
                )
            )
        }

        val groupsArr = obj.optJSONArray("groups")
        if (groupsArr != null) {
            for (gIdx in 0 until groupsArr.length().coerceAtMost(8)) {
                val gObj = groupsArr.optJSONObject(gIdx) ?: continue
                val gTitle = gObj.optString("title", "Overview").trim().ifBlank { "Overview" }
                val gRows = gObj.optJSONArray("rows") ?: continue
                for (rIdx in 0 until gRows.length()) {
                    if (rows.size >= 12) break
                    val rObj = gRows.optJSONObject(rIdx) ?: continue
                    appendRowObject(rObj, gTitle)
                }
            }
        }

        val flatRowsArr = obj.optJSONArray("rows")
        if (flatRowsArr != null) {
            for (i in 0 until flatRowsArr.length().coerceAtMost(12)) {
                if (rows.size >= 12) break
                val r = flatRowsArr.optJSONObject(i) ?: continue
                appendRowObject(r, "Overview")
            }
        }

        if (rows.isEmpty()) return null
        return SparkComparePayload(
            title = obj.optString("title", attrTitle ?: "Comparison").ifBlank { "Comparison" },
            verdict = obj.optString("verdict", "").trim().takeIf { it.isNotBlank() },
            items = items,
            rows = rows
        )
    }

    private fun parseFileTree(attrTitle: String?, obj: JSONObject): SparkFileTreePayload? {
        val rootName = obj.optString("root", "").trim()
        val phases = mutableListOf<FileRoadmapPhase>()

        val nodesArr = obj.optJSONArray("nodes")
        if (nodesArr != null && nodesArr.length() > 0) {
            val grouped = linkedMapOf<String, MutableList<FileRoadmapEntry>>()
            for (i in 0 until nodesArr.length().coerceAtMost(80)) {
                val item = nodesArr.optJSONObject(i) ?: continue
                val path = item.optString("path", "").trim()
                if (path.isBlank()) continue
                val phaseLabel = item.optString("phase", "").trim()
                    .ifBlank { rootName.ifBlank { "Project Structure" } }
                val actionRaw = item.optString("kind", item.optString("action", item.optString("badge", "NEW")))
                val entry = FileRoadmapEntry(
                    path = path,
                    action = FileChangeAction.fromWire(actionRaw),
                    note = item.optString("note", "").trim(),
                    starterCode = item.optString("code", "").trim().takeIf { it.isNotBlank() }
                )
                grouped.getOrPut(phaseLabel) { mutableListOf() }.add(entry)
            }
            grouped.forEach { (phaseName, entries) ->
                if (entries.isNotEmpty()) {
                    phases.add(FileRoadmapPhase(name = phaseName, items = entries))
                }
            }
        }

        val phasesArr = obj.optJSONArray("phases")
        if (phases.isEmpty() && phasesArr != null) {
            for (i in 0 until phasesArr.length()) {
                val p = phasesArr.optJSONObject(i) ?: continue
                val phaseName = p.optString("name", "Phase ${i + 1}").trim().ifBlank { "Phase ${i + 1}" }
                val items = parseFileItems(p.optJSONArray("items") ?: p.optJSONArray("files"))
                if (items.isNotEmpty()) {
                    phases.add(FileRoadmapPhase(name = phaseName, items = items))
                }
            }
        }
        if (phases.isEmpty()) {
            val flatItems = parseFileItems(obj.optJSONArray("files") ?: obj.optJSONArray("items"))
            if (flatItems.isNotEmpty()) {
                phases.add(FileRoadmapPhase(name = rootName.ifBlank { "Project Structure" }, items = flatItems))
            }
        }
        if (phases.isEmpty()) return null
        val resolvedTitle = obj.optString("title", attrTitle ?: rootName.ifBlank { "Project File Roadmap" })
            .trim().ifBlank { "Project File Roadmap" }
        return SparkFileTreePayload(
            title = resolvedTitle,
            phases = phases
        )
    }

    private fun parseLinks(attrTitle: String?, obj: JSONObject): SparkLinksPayload? {
        val itemsArr = obj.optJSONArray("items") ?: obj.optJSONArray("links") ?: return null
        val items = mutableListOf<SparkLinkItem>()
        for (i in 0 until itemsArr.length().coerceAtMost(8)) {
            val o = itemsArr.optJSONObject(i)
            if (o != null) {
                val url = o.optString("url", o.optString("uri", "")).trim()
                if (url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)) {
                    items.add(
                        SparkLinkItem(
                            url = url,
                            title = o.optString("title", "").trim().takeIf { it.isNotBlank() },
                            why = o.optString("why", o.optString("description", "")).trim().takeIf { it.isNotBlank() }
                        )
                    )
                }
            } else {
                val url = itemsArr.optString(i, "").trim()
                if (url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)) {
                    items.add(SparkLinkItem(url = url))
                }
            }
        }
        if (items.isEmpty()) return null
        return SparkLinksPayload(
            title = obj.optString("title", attrTitle ?: "Recommended Links").trim().ifBlank { "Recommended Links" },
            items = items
        )
    }

    private fun parseSuggest(attrTitle: String?, obj: JSONObject): SparkSuggestPayload? {
        val arr = obj.optJSONArray("items") ?: obj.optJSONArray("suggestions") ?: return null
        val items = mutableListOf<String>()
        for (i in 0 until arr.length().coerceAtMost(4)) {
            val s = arr.optString(i, "").trim()
            if (s.isNotBlank() && s.length <= 90) items.add(s)
        }
        if (items.isEmpty()) return null
        return SparkSuggestPayload(
            title = obj.optString("title", attrTitle ?: "Suggested follow-ups").trim().ifBlank { "Suggested follow-ups" },
            items = items.distinct()
        )
    }

    private fun parseFileItems(arr: JSONArray?): List<FileRoadmapEntry> {
        if (arr == null) return emptyList()
        val out = mutableListOf<FileRoadmapEntry>()
        for (i in 0 until arr.length().coerceAtMost(80)) {
            val item = arr.optJSONObject(i)
            if (item != null) {
                val path = item.optString("path", "").trim()
                if (path.isBlank()) continue
                val actionRaw = item.optString("kind", item.optString("action", item.optString("badge", "NEW")))
                out.add(
                    FileRoadmapEntry(
                        path = path,
                        action = FileChangeAction.fromWire(actionRaw),
                        note = item.optString("note", "").trim(),
                        starterCode = item.optString("code", "").trim().takeIf { it.isNotBlank() }
                    )
                )
            } else {
                val str = arr.optString(i, "").trim()
                if (str.isNotBlank()) out.add(FileRoadmapEntry(path = str))
            }
        }
        return out
    }

    private fun coerceDouble(value: Any?): Double? {
        return when (value) {
            null, JSONObject.NULL -> null
            is Number -> value.toDouble().takeIf { !it.isNaN() && !it.isInfinite() }
            is String -> SparkChartFromTableUtil.parseNumericCell(value)
            else -> null
        }
    }

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        val list = mutableListOf<String>()
        for (i in 0 until length()) {
            val v = optString(i, "").trim()
            if (v.isNotEmpty()) list.add(v)
        }
        return list
    }

    private fun logDebugParseFailure(rawType: String, reason: String, rawText: String) {
        if (!BuildConfig.DEBUG) return
        try {
            Log.w(TAG, "Block parse failed: type='$rawType' reason='$reason' sample='${rawText.take(360)}'")
        } catch (_: Throwable) {
            // Safe under JVM unit tests
        }
    }
}

/**
 * §3 SH4 Deterministic Recovery Ladder.
 * Converts any remaining [SparkContentSegment.MalformedBlock] into a clean, working block or
 * readable Markdown fallback so production users NEVER see a red error card.
 */
object SparkBlockRecovery {

    fun recoverSegments(
        rawMessageText: String,
        segments: List<SparkContentSegment>,
        lastUserPrompt: String = "",
        isStreaming: Boolean = false,
        allowCodeFallback: Boolean = true
    ): List<SparkContentSegment> {
        if (isStreaming || segments.none { it is SparkContentSegment.MalformedBlock }) {
            return segments
        }

        val recovered = mutableListOf<SparkContentSegment>()
        for (seg in segments) {
            if (seg !is SparkContentSegment.MalformedBlock) {
                recovered.add(seg)
                continue
            }
            val (resolvedType, aliasVariant) = SparkBlockType.fromWireWithVariant(seg.rawType)
            when (resolvedType) {
                SparkBlockType.CHART -> {
                    // 1. Try building chart directly from surrounding Markdown table or labeled numbers
                    val chartFromText = SparkChartFromTableUtil.extractChartFromMarkdown(
                        markdown = rawMessageText,
                        preferredType = aliasVariant,
                        minRows = 2
                    )
                    if (chartFromText != null) {
                        SparkOutputAnalytics.logBlockFallbackUsed("chart", "table_or_numbers")
                        recovered.add(
                            SparkContentSegment.RenderedBlock(
                                blockId = chartFromText.id,
                                payload = chartFromText,
                                wasRecovered = true
                            )
                        )
                    } else {
                        // 2. Emit clean app-rendered Ask card instead of an error card
                        SparkOutputAnalytics.logBlockFallbackUsed("chart", "ask_data_template")
                        val askFallback = SparkAskPayload(
                            id = "chart_recover_${rawMessageText.hashCode().toString(16)}",
                            title = "Kis data ka graph banayein?",
                            subtitle = "Apna data dein ya sample data se turant chart dekhein",
                            groups = listOf(
                                AskQuestionGroup(
                                    key = "data_source",
                                    label = "Data source",
                                    type = AskGroupType.SINGLE,
                                    recommended = "Sample data se banao",
                                    options = listOf(
                                        "Sample data se banao",
                                        "Main numbers paste karunga",
                                        "Monthly growth trend dikhao"
                                    )
                                ),
                                AskQuestionGroup(
                                    key = "chart_type",
                                    label = "Graph style",
                                    type = AskGroupType.PILLS,
                                    recommended = (aliasVariant ?: SparkChartType.LINE).label,
                                    allowOther = false,
                                    options = listOf("Line", "Bar", "Area", "Donut")
                                )
                            ),
                            submitLabel = "Graph banao",
                            skipLabel = "Sample chart dikhao"
                        )
                        recovered.add(
                            SparkContentSegment.RenderedBlock(
                                blockId = askFallback.id,
                                payload = askFallback,
                                wasRecovered = true
                            )
                        )
                    }
                }

                SparkBlockType.IMAGES -> {
                    val subject = extractVisualSubject(lastUserPrompt, rawMessageText)
                    if (subject.isNotBlank()) {
                        SparkOutputAnalytics.logBlockFallbackUsed("images", "subject_pipeline")
                        recovered.add(
                            SparkContentSegment.RenderedBlock(
                                blockId = "img_recover_${subject.hashCode().toString(16)}",
                                payload = SparkImagesPayload(
                                    title = subject,
                                    layout = ImageBlockLayout.MOSAIC,
                                    query = subject,
                                    items = listOf(ImageQueryItem(query = subject, intent = "general")),
                                    maxCount = 6
                                ),
                                wasRecovered = true
                            )
                        )
                    } else {
                        // Hide silently if no subject can be inferred
                        SparkOutputAnalytics.logBlockFallbackUsed("images", "silent_hide")
                    }
                }

                SparkBlockType.UI -> {
                    val trimmed = seg.rawPayload.trim()
                    if (allowCodeFallback && trimmed.contains("<") && trimmed.contains(">")) {
                        SparkOutputAnalytics.logBlockFallbackUsed("ui", "code_block")
                        recovered.add(SparkContentSegment.Markdown("```html\n$trimmed\n```"))
                    } else {
                        SparkOutputAnalytics.logBlockFallbackUsed("ui", "silent_hide")
                    }
                }

                SparkBlockType.COMPARE,
                SparkBlockType.ASK,
                SparkBlockType.FORK,
                SparkBlockType.FILETREE,
                SparkBlockType.LINKS,
                SparkBlockType.SUGGEST,
                SparkBlockType.UNKNOWN -> {
                    // Keep MalformedBlock only in debug so Playground/Debug UI can inspect it;
                    // release UI hides it cleanly (SH5).
                    SparkOutputAnalytics.logBlockFallbackUsed(resolvedType.wireName, "release_hide")
                    recovered.add(seg)
                }
            }
        }
        return recovered
    }

    private fun extractVisualSubject(lastUserPrompt: String, assistantText: String): String {
        val cleanedPrompt = lastUserPrompt
            .replace(Regex("""(?i)\b(aur|more|some|show|dikhao|dikha|images?|photos?|pictures?|pics?|please|plz|mujhe|bhi|do|de)\b"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (cleanedPrompt.length >= 3) return cleanedPrompt.take(64)
        // Fall back to first heading or bold phrase in assistantText
        val boldMatch = Regex("""\*\*([^*]{3,50})\*\*""").find(assistantText)?.groupValues?.getOrNull(1)?.trim()
        if (!boldMatch.isNullOrBlank()) return boldMatch
        return ""
    }
}

// ---------- App-Computed Chart Math, 1-2-5 Nice Ticks & Formatting (Never Trust Model Math) ----------
data class ComputedChartDelta(
    val deltaAbsolute: Double,
    val deltaPercent: Double?,
    val isPositive: Boolean,
    val formattedBadge: String
)

data class NiceAxisSpec(
    val min: Double,
    val max: Double,
    val step: Double,
    val ticks: List<Double>
) {
    val range: Double get() = (max - min).coerceAtLeast(1e-9)
}

data class ComputedChartInsights(
    val total: Double,
    val average: Double,
    val min: Double,
    val max: Double,
    val bestLabel: String,
    val worstLabel: String,
    val positiveCount: Int,
    val negativeCount: Int,
    val winRatePercent: Double?,
    val maxDrawdown: Double
)

object SparkChartMath {
    /**
     * Heckbert / Wilkinson 1-2-5 Nice Ticks Algorithm.
     * Guarantees equal intervals, human-round steps (1, 2, or 5 * 10^k),
     * and an exact 0 tick whenever the range crosses zero or `forceIncludeZero` is enabled.
     */
    fun computeNiceAxis(
        minVal: Double,
        maxVal: Double,
        desiredTickCount: Int = 5,
        forceIncludeZero: Boolean = true
    ): NiceAxisSpec {
        val effMin0 = if (forceIncludeZero && minVal > 0.0) 0.0 else minVal
        val effMax0 = if (forceIncludeZero && maxVal < 0.0) 0.0 else maxVal

        val lo: Double
        val hi: Double
        if (abs(effMax0 - effMin0) < 1e-12) {
            if (abs(effMin0) < 1e-12) {
                lo = 0.0
                hi = 10.0
            } else {
                val pad = abs(effMin0) * 0.2
                lo = if (effMin0 > 0 && forceIncludeZero) 0.0 else effMin0 - pad
                hi = if (effMax0 < 0 && forceIncludeZero) 0.0 else effMax0 + pad
            }
        } else {
            lo = kotlin.math.min(effMin0, effMax0)
            hi = kotlin.math.max(effMin0, effMax0)
        }

        val targetIntervals = (desiredTickCount.coerceIn(3, 8) - 1).coerceAtLeast(2)
        val rawSpan = (hi - lo).coerceAtLeast(1e-9)
        val rawStep = rawSpan / targetIntervals

        val exp = kotlin.math.floor(kotlin.math.log10(rawStep))
        val pow10 = Math.pow(10.0, exp)
        val frac = rawStep / pow10
        val niceStep = when {
            frac <= 1.0 -> 1.0 * pow10
            frac <= 2.0 -> 2.0 * pow10
            frac <= 5.0 -> 5.0 * pow10
            else -> 10.0 * pow10
        }

        val niceMin = kotlin.math.floor(lo / niceStep + 1e-9) * niceStep
        val niceMax = kotlin.math.ceil(hi / niceStep - 1e-9) * niceStep
        val finalMax = if (niceMax <= niceMin) niceMin + niceStep else niceMax

        val ticks = mutableListOf<Double>()
        var current = niceMin
        var guard = 0
        while (current <= finalMax + niceStep * 0.05 && guard < 16) {
            val cleaned = if (abs(current) < niceStep * 1e-6) 0.0 else current
            ticks.add(cleaned)
            current += niceStep
            guard++
        }
        return NiceAxisSpec(
            min = ticks.firstOrNull() ?: niceMin,
            max = ticks.lastOrNull() ?: finalMax,
            step = niceStep,
            ticks = ticks
        )
    }

    fun computeChartInsights(
        labels: List<String>,
        values: List<Double>
    ): ComputedChartInsights? {
        if (values.isEmpty()) return null
        var total = 0.0
        var minV = Double.POSITIVE_INFINITY
        var maxV = Double.NEGATIVE_INFINITY
        var minIdx = 0
        var maxIdx = 0
        var posCount = 0
        var negCount = 0

        // Max drawdown computed over cumulative curve if values contain negatives (P&L series),
        // or directly over series curve if monotonic values.
        val hasNeg = values.any { it < 0.0 }
        var runningEquity = 0.0
        var peak = if (hasNeg) 0.0 else values.first()
        var maxDd = 0.0

        values.forEachIndexed { idx, v ->
            total += v
            if (v < minV) {
                minV = v
                minIdx = idx
            }
            if (v > maxV) {
                maxV = v
                maxIdx = idx
            }
            if (v > 0.0) posCount++ else if (v < 0.0) negCount++

            if (hasNeg) {
                runningEquity += v
                if (runningEquity > peak) peak = runningEquity
                val dd = peak - runningEquity
                if (dd > maxDd) maxDd = dd
            } else {
                if (v > peak) peak = v
                val dd = peak - v
                if (dd > maxDd) maxDd = dd
            }
        }
        val nonZero = posCount + negCount
        val winRate = if (hasNeg && nonZero > 0) (posCount.toDouble() / nonZero) * 100.0 else null
        return ComputedChartInsights(
            total = total,
            average = total / values.size,
            min = minV,
            max = maxV,
            bestLabel = labels.getOrElse(maxIdx) { "#${maxIdx + 1}" },
            worstLabel = labels.getOrElse(minIdx) { "#${minIdx + 1}" },
            positiveCount = posCount,
            negativeCount = negCount,
            winRatePercent = winRate,
            maxDrawdown = maxDd
        )
    }

    fun computeDelta(values: List<Double>, unit: String = ""): ComputedChartDelta? {
        if (values.size < 2) return null
        val first = values.first()
        val last = values.last()
        val diff = last - first
        val pct = if (abs(first) > 1e-9) (diff / abs(first)) * 100.0 else null
        val sign = if (diff >= 0) "+" else "-"
        val badge = if (pct != null) {
            val pctAbs = abs(pct)
            val pctStr = if (pctAbs >= 100) "${pctAbs.toInt()}%" else String.format("%.1f%%", pctAbs)
            "$sign$pctStr"
        } else {
            "$sign${formatValue(abs(diff), unit)}"
        }
        return ComputedChartDelta(
            deltaAbsolute = diff,
            deltaPercent = pct,
            isPositive = diff >= 0,
            formattedBadge = badge
        )
    }

    fun formatValue(value: Double, unit: String = ""): String {
        val cleanUnit = unit.trim()
        val isInr = cleanUnit.equals("INR", ignoreCase = true) || cleanUnit == "₹"
        val isUsd = cleanUnit.equals("USD", ignoreCase = true) || cleanUnit == "$"
        val isPercent = cleanUnit == "%"
        val absVal = abs(value)
        if (absVal < 1e-12) {
            return when {
                isInr -> "₹0"
                isUsd -> "$0"
                isPercent -> "0%"
                cleanUnit.isNotEmpty() -> "0 $cleanUnit"
                else -> "0"
            }
        }
        val sign = if (value < 0) "-" else ""

        if (isInr) {
            val formatted = when {
                absVal >= 1e12 -> "${trimCompact(absVal / 1e12)}T"
                absVal >= 10_000_000.0 -> "${trimCompact(absVal / 10_000_000.0)}Cr"
                absVal >= 100_000.0 -> "${trimCompact(absVal / 100_000.0)}L"
                absVal >= 1_000.0 -> "${trimCompact(absVal / 1_000.0)}K"
                else -> formatSmallOrPlain(absVal)
            }
            return "${sign}₹$formatted"
        }

        val compact = when {
            absVal >= 1_000_000_000_000.0 -> "${trimCompact(absVal / 1_000_000_000_000.0)}T"
            absVal >= 1_000_000_000.0 -> "${trimCompact(absVal / 1_000_000_000.0)}B"
            absVal >= 1_000_000.0 -> "${trimCompact(absVal / 1_000_000.0)}M"
            absVal >= 1_000.0 -> "${trimCompact(absVal / 1_000.0)}K"
            else -> formatSmallOrPlain(absVal)
        }

        return when {
            isUsd -> "${sign}\$$compact"
            isPercent -> "${sign}$compact%"
            cleanUnit.isNotEmpty() -> "${sign}$compact $cleanUnit"
            else -> "${sign}$compact"
        }
    }

    private fun trimCompact(v: Double): String {
        val rounded = String.format(java.util.Locale.US, "%.1f", v)
        return if (rounded.endsWith(".0")) rounded.dropLast(2) else rounded
    }

    private fun formatSmallOrPlain(absVal: Double): String {
        return when {
            absVal >= 10.0 -> trimCompact(absVal)
            absVal >= 1.0 -> {
                val r = String.format(java.util.Locale.US, "%.2f", absVal)
                r.trimEnd('0').trimEnd('.')
            }
            absVal >= 0.01 -> {
                val r = String.format(java.util.Locale.US, "%.2f", absVal)
                r.trimEnd('0').trimEnd('.')
            }
            else -> {
                val r = String.format(java.util.Locale.US, "%.4f", absVal)
                r.trimEnd('0').trimEnd('.')
            }
        }
    }
}
