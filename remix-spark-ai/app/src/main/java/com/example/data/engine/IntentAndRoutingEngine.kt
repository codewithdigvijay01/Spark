package com.example.data.engine

import com.example.data.gemini.GeminiConstants
import com.example.data.gemini.ResolvedInlineAttachment
import com.example.data.gemini.SparkAiModel
import com.example.data.gemini.WebSourceChip
import com.example.ui.screens.main.SelectedTool
import java.util.concurrent.ConcurrentHashMap

/**
 * 1A. Intent Detection Service
 * Automatically classifies user requests and attachments into the required processing pipeline:
 * - Explain photosynthesis -> NORMAL_CHAT
 * - Latest Android version -> WEB_SEARCH
 * - Best PC under ₹29,000 -> PRODUCT_RESEARCH
 * - Today's technology news -> LIVE_NEWS
 * - Current product price -> ONLINE_PRICE_RESEARCH
 * - Explain uploaded image -> VISION_ANALYSIS
 * - YouTube growth analysis -> DATA_EXTRACTION_DASHBOARD
 */
object IntentDetectionService {

    private val EDUCATIONAL_OR_STATIC_REGEX = Regex(
        "(?i)^\\s*(explain|what\\s+is|how\\s+does|define|write\\s+a\\s+poem|write\\s+a\\s+story|" +
            "solve|calculate|simplify|translate|summarize\\s+this|rewrite|humanize)\\b"
    )

    private val PURE_MATH_REGEX = Regex(
        "^\\s*[0-9+\\-*/^()%.,=\\s]+(\\?|$)"
    )

    private val GREETING_REGEX = Regex(
        "(?i)^\\s*(hi|hello|hey|namaste|good\\s+morning|good\\s+evening|thanks|thank\\s+you|ok|okay)\\s*[!?.]*\\s*$"
    )

    private val YOUTUBE_OR_ANALYTICS_REGEX = Regex(
        "(?i)\\b(youtube\\s+growth|channel\\s+analytics|youtube\\s+analytics|subscribers?|" +
            "watch\\s*time|impressions|ctr|click\\s*through\\s*rate|growth\\s+analysis|" +
            "metrics\\s+extraction|revenue\\s+growth|monthly\\s+views|audience\\s+retention|" +
            "traffic\\s+sources?|visual\\s+dashboard|analytics\\s+screenshot)\\b"
    )

    private val PRODUCT_RESEARCH_REGEX = Regex(
        "(?i)\\b(best\\s+pc|pc\\s+build|pc\\s+component|best\\s+laptop|best\\s+phone|best\\s+smartphone|" +
            "best\\s+monitor|best\\s+gpu|best\\s+processor|under\\s*(₹|rs\\.?|inr|\\$)\\s*[0-9,]+|" +
            "budget\\s+build|buy\\s+guide|product\\s+comparison|compare\\s+specs|vs\\s+|specifications\\s+of)\\b"
    )

    private val PRICE_RESEARCH_REGEX = Regex(
        "(?i)\\b(current\\s+price|product\\s+price|price\\s+of|how\\s+much\\s+does .* cost|" +
            "price\\s+in\\s+india|lowest\\s+price|mrp\\s+of|deal\\s+on|flipkart\\s+price|amazon\\s+price)\\b"
    )

    private val LIVE_NEWS_REGEX = Regex(
        "(?i)\\b(today'?s\\s+.*news|latest\\s+(?:[a-z0-9_-]+\\s+){0,3}news|news\\s+today|" +
            "breaking\\s+news|technology\\s+news|ai\\s+news|tech\\s+news|" +
            "headlines\\s+today|what\\s+happened\\s+today|current\\s+events|live\\s+updates)\\b"
    )

    private val CURRENT_FACT_SEARCH_REGEX = Regex(
        "(?i)\\b(latest\\s+[a-z0-9._-]+|current\\s+[a-z0-9._-]+|android\\s+1[5678]|android\\s+studio|" +
            "latest\\s+features|new\\s+features|release\\s+notes|release\\s+details|release\\s+schedule|what'?s\\s+new\\s+in|" +
            "who\\s+is\\s+the\\s+current|release\\s+date|stock\\s+price|gold\\s+price|pricing|weather\\s+in|" +
            "targetsdk|score\\s+of|2025|2026|right\\s+now|currently|today|fact\\s+check|verify\\s+claim|" +
            "search\\s+the\\s+internet|search\\s+the\\s+web|search\\s+online|open\\s+official|" +
            "official\\s+android\\s+documentation|research\\s+|compare\\s+|benchmark)\\b"
    )

    private val URL_EXTRACTION_REGEX = Regex(
        "(?i)\\bhttps?://[^\\s<>\"'`\\])]+",
        RegexOption.IGNORE_CASE
    )

    // §8 Web Router (E7 fix): chart / graph / UI / mockup creation requests should NOT trigger web pre-search
    private val CHART_OR_UI_CREATION_REGEX = Regex(
        "(?i)\\b(line\\s+chart|bar\\s+chart|pie\\s+chart|donut\\s+chart|area\\s+chart|scatter\\s+plot|" +
            "gradph|graph|chart\\s+banao|graph\\s+banao|line\\s+wlala|line\\s+wala|bar\\s+wala|" +
            "ui\\s+mockup|ui\\s+design|app\\s+ui|sample\\s+ui|landing\\s+page|prototype|wireframe|" +
            "glass\\s+ui|liquid\\s+glass\\s+ui|screen\\s+banao|ui\\s+banao|mockup\\s+banao)\\b"
    )

    private val IMAGE_FOLLOW_UP_REGEX = Regex(
        "(?i)^\\s*(aur\\s+)?(more\\s+)?(images?|photos?|pictures?|pics?|tasveer|photo)\\s*(dikhao|dikha|bhejo|show|do|please|plz)?\\s*[!?.]*$"
    )

    fun isChartOrUiMockupRequest(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return false
        if (extractUrlsFromText(trimmed).isNotEmpty()) return false
        // Allow search if the user explicitly asks for current live prices/news/stats alongside a chart
        val asksLiveFact = LIVE_NEWS_REGEX.containsMatchIn(trimmed) ||
            PRICE_RESEARCH_REGEX.containsMatchIn(trimmed) ||
            Regex("(?i)\\b(2025|2026|today|latest|live|stock\\s+price|gold\\s+price|search\\s+the\\s+web)\\b").containsMatchIn(trimmed)
        if (asksLiveFact) return false
        return CHART_OR_UI_CREATION_REGEX.containsMatchIn(trimmed)
    }

    fun isImageFollowUpRequest(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return false
        return IMAGE_FOLLOW_UP_REGEX.matches(trimmed) ||
            Regex("(?i)\\b(aur\\s+image|more\\s+images?|aur\\s+photo|more\\s+photos?|aur\\s+pic)\\b").containsMatchIn(trimmed)
    }

    fun extractUrlsFromText(text: String): List<String> {
        if (text.isBlank()) return emptyList()
        return URL_EXTRACTION_REGEX.findAll(text)
            .map { match ->
                match.value.trimEnd('.', ',', ';', ':', ')', ']', '!', '?')
            }
            .filter { it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true) }
            .distinct()
            .toList()
    }

    fun hasWebOrUrlSignal(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return false
        if (extractUrlsFromText(trimmed).isNotEmpty()) return true
        if (com.example.device.GeminiDeviceToolBridge.looksLikePhoneControlIntent(trimmed)) return false
        return PRODUCT_RESEARCH_REGEX.containsMatchIn(trimmed) ||
            PRICE_RESEARCH_REGEX.containsMatchIn(trimmed) ||
            LIVE_NEWS_REGEX.containsMatchIn(trimmed) ||
            CURRENT_FACT_SEARCH_REGEX.containsMatchIn(trimmed)
    }

    fun detectIntent(
        userQuery: String,
        attachments: List<ResolvedInlineAttachment> = emptyList(),
        selectedTool: SelectedTool? = null,
        explicitWebSearch: Boolean = false
    ): RequestIntent {
        val trimmed = userQuery.trim()
        val hasImageAttachment = attachments.any { it.mimeType.startsWith("image/") }

        // 1. Check if YouTube / numerical data analysis is requested (with or without screenshot)
        if (YOUTUBE_OR_ANALYTICS_REGEX.containsMatchIn(trimmed)) {
            return RequestIntent.DATA_EXTRACTION_DASHBOARD
        }

        // 2. If user uploaded an image, route to Vision (or Data Extraction if asking for chart/metric numbers)
        if (hasImageAttachment) {
            if (Regex("(?i)\\b(chart|graph|table|metrics|analytics|numbers|growth|percentage|extract\\s+data|dashboard|retention|impressions)\\b")
                    .containsMatchIn(trimmed)
            ) {
                return RequestIntent.DATA_EXTRACTION_DASHBOARD
            }
            return RequestIntent.VISION_ANALYSIS
        }

        // 3. Tool overrides
        if (selectedTool?.id == GeminiConstants.TOOL_ID_TRUTH_CHECK) {
            return RequestIntent.WEB_SEARCH
        }
        if (selectedTool?.id in listOf(
                GeminiConstants.TOOL_ID_LANGUAGE_MORPH,
                GeminiConstants.TOOL_ID_HUMANIZE,
                GeminiConstants.TOOL_ID_SUMMARIZE,
                GeminiConstants.TOOL_ID_PROMPT_WAND,
                GeminiConstants.TOOL_ID_BOOK_STUDIO
            ) && !explicitWebSearch
        ) {
            return RequestIntent.NORMAL_CHAT
        }

        // 4. Greetings, pure arithmetic, phone control, chart/UI creation, and image-only follow-ups skip web search (§8 E7 fix)
        if (isChartOrUiMockupRequest(trimmed) || isImageFollowUpRequest(trimmed)) {
            return RequestIntent.NORMAL_CHAT
        }
        if (WebSearchControlPolicy.isSimpleGreetingOrMath(trimmed) ||
            GREETING_REGEX.matches(trimmed) ||
            PURE_MATH_REGEX.matches(trimmed)
        ) {
            return RequestIntent.NORMAL_CHAT
        }
        if (!explicitWebSearch &&
            com.example.device.GeminiDeviceToolBridge.looksLikePhoneControlIntent(trimmed)
        ) {
            return RequestIntent.NORMAL_CHAT
        }

        // 5. Product research (e.g., "Best PC under ₹29,000", PC components, product comparison)
        if (PRODUCT_RESEARCH_REGEX.containsMatchIn(trimmed)) {
            return RequestIntent.PRODUCT_RESEARCH
        }

        // 6. Live news search (e.g., "Today's technology news")
        if (LIVE_NEWS_REGEX.containsMatchIn(trimmed)) {
            return RequestIntent.LIVE_NEWS
        }

        // 7. Online price research (e.g., "Current product price")
        if (PRICE_RESEARCH_REGEX.containsMatchIn(trimmed)) {
            return RequestIntent.ONLINE_PRICE_RESEARCH
        }

        // 8. Current/changing facts or explicit URLs in prompt (e.g., "Latest Android version", "https://...")
        if (CURRENT_FACT_SEARCH_REGEX.containsMatchIn(trimmed) || extractUrlsFromText(trimmed).isNotEmpty()) {
            return RequestIntent.WEB_SEARCH
        }

        // 9. Static educational explanations ("Explain photosynthesis") without temporal markers
        if (!explicitWebSearch && EDUCATIONAL_OR_STATIC_REGEX.containsMatchIn(trimmed)) {
            return RequestIntent.NORMAL_CHAT
        }

        if (explicitWebSearch) {
            return RequestIntent.WEB_SEARCH
        }

        return RequestIntent.NORMAL_CHAT
    }
}

/**
 * 1A-2. Language & Response Length Controller
 * Deterministically detects user language (English, Hinglish, Hindi) and question complexity
 * so simple questions stay concise (1-3 sentences) and never mix languages randomly.
 */
object LanguageAndLengthController {

    enum class DetectedLanguage {
        ENGLISH,
        HINGLISH,
        HINDI
    }

    enum class ComplexityTier {
        SIMPLE_DIRECT,
        NORMAL_EXPLANATION,
        DETAILED_OR_RESEARCH
    }

    private val HINGLISH_TOKENS = setOf(
        "kya", "hota", "hoti", "hote", "hai", "hain", "samjhao", "batao", "kaise", "kyu", "kyun",
        "mein", "me", "ke", "ka", "ki", "ko", "se", "aur", "ya", "ek", "ye", "yeh", "wo", "woh",
        "acha", "accha", "sahi", "karo", "kare", "karte", "mera", "meri", "tum", "aap", "mujhe",
        "iske", "iska", "iski", "baare", "bare", "kitna", "kitne", "kahan", "kab", "kyunki"
    )

    fun detectUserLanguage(userQuery: String): DetectedLanguage {
        val lower = userQuery.lowercase().trim()
        // Explicit language override in prompt
        if (Regex("\\b(in\\s+english|english\\s+only|reply\\s+in\\s+english)\\b").containsMatchIn(lower)) {
            return DetectedLanguage.ENGLISH
        }
        if (Regex("\\b(hindi\\s+mein|in\\s+hindi|pure\\s+hindi|shuddh\\s+hindi)\\b").containsMatchIn(lower)) {
            return DetectedLanguage.HINDI
        }
        // Check Devanagari script characters
        val hasDevanagari = userQuery.any { it in '\u0900'..'\u097F' }
        if (hasDevanagari) {
            return DetectedLanguage.HINDI
        }
        // Check Roman-script Hinglish words
        val words = lower.split(Regex("[^a-z0-9]+")).filter { it.isNotBlank() }
        val hinglishMatches = words.count { it in HINGLISH_TOKENS }
        if (hinglishMatches >= 1) {
            return DetectedLanguage.HINGLISH
        }
        return DetectedLanguage.ENGLISH
    }

    fun detectComplexityTier(userQuery: String, intent: RequestIntent): ComplexityTier {
        val lower = userQuery.lowercase().trim()
        if (intent in setOf(
                RequestIntent.PRODUCT_RESEARCH,
                RequestIntent.ONLINE_PRICE_RESEARCH,
                RequestIntent.DATA_EXTRACTION_DASHBOARD
            )
        ) {
            return ComplexityTier.DETAILED_OR_RESEARCH
        }
        if (Regex("\\b(in\\s+detail|detailed|step\\s+by\\s+step|comprehensive|complete\\s+guide|vistar\\s+se|pura\\s+samjhao|deep\\s+dive|dashboard|research|compare)\\b")
                .containsMatchIn(lower)
        ) {
            return ComplexityTier.DETAILED_OR_RESEARCH
        }
        val wordCount = lower.split(Regex("\\s+")).filter { it.isNotBlank() }.size
        if (wordCount <= 8 && Regex("^(what\\s+is|who\\s+is|when\\s+did|where\\s+is|capital\\s+of|define)\\b").containsMatchIn(lower)) {
            return ComplexityTier.SIMPLE_DIRECT
        }
        return ComplexityTier.NORMAL_EXPLANATION
    }

    fun buildLanguageAndConcisenessDirective(
        userQuery: String,
        intent: RequestIntent,
        responseLength: com.example.util.ResponseLength = com.example.util.ResponseLength.BALANCED
    ): String {
        val lang = detectUserLanguage(userQuery)
        val tier = detectComplexityTier(userQuery, intent)

        val langRule = when (lang) {
            DetectedLanguage.ENGLISH ->
                "LANGUAGE POLICY: ENGLISH. The user asked in English — respond 100% in clean, natural English. Do NOT mix Hindi or Hinglish words."
            DetectedLanguage.HINGLISH ->
                "LANGUAGE POLICY: ROMAN HINDI / HINGLISH. The user wrote in Roman Hindi / Hinglish — respond in natural, readable Roman Hindi / Hinglish (e.g., 'Photosynthesis ek natural process hai jisme plants...'). Keep technical terms in English where natural, and avoid awkward sentence-by-sentence switching between pure formal Hindi and pure formal English."
            DetectedLanguage.HINDI ->
                "LANGUAGE POLICY: DEVANAGARI HINDI. The user requested or wrote in Devanagari Hindi — respond in clear, natural Devanagari Hindi without mixing random English sentences."
        }

        val lengthRule = when (responseLength) {
            com.example.util.ResponseLength.SHORT ->
                "RESPONSE LENGTH (USER PREFERENCE = SHORT): Keep the answer ultra-concise and direct (1 to 3 sentences for simple questions/meanings, or at most 3 short bullet points for explanations). Avoid filler intros, repetition, or long essays."
            com.example.util.ResponseLength.DETAILED ->
                "RESPONSE LENGTH (USER PREFERENCE = DETAILED): Provide a thorough, well-structured explanation with clear ## Section Headings, 4 to 7 insightful points, practical examples or code/tables where helpful, and verified source citations [1], [2] if researched."
            com.example.util.ResponseLength.BALANCED -> when (tier) {
                ComplexityTier.SIMPLE_DIRECT ->
                    "RESPONSE LENGTH (BALANCED — SIMPLE QUESTION / MEANING): Answer directly in 1 to 3 crisp sentences with direct translation/meaning. Do not add unnecessary headings or long essays."
                ComplexityTier.NORMAL_EXPLANATION ->
                    "RESPONSE LENGTH (BALANCED — NORMAL EXPLANATION): Provide a direct 1-2 sentence answer first, followed by 3 to 6 useful, well-spaced points or necessary technical steps. Avoid filler introductions and repetition."
                ComplexityTier.DETAILED_OR_RESEARCH ->
                    "RESPONSE LENGTH (BALANCED — RESEARCH / ANALYTICS): Summarize key findings clearly with ## Section Headings, concise bullet points, markdown comparison tables (| Metric | Result | Analysis |), and reliable source citations [1], [2]."
            }
        }

        return "$langRule\n$lengthRule"
    }
}

/**
 * 1B. Search Decision Engine
 * Determines whether to execute a real web search, generates targeted multi-queries,
 * and configures cache freshness controls.
 */
object SearchDecisionEngine {

    fun evaluate(
        userQuery: String,
        intent: RequestIntent,
        explicitWebSearch: Boolean = false
    ): SearchDecision {
        val cleanQuery = userQuery.replace(Regex("\\s+"), " ").trim()
        val explicitUrls = IntentDetectionService.extractUrlsFromText(cleanQuery)
        val queryWithoutUrls = cleanQuery.replace(Regex("(?i)https?://[^\\s]+"), "").replace(Regex("\\s+"), " ").trim()

        // §8 Web Router (E7 fix): never pollute chart/UI mockup requests or "aur image dikhao" follow-ups with text web search
        if (explicitUrls.isEmpty() &&
            (IntentDetectionService.isChartOrUiMockupRequest(cleanQuery) ||
                IntentDetectionService.isImageFollowUpRequest(cleanQuery))
        ) {
            return SearchDecision(
                shouldSearch = false,
                intent = RequestIntent.NORMAL_CHAT,
                reason = "Chart/UI creation or image-only follow-up — skipping text web pre-search.",
                generatedQueries = emptyList()
            )
        }

        return when (intent) {
            RequestIntent.PRODUCT_RESEARCH -> {
                val queries = generateProductResearchQueries(queryWithoutUrls.ifBlank { cleanQuery })
                SearchDecision(
                    shouldSearch = true,
                    intent = intent,
                    reason = "Product research requires live specifications, pricing, and multi-source comparison.",
                    generatedQueries = queries,
                    freshnessTtlMs = 30 * 60 * 1000L, // 30 min cache
                    requiresBrowserInspection = true,
                    isProductResearch = true,
                    isNewsSearch = false
                )
            }

            RequestIntent.ONLINE_PRICE_RESEARCH -> {
                val baseQ = queryWithoutUrls.ifBlank { cleanQuery }
                val queries = listOf(
                    "$baseQ current price specifications",
                    "$baseQ price India official specs",
                    "$baseQ retail price comparison"
                ).distinct()
                SearchDecision(
                    shouldSearch = true,
                    intent = intent,
                    reason = "Price research requires live online retail/source pricing.",
                    generatedQueries = queries,
                    freshnessTtlMs = 30 * 60 * 1000L,
                    requiresBrowserInspection = true,
                    isProductResearch = true,
                    isNewsSearch = false
                )
            }

            RequestIntent.LIVE_NEWS -> {
                val baseQ = queryWithoutUrls.ifBlank { cleanQuery }
                val queries = listOf(
                    baseQ,
                    "$baseQ latest headlines updates",
                    "$baseQ official announcement release notes"
                ).distinct()
                SearchDecision(
                    shouldSearch = true,
                    intent = intent,
                    reason = "Live news requires up-to-the-minute web sources.",
                    generatedQueries = queries,
                    freshnessTtlMs = 30 * 60 * 1000L,
                    requiresBrowserInspection = true,
                    isProductResearch = false,
                    isNewsSearch = true
                )
            }

            RequestIntent.WEB_SEARCH -> {
                val queries = buildSearchQueriesForFact(queryWithoutUrls.ifBlank { cleanQuery })
                SearchDecision(
                    shouldSearch = true,
                    intent = intent,
                    reason = "Query requests current, changing, or verifiable external facts.",
                    generatedQueries = queries,
                    freshnessTtlMs = 30 * 60 * 1000L,
                    requiresBrowserInspection = true,
                    isProductResearch = false,
                    isNewsSearch = false
                )
            }

            RequestIntent.VISION_ANALYSIS,
            RequestIntent.DATA_EXTRACTION_DASHBOARD,
            RequestIntent.NORMAL_CHAT -> {
                val hasWebSignal = IntentDetectionService.hasWebOrUrlSignal(cleanQuery)
                if ((explicitWebSearch || hasWebSignal || explicitUrls.isNotEmpty()) && cleanQuery.isNotBlank()) {
                    val baseQ = queryWithoutUrls.ifBlank { cleanQuery }
                    val generated = if (baseQ.isNotBlank()) {
                        buildSearchQueriesForFact(baseQ)
                    } else {
                        explicitUrls
                    }
                    SearchDecision(
                        shouldSearch = true,
                        intent = intent,
                        reason = if (explicitUrls.isNotEmpty()) {
                            "Multimodal/chat request includes explicit website URL(s) and web verification."
                        } else {
                            "Multimodal/chat request includes live web research requirements."
                        },
                        generatedQueries = generated,
                        freshnessTtlMs = 30 * 60 * 1000L,
                        requiresBrowserInspection = true,
                        isProductResearch = cleanQuery.contains("price", ignoreCase = true) || cleanQuery.contains("under", ignoreCase = true)
                    )
                } else {
                    SearchDecision(
                        shouldSearch = false,
                        intent = intent,
                        reason = "Self-contained explanation, vision analysis, or calculation; web search not required.",
                        generatedQueries = emptyList()
                    )
                }
            }
        }
    }

    private fun generateProductResearchQueries(query: String): List<String> {
        val lower = query.lowercase()
        val queries = mutableListOf<String>()
        queries.add(query)

        if (lower.contains("pc") && (lower.contains("29,000") || lower.contains("29000") || lower.contains("30000"))) {
            queries.add("AMD Ryzen 5 5600G APU budget PC build India specs price")
            queries.add("Intel Core i3 12100 B660 H610 16GB RAM 500GB NVMe SSD price India")
            queries.add("best budget desktop PC components under 30000 INR processor motherboard RAM SSD PSU")
        } else if (lower.contains("pc") || lower.contains("build") || lower.contains("component")) {
            queries.add("$query processor motherboard RAM SSD price specifications")
            queries.add("$query benchmark comparison value for money")
        } else {
            queries.add("$query full specifications price comparison")
            queries.add("$query pros cons review")
        }
        return queries.distinct().take(4)
    }

    fun buildSearchQueriesForFact(query: String): List<String> {
        val lower = query.lowercase()
        return when {
            lower.contains("android studio") -> listOf(
                "Android Studio latest version release notes features developer.android.com",
                "Android Studio preview canary features Gemini AI tools",
                "Android Developers Blog Android Studio latest update announcement"
            )
            lower.contains("android 17") -> listOf(
                "Android 17 release status developer preview features official Android",
                "Android version history Android 16 Android 17 official release timeline"
            )
            lower.contains("latest android version") || lower.contains("android version") || lower.contains("android 16") -> listOf(
                "latest Android version official release Android 16 Android 17",
                "Android version history latest stable release"
            )
            else -> listOf(
                query,
                "$query official release notes documentation",
                "$query latest version update features"
            ).distinct()
        }
    }
}

/**
 * 1C. AI Model Router
 * Routes requests to the appropriate Gemini model, automatically upgrading to a
 * vision-capable or flagship reasoning model when required by the task.
 */
object AiModelRouter {

    fun route(
        requestedModel: SparkAiModel,
        intent: RequestIntent,
        attachments: List<ResolvedInlineAttachment>,
        deepThinkActive: Boolean = false
    ): ModelRoute {
        val hasImages = attachments.any { it.mimeType.startsWith("image/") }
        val requiresVision = hasImages || intent == RequestIntent.VISION_ANALYSIS
        val requiresStructured = intent in setOf(
            RequestIntent.PRODUCT_RESEARCH,
            RequestIntent.ONLINE_PRICE_RESEARCH,
            RequestIntent.DATA_EXTRACTION_DASHBOARD
        )

        // Upgrade to flagship Spark Pro when multimodal vision, structured extraction, or Think Harder is active;
        // otherwise honor the user's selected model (including Spark Core fast routing).
        val effectiveModel = if (requiresVision || requiresStructured || deepThinkActive) {
            SparkAiModel.SPARK_PRO
        } else {
            requestedModel
        }

        val reason = when {
            requiresVision -> "Routed to vision-capable multimodal model (${effectiveModel.displayName}) for actual image byte analysis."
            deepThinkActive && requestedModel != effectiveModel ->
                "Upgraded from ${requestedModel.displayName} to ${effectiveModel.displayName} for Think Harder deep reasoning."
            deepThinkActive -> "Using ${effectiveModel.displayName} with Think Harder deep reasoning budget."
            requiresStructured -> "Routed to flagship reasoning model (${effectiveModel.displayName}) for multi-source extraction & structured synthesis."
            else -> "Using selected model (${effectiveModel.displayName})."
        }

        return ModelRoute(
            selectedModel = effectiveModel,
            restPrimaryModel = effectiveModel.restPrimaryModel,
            restFallbackModel = effectiveModel.restFallbackModel,
            firebasePrimaryModel = effectiveModel.firebasePrimaryModel,
            firebaseFallbackModel = effectiveModel.firebaseFallbackModel,
            requiresVision = requiresVision,
            requiresStructuredExtraction = requiresStructured,
            reason = reason
        )
    }
}

/**
 * 1D. Controlled Tool Calling System
 * Validates tool invocations, enforces parameter safety, and prevents duplicate tool execution
 * within the same research task.
 */
class ToolCallingSystem {

    companion object {
        val APPROVED_TOOLS = setOf(
            "detect_intent",
            "web_search",
            "browser_inspect",
            "extract_product_specs",
            "compare_products",
            "analyze_image",
            "extract_metrics",
            "calculate_statistics",
            "generate_structured_cards"
        )
    }

    private val executedCallsByTask = ConcurrentHashMap<String, MutableSet<String>>()

    data class ToolCallValidation(
        val allowed: Boolean,
        val isDuplicate: Boolean = false,
        val reason: String = "OK"
    )

    fun validateAndRegisterToolCall(
        researchTaskId: String,
        toolName: String,
        canonicalArgumentKey: String
    ): ToolCallValidation {
        if (ActivityEventEngine.isTaskCancelled(researchTaskId)) {
            return ToolCallValidation(false, reason = "Task $researchTaskId is cancelled")
        }
        if (toolName !in APPROVED_TOOLS) {
            return ToolCallValidation(false, reason = "Unapproved tool: $toolName")
        }
        val normalizedSignature = "$toolName::${canonicalArgumentKey.trim().lowercase()}"
        val taskSet = executedCallsByTask.getOrPut(researchTaskId) {
            ConcurrentHashMap.newKeySet()
        }
        val added = taskSet.add(normalizedSignature)
        if (!added) {
            return ToolCallValidation(
                allowed = false,
                isDuplicate = true,
                reason = "Duplicate tool execution prevented for $normalizedSignature"
            )
        }
        return ToolCallValidation(allowed = true)
    }

    fun clearTask(researchTaskId: String) {
        executedCallsByTask.remove(researchTaskId)
    }
}

/**
 * 1E. Citation Manager
 * Normalizes, deduplicates, and verifies source URLs and domains, producing both
 * [StructuredCitation] objects and [WebSourceChip] UI chips.
 */
object CitationManager {
    // Assign numeric labels after filtering so a rejected URL never shifts a later link in the UI.
    private fun isUseful(title: String, url: String, excerpt: String): Boolean =
        !com.example.data.chat.output.SparkSourceFilter.isJunkSource(title, url, excerpt)


    fun buildCitations(
        searchResults: List<NormalizedSearchResult>,
        inspectedPages: List<WebPageExtract>,
        groundingSources: List<WebSourceChip>
    ): List<StructuredCitation> {
        val byUrl = LinkedHashMap<String, StructuredCitation>()
        var nextIndex = 1
        val canonical = HashSet<String>()

        // 1. Prioritize pages actually inspected by BrowserAgent
        for (page in inspectedPages) {
            if (!page.inspectionSucceeded) continue
            val validation = SandboxSecurityValidator.validateExternalUrl(page.finalUrl)
            if (!validation.isSafe) continue
            val key = validation.normalizedUrl
            if (isUseful(page.title.ifBlank { validation.host }, key, page.description.ifBlank { page.sanitizedText.take(180) }) &&
                canonical.add(com.example.data.chat.output.SparkSourceFilter.canonicalizeUrl(key))) {
                byUrl[key] = StructuredCitation(
                    index = nextIndex++,
                    title = page.title.ifBlank { validation.host },
                    url = validation.normalizedUrl,
                    domain = validation.host,
                    snippet = page.description.ifBlank { page.sanitizedText }.take(250),
                    pageRead = true,
                    publishedDate = page.publishedDate,
                    verified = true
                )
            }
        }

        // 2. A search result is evidence of discovery only.
        for (res in searchResults) {
            val validation = SandboxSecurityValidator.validateExternalUrl(res.url)
            if (!validation.isSafe) continue
            val key = validation.normalizedUrl
            if (isUseful(res.title.ifBlank { validation.host }, key, res.snippet.take(200)) &&
                canonical.add(com.example.data.chat.output.SparkSourceFilter.canonicalizeUrl(key))) {
                byUrl[key] = StructuredCitation(
                    index = nextIndex++,
                    title = res.title.ifBlank { validation.host },
                    url = validation.normalizedUrl,
                    domain = validation.host,
                    snippet = res.snippet.take(200),
                    publishedDate = res.publishedDate,
                    verified = false
                )
            }
        }

        // 3. Add Gemini grounding chunks
        for (chip in groundingSources) {
            val validation = SandboxSecurityValidator.validateExternalUrl(chip.uri)
            if (!validation.isSafe) continue
            val key = validation.normalizedUrl
            if (isUseful(chip.title.ifBlank { validation.host }, key, chip.snippet) &&
                canonical.add(com.example.data.chat.output.SparkSourceFilter.canonicalizeUrl(key))) {
                byUrl[key] = StructuredCitation(
                    index = nextIndex++,
                    title = chip.title.ifBlank { validation.host },
                    url = validation.normalizedUrl,
                    domain = validation.host,
                    snippet = chip.snippet.take(250),
                    verified = chip.pageRead,
                    pageRead = chip.pageRead
                )
            }
        }

        return byUrl.values.toList()
    }

    fun toWebSourceChips(citations: List<StructuredCitation>): List<WebSourceChip> {
        return citations.map {
            WebSourceChip(
                title = it.title,
                uri = it.url,
                domain = it.domain,
                snippet = it.snippet,
                pageRead = it.pageRead
            )
        }
    }
}
