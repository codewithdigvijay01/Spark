package com.example.data.engine

import com.example.data.gemini.GeminiConstants
import com.example.data.gemini.ResolvedInlineAttachment
import com.example.data.gemini.SparkAiModel
import com.example.ui.screens.main.SelectedTool
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/**
 * Prompt 3 — Strict Chat Intent Router.
 *
 * Separates Chat capabilities cleanly from the separate Build module:
 * - CHAT: standard conversational answer (explanations, Q&A, math, writing)
 * - WEB_RESEARCH: live search / current events / news / prices / explicit URLs
 * - CHART: structured interactive chart (<spark-block type="chart">)
 * - UI_PREVIEW: sandboxed inline HTML/CSS/JS concept UI (<spark-block type="ui">)
 * - CODE_ANSWER: runnable code snippet(s) rendered inline in Chat
 * - IMAGE_GENERATION: dedicated image generation pipeline (respecting negative constraints)
 * - BUILD_HANDOFF: explicit full multi-file project/repo creation -> hands off via "Open in Build"
 */
enum class SparkResponseMode {
    CHAT,
    WEB_RESEARCH,
    CHART,
    UI_PREVIEW,
    CODE_ANSWER,
    IMAGE_GENERATION,
    BUILD_HANDOFF
}

enum class SparkPreferredChartType(val wireVariant: String) {
    AUTO("auto"),
    LINE("line"),
    MULTI_LINE("multi_line"),
    AREA("area"),
    STACKED_AREA("stacked_area"),
    BAR("bar"),
    HBAR("hbar"),
    GROUPED_BAR("grouped_bar"),
    STACKED_BAR("stacked_bar"),
    STACKED_100_BAR("stacked_100_bar"),
    COMBO("combo"),
    PIE("pie"),
    DONUT("donut"),
    SCATTER("scatter"),
    BUBBLE("bubble"),
    HISTOGRAM("histogram"),
    BOX_PLOT("box_plot"),
    HEATMAP("heatmap"),
    RADAR("radar"),
    WATERFALL("waterfall"),
    CANDLESTICK("candlestick"),
    GAUGE("gauge"),
    FUNNEL("funnel"),
    TREEMAP("treemap"),
    KPI_SPARKLINE("kpi_sparkline");

    companion object {
        fun fromWireOrNull(raw: String?): SparkPreferredChartType? {
            val norm = raw?.trim()?.lowercase()?.replace('-', '_')?.replace(' ', '_') ?: return null
            return entries.firstOrNull {
                it.wireVariant == norm || it.name.equals(norm, ignoreCase = true)
            }
        }
    }
}

data class SparkResponseConstraints(
    val noImages: Boolean = false,
    val noImageGeneration: Boolean = false,
    val noCode: Boolean = false,
    val textOnly: Boolean = false,
    val noSearch: Boolean = false
)

data class SparkResponsePlan(
    val mode: SparkResponseMode,
    val searchAllowed: Boolean,
    val preferredChartType: SparkPreferredChartType? = null,
    val preferredUiStyle: String? = null,
    val allowCode: Boolean = true,
    val allowImages: Boolean = true,
    val constraints: SparkResponseConstraints = SparkResponseConstraints(),
    val confidence: Float = 1.0f,
    val isAmbiguous: Boolean = false,
    val handoffReason: String? = null,
    val handoffPrompt: String? = null,
    val reason: String = ""
)

object SparkChatIntentRouter {

    // Negative constraint patterns (English + Hinglish)
    private val NO_IMAGE_GEN_REGEX = Regex(
        "(?i)(?:\\b(?:no|don'?t|do\\s+not|never|without|skip)\\s+(?:generate|create|draw|make|produce)\\s+(?:an?\\s+|any\\s+)?(?:images?|pictures?|photos?|artwork|illustrations?)\\b|" +
            "\\b(?:image|photo|picture|tasveer|pic)\\s+(?:mat|nahi|na)\\s*(?:banana|banao|bana|generate\\s*karo|create\\s*karo)?\\b|" +
            "\\bmat\\s+(?:banana|banao)\\s+(?:koi\\s+)?(?:image|photo|picture)\\b|" +
            "\\bno\\s+ai\\s+image\\b)"
    )

    private val NO_IMAGES_REGEX = Regex(
        "(?i)(?:\\b(?:no|without|don'?t\\s+show|do\\s+not\\s+show|don'?t\\s+include|skip)\\s+(?:any\\s+)?(?:images?|photos?|pictures?|pics?|visuals?)\\b|" +
            "\\b(?:image|images|photo|photos|picture|pictures|tasveer)\\s+(?:mat|nahi|bhi\\s+nahi|na)\\b|" +
            "\\bbina\\s+(?:image|images|photo|photos)\\b)"
    )

    private val NO_CODE_REGEX = Regex(
        "(?i)(?:\\b(?:no|without|don'?t\\s+write|do\\s+not\\s+write|don'?t\\s+show|do\\s+not\\s+show|don'?t\\s+include|skip)\\s+(?:any\\s+)?(?:source\\s+)?codes?\\b|" +
            "\\bcode\\s+(?:bhi\\s+)?(?:nahi|na|mat)\\b|" +
            "\\bbina\\s+code\\b|" +
            "\\bcode\\s+mat\\s+(?:do|likho|dena|bhejo)\\b)"
    )

    private val TEXT_ONLY_REGEX = Regex(
        "(?i)\\b(text\\s+only|only\\s+text|plain\\s+text\\s+only|sirf\\s+text|keval\\s+text|just\\s+text)\\b"
    )

    private val NO_SEARCH_REGEX = Regex(
        "(?i)(?:\\b(?:no|without|don'?t|do\\s+not|skip)\\s+(?:web\\s+)?search\\b|" +
            "\\b(?:web\\s+)?search\\s+(?:mat|nahi|na)\\s*(?:karo|karna)?\\b|" +
            "\\boffline\\s+only\\b|\\bbina\\s+(?:web\\s+)?search\\b)"
    )

    // Explicit full multi-file project build handoff cues -> routes to BUILD_HANDOFF (never builds inside Chat)
    private val BUILD_HANDOFF_REGEX = Regex(
        "(?i)(?:\\b(full[\\s-]?stack\\s+app|multi[\\s-]?file\\s+(?:app|project|codebase|repo|repository)|" +
            "scaffold\\s+(?:a\\s+|an\\s+|the\\s+)?(?:project|app|repo)|" +
            "open\\s+in\\s+build|switch\\s+to\\s+build|vibe\\s*cod(?:e|ing)|" +
            "create\\s+(?:a\\s+)?(?:complete|full|entire)\\s+(?:react|next\\.?js|node|express|android|flutter|web)\\s+(?:app|project|backend|repo)|" +
            "files?\\s+ke\\s+saath|with\\s+(?:all\\s+)?project\\s+files|package\\.json\\s+and\\s+routes|" +
            "ek\\s+pura\\s+[a-z0-9+\\s]{1,30}(?:app|project|website)\\s+banao)\\b)"
    )

    // UI preview / screen design / prototype / widget cues -> UI_PREVIEW inside Chat
    private val UI_PREVIEW_REGEX = Regex(
        "(?i)(?:\\b(app\\s+ka\\s+ui|ui\\s+banao|ui\\s+example|ui\\s+mockup|ui\\s+design|ui\\s+preview|sample\\s+ui|" +
            "app\\s+ui|screen\\s+ui|mobile\\s+ui|glass\\s+ui|liquid\\s+glass\\s+ui|dynamic\\s+island|" +
            "prototype|wireframe|landing\\s+page|screen\\s+design|mockup\\s+banao|interactive\\s+ui|" +
            "widget\\s+ui|dashboard\\s+ui|layout\\s+example)\\b|" +
            "\\b(?:app|screen|widget|dashboard)\\s+banana\\s+hai\\b.*\\bui\\b)"
    )

    // Chart / graph / quantitative visualization cues
    private val CHART_REGEX = Regex(
        "(?i)\\b(chart|charts|graph|graphs|plot|plots|histogram|candlestick|ohlc|k-?line|kline|" +
            "box\\s*plot|boxplot|heatmap|heat\\s+map|radar\\s+chart|spider\\s+chart|waterfall\\s+chart|" +
            "gauge\\s+chart|funnel\\s+chart|treemap|tree\\s+map|sparkline|kpi\\s+card|" +
            "donut\\s+chart|pie\\s+chart|scatter\\s+plot|bubble\\s+chart|bar\\s+chart|line\\s+chart|area\\s+chart|" +
            "profit\\s*(?:&|and|/)?\\s*loss\\s*(?:chart|graph)|pnl\\s*(?:chart|graph)|p&l\\s*(?:chart|graph)|" +
            "trading\\s+.*?(?:chart|graph)|trend\\s+(?:chart|graph)|chart\\s+dikhao|graph\\s+dikhao|" +
            "chart\\s+banao|graph\\s+banao)\\b"
    )

    // Code snippet / programming help cues (rendered in Chat CODE_ANSWER, NOT Build mode)
    private val CODE_ANSWER_REGEX = Regex(
        "(?i)\\b(write\\s+(?:a\\s+|an\\s+|me\\s+a\\s+)?(?:kotlin|java|python|js|javascript|ts|typescript|sql|c\\+\\+|rust|go|swift|bash|shell|regex|compose|coroutine)\\b|" +
            "code\\s+(?:likho|do|banao|samjhao|example)|snippet|helper\\s+function|algorithm|" +
            "debug\\s+(?:this|my)?\\s*code|fix\\s+this\\s+(?:bug|error|code|function|query)|" +
            "refactor\\s+this|sql\\s+query|regex\\s+(?:for|to)|composable\\s+function|" +
            "implement\\s+(?:a\\s+)?(?:function|class|method|retry|debounce|sort|parser))\\b"
    )

    // Explicit image generation cues
    private val IMAGE_GEN_DIRECT_REGEX = Regex(
        "(?i)(?:^\\s*/imagine\\b|^\\s*imagine\\s+|" +
            "\\b(?:create|generate|draw|paint|sketch|render|make)\\s+(?:an?\\s+|me\\s+an?\\s+|a\\s+new\\s+)?(?:ai\\s+)?(?:image|picture|photo|photograph|artwork|illustration|wallpaper|logo|poster|portrait|avatar|sticker|icon|scene)\\b|" +
            "\\b(?:tasveer|chitra|photo|image)\\s+(?:banao|banado|bana\\s+do|generate\\s+karo|create\\s+karo)\\b)"
    )

    private val IMAGE_EDIT_REGEX = Regex(
        "(?i)^\\s*(?:please\\s+)?(restyle|transform|turn\\s+this|make\\s+it|make\\s+this|change\\s+the\\s+background|" +
            "edit\\s+this\\s+photo|edit\\s+this\\s+image|convert\\s+this\\s+into|turn\\s+me\\s+into)\\b"
    )

    // Web research / news / live prices / factual search cues
    private val NEWS_OR_IMAGES_RESEARCH_REGEX = Regex(
        "(?i)\\b(news|headlines|breaking|current\\s+events|khabar|aaj\\s+ki\\s+news|tech\\s+news|today'?s\\s+.*news|" +
            "latest\\s+.*news|live\\s+updates|scorecard|stock\\s+price|gold\\s+price|crypto\\s+price|weather\\s+in)\\b"
    )

    fun extractConstraints(userQuery: String): SparkResponseConstraints {
        val textOnly = TEXT_ONLY_REGEX.containsMatchIn(userQuery)
        val noImageGen = textOnly || NO_IMAGE_GEN_REGEX.containsMatchIn(userQuery)
        val noImages = textOnly || NO_IMAGES_REGEX.containsMatchIn(userQuery) || noImageGen
        val noCode = textOnly || NO_CODE_REGEX.containsMatchIn(userQuery)
        val noSearch = NO_SEARCH_REGEX.containsMatchIn(userQuery)
        return SparkResponseConstraints(
            noImages = noImages,
            noImageGeneration = noImageGen,
            noCode = noCode,
            textOnly = textOnly,
            noSearch = noSearch
        )
    }

    fun detectPreferredChartType(userQuery: String): SparkPreferredChartType {
        val q = userQuery.lowercase()
        return when {
            q.contains("candlestick") || q.contains("ohlc") || q.contains("kline") || q.contains("k-line") ->
                SparkPreferredChartType.CANDLESTICK
            q.contains("waterfall") || q.contains("bridge chart") ->
                SparkPreferredChartType.WATERFALL
            q.contains("box plot") || q.contains("boxplot") || q.contains("whisker") ->
                SparkPreferredChartType.BOX_PLOT
            q.contains("heatmap") || q.contains("heat map") ->
                SparkPreferredChartType.HEATMAP
            q.contains("radar") || q.contains("spider") ->
                SparkPreferredChartType.RADAR
            q.contains("treemap") || q.contains("tree map") ->
                SparkPreferredChartType.TREEMAP
            q.contains("funnel") ->
                SparkPreferredChartType.FUNNEL
            q.contains("gauge") || q.contains("speedometer") ->
                SparkPreferredChartType.GAUGE
            q.contains("histogram") || q.contains("distribution") ->
                SparkPreferredChartType.HISTOGRAM
            q.contains("sparkline") || q.contains("kpi") ->
                SparkPreferredChartType.KPI_SPARKLINE
            q.contains("bubble") ->
                SparkPreferredChartType.BUBBLE
            q.contains("scatter") || q.contains("correlation") ->
                SparkPreferredChartType.SCATTER
            q.contains("donut") || q.contains("doughnut") ->
                SparkPreferredChartType.DONUT
            q.contains("pie") ->
                SparkPreferredChartType.PIE
            q.contains("100%") && q.contains("stack") ->
                SparkPreferredChartType.STACKED_100_BAR
            q.contains("stacked bar") ->
                SparkPreferredChartType.STACKED_BAR
            q.contains("grouped bar") ->
                SparkPreferredChartType.GROUPED_BAR
            q.contains("horizontal bar") || q.contains("hbar") ->
                SparkPreferredChartType.HBAR
            q.contains("combo") || q.contains("dual axis") || (q.contains("bar") && q.contains("line")) ->
                SparkPreferredChartType.COMBO
            q.contains("stacked area") ->
                SparkPreferredChartType.STACKED_AREA
            q.contains("area chart") || q.contains("area graph") ->
                SparkPreferredChartType.AREA
            q.contains("multi line") || q.contains("multi-line") || q.contains("multiple line") ->
                SparkPreferredChartType.MULTI_LINE
            q.contains("profit") && q.contains("loss") ->
                SparkPreferredChartType.BAR
            q.contains("pnl") || q.contains("p&l") ->
                SparkPreferredChartType.BAR
            q.contains("bar chart") || q.contains("bar graph") || q.contains("bar wala") ->
                SparkPreferredChartType.BAR
            q.contains("line chart") || q.contains("line graph") || q.contains("line wala") ->
                SparkPreferredChartType.LINE
            else -> SparkPreferredChartType.AUTO
        }
    }

    private fun detectUiStyle(userQuery: String): String? {
        val q = userQuery.lowercase()
        return when {
            q.contains("dynamic island") -> "dynamic_island"
            q.contains("liquid glass") || q.contains("glassmorphism") || q.contains("glass") -> "liquid_glass"
            q.contains("dashboard") -> "dashboard"
            q.contains("landing") -> "landing_page"
            q.contains("player") || q.contains("music") -> "media_player"
            q.contains("wallet") || q.contains("finance") || q.contains("fintech") -> "fintech"
            else -> null
        }
    }

    fun classifyDeterministic(
        userQuery: String,
        hasImageAttachments: Boolean = false,
        attachments: List<ResolvedInlineAttachment> = emptyList(),
        selectedTool: SelectedTool? = null,
        globalWebSearchEnabled: Boolean = true,
        perMessageOverride: PerMessageWebOverride = PerMessageWebOverride.AUTO,
        parentalWebAllowed: Boolean = true
    ): SparkResponsePlan {
        val trimmed = userQuery.trim()
        val constraints = extractConstraints(trimmed)
        val allowSearchByPrefs = parentalWebAllowed &&
            !constraints.noSearch &&
            when (perMessageOverride) {
                PerMessageWebOverride.FORCE_OFF -> false
                PerMessageWebOverride.FORCE_ON -> true
                PerMessageWebOverride.AUTO -> globalWebSearchEnabled
            }
        val forceSearch = parentalWebAllowed && !constraints.noSearch &&
            perMessageOverride == PerMessageWebOverride.FORCE_ON

        if (trimmed.isEmpty()) {
            return SparkResponsePlan(
                mode = SparkResponseMode.CHAT,
                searchAllowed = false,
                allowCode = !constraints.noCode,
                allowImages = !constraints.noImages,
                constraints = constraints,
                reason = "Empty prompt defaulted to CHAT."
            )
        }

        // 1. Explicit tool selection takes top priority (except negative constraints on images)
        val isImageTool = selectedTool?.id.equals("image_generator", ignoreCase = true) ||
            selectedTool?.id.equals("image_edit", ignoreCase = true) ||
            selectedTool?.label?.contains("Create Image", ignoreCase = true) == true ||
            selectedTool?.label?.contains("Imagine", ignoreCase = true) == true
        if (isImageTool && !constraints.noImageGeneration) {
            return SparkResponsePlan(
                mode = SparkResponseMode.IMAGE_GENERATION,
                searchAllowed = false,
                allowCode = false,
                allowImages = true,
                constraints = constraints,
                reason = "Explicit image tool selected."
            )
        }
        if (selectedTool?.id == GeminiConstants.TOOL_ID_TRUTH_CHECK || selectedTool?.id == "deep_research") {
            return SparkResponsePlan(
                mode = SparkResponseMode.WEB_RESEARCH,
                searchAllowed = allowSearchByPrefs,
                allowCode = !constraints.noCode,
                allowImages = !constraints.noImages,
                constraints = constraints,
                reason = "Research / truth-check tool selected."
            )
        }

        // 2. If user explicitly forbade rich outputs ("sirf text" / "text only"), stay pure CHAT
        if (constraints.textOnly) {
            return SparkResponsePlan(
                mode = SparkResponseMode.CHAT,
                searchAllowed = forceSearch || (allowSearchByPrefs && IntentDetectionService.hasWebOrUrlSignal(trimmed)),
                allowCode = false,
                allowImages = false,
                constraints = constraints,
                reason = "Explicit text-only constraint requested."
            )
        }

        // 3. Explicit multi-file / full repository project request -> BUILD_HANDOFF (never mutates files in Chat)
        val asksUiPreview = UI_PREVIEW_REGEX.containsMatchIn(trimmed)
        if (BUILD_HANDOFF_REGEX.containsMatchIn(trimmed) && !asksUiPreview) {
            return SparkResponsePlan(
                mode = SparkResponseMode.BUILD_HANDOFF,
                searchAllowed = false,
                allowCode = !constraints.noCode,
                allowImages = false,
                constraints = constraints,
                handoffReason = "Full multi-file project builds live in the Build tab so Chat stays fast and never alters workspace files unexpectedly.",
                handoffPrompt = trimmed,
                reason = "Full project/repository creation belongs in Build workspace."
            )
        }

        // 4. Live UI Preview request ("App ka UI banao", "Dynamic island app banana hai, uska UI example do...")
        if (asksUiPreview) {
            return SparkResponsePlan(
                mode = SparkResponseMode.UI_PREVIEW,
                searchAllowed = forceSearch,
                preferredUiStyle = detectUiStyle(trimmed),
                allowCode = !constraints.noCode,
                allowImages = !constraints.noImages,
                constraints = constraints,
                reason = "Interactive concept UI preview requested."
            )
        }

        // 5. Chart / Graph / P&L analytics visualization
        if (CHART_REGEX.containsMatchIn(trimmed) || IntentDetectionService.detectIntent(trimmed, attachments, selectedTool, forceSearch) == RequestIntent.DATA_EXTRACTION_DASHBOARD) {
            val chartType = detectPreferredChartType(trimmed)
            val asksLiveData = NEWS_OR_IMAGES_RESEARCH_REGEX.containsMatchIn(trimmed) ||
                Regex("(?i)\\b(2025|2026|today|latest|live|current\\s+price)\\b").containsMatchIn(trimmed)
            return SparkResponsePlan(
                mode = SparkResponseMode.CHART,
                searchAllowed = allowSearchByPrefs && (forceSearch || asksLiveData),
                preferredChartType = chartType,
                allowCode = false,
                allowImages = !constraints.noImages,
                constraints = constraints,
                reason = "Chart visualization requested ($chartType)."
            )
        }

        // 6. Explicit Image Generation (ONLY if not suppressed by "image mat banana" / noImages / noImageGeneration)
        val wantsGeneratedImage = IMAGE_GEN_DIRECT_REGEX.containsMatchIn(trimmed) ||
            (hasImageAttachments && IMAGE_EDIT_REGEX.containsMatchIn(trimmed))
        if (wantsGeneratedImage && !constraints.noImageGeneration && !constraints.noImages) {
            return SparkResponsePlan(
                mode = SparkResponseMode.IMAGE_GENERATION,
                searchAllowed = false,
                allowCode = false,
                allowImages = true,
                constraints = constraints,
                reason = "Explicit image generation request."
            )
        }

        // 7. News / Live Facts / Explicit Web Research (checked before generic code/chat)
        val baseIntent = IntentDetectionService.detectIntent(
            userQuery = trimmed,
            attachments = attachments,
            selectedTool = selectedTool,
            explicitWebSearch = forceSearch
        )
        val hasNewsOrLiveCue = NEWS_OR_IMAGES_RESEARCH_REGEX.containsMatchIn(trimmed) ||
            baseIntent in setOf(
                RequestIntent.LIVE_NEWS,
                RequestIntent.PRODUCT_RESEARCH,
                RequestIntent.ONLINE_PRICE_RESEARCH,
                RequestIntent.WEB_SEARCH
            ) || IntentDetectionService.hasWebOrUrlSignal(trimmed)

        if (hasNewsOrLiveCue && allowSearchByPrefs) {
            return SparkResponsePlan(
                mode = SparkResponseMode.WEB_RESEARCH,
                searchAllowed = true,
                allowCode = !constraints.noCode,
                allowImages = !constraints.noImages,
                constraints = constraints,
                reason = "Live web facts/news/research requested (${baseIntent.name})."
            )
        }

        // 8. Code Answer inside Chat (never triggers Build mode)
        if (!constraints.noCode && CODE_ANSWER_REGEX.containsMatchIn(trimmed)) {
            return SparkResponsePlan(
                mode = SparkResponseMode.CODE_ANSWER,
                searchAllowed = forceSearch,
                allowCode = true,
                allowImages = !constraints.noImages,
                constraints = constraints,
                reason = "Inline code helper/explanation in Chat."
            )
        }

        // 9. Standard Chat
        val ambiguousSignals = Regex("(?i)\\b(show\\s+me|example|design|make\\s+something|visualize)\\b").containsMatchIn(trimmed) &&
            trimmed.split(Regex("\\s+")).size <= 10
        return SparkResponsePlan(
            mode = SparkResponseMode.CHAT,
            searchAllowed = forceSearch,
            allowCode = !constraints.noCode,
            allowImages = !constraints.noImages,
            constraints = constraints,
            confidence = if (ambiguousSignals) 0.6f else 0.95f,
            isAmbiguous = ambiguousSignals,
            reason = if (baseIntent == RequestIntent.VISION_ANALYSIS) "Multimodal vision analysis in Chat." else "Direct Chat response."
        )
    }

    /**
     * Parses the compact JSON classification returned by the optional fast LLM fallback classifier.
     */
    fun parseLlmClassifierJson(
        rawJson: String,
        fallback: SparkResponsePlan
    ): SparkResponsePlan {
        return runCatching {
            val cleaned = rawJson
                .removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
            val start = cleaned.indexOf('{')
            val end = cleaned.lastIndexOf('}')
            if (start < 0 || end <= start) return fallback
            val obj = JSONObject(cleaned.substring(start, end + 1))

            val rawMode = obj.optString("mode", fallback.mode.name).trim().uppercase()
            var mode = runCatching { SparkResponseMode.valueOf(rawMode) }.getOrDefault(fallback.mode)

            // Hard safety overrides: negative constraints NEVER yield to LLM guesses
            if (fallback.constraints.textOnly) {
                mode = SparkResponseMode.CHAT
            } else if ((fallback.constraints.noImageGeneration || fallback.constraints.noImages) && mode == SparkResponseMode.IMAGE_GENERATION) {
                mode = fallback.mode
            } else if (fallback.constraints.noCode && mode == SparkResponseMode.CODE_ANSWER) {
                mode = SparkResponseMode.CHAT
            }

            val llmSearchAllowed = if (obj.has("searchAllowed")) obj.optBoolean("searchAllowed") else fallback.searchAllowed
            val effectiveSearch = llmSearchAllowed && !fallback.constraints.noSearch &&
                (fallback.searchAllowed || mode == SparkResponseMode.WEB_RESEARCH)

            val chartType = SparkPreferredChartType.fromWireOrNull(obj.optString("preferredChartType"))
                ?: fallback.preferredChartType
            val uiStyle = obj.optString("preferredUiStyle").takeIf { it.isNotBlank() && it != "null" }
                ?: fallback.preferredUiStyle
            val allowCode = !fallback.constraints.noCode && obj.optBoolean("allowCode", fallback.allowCode)
            val allowImages = !fallback.constraints.noImages && obj.optBoolean("allowImages", fallback.allowImages)

            fallback.copy(
                mode = mode,
                searchAllowed = effectiveSearch,
                preferredChartType = chartType,
                preferredUiStyle = uiStyle,
                allowCode = allowCode,
                allowImages = allowImages,
                isAmbiguous = false,
                confidence = 0.9f,
                reason = "Refined via fast intent classifier ($mode)."
            )
        }.getOrDefault(fallback)
    }

    /**
     * Optional fast secondary JSON classifier (~650ms budget) only triggered when deterministic rules are ambiguous.
     */
    suspend fun classifyWithOptionalLlmRefinement(
        deterministicPlan: SparkResponsePlan,
        userQuery: String,
        fastClassifierCall: (suspend (String) -> String?)? = null
    ): SparkResponsePlan {
        if (!deterministicPlan.isAmbiguous || fastClassifierCall == null) return deterministicPlan
        val prompt = """
            Classify the user prompt into ONE JSON object with keys:
            {"mode":"CHAT|WEB_RESEARCH|CHART|UI_PREVIEW|CODE_ANSWER|IMAGE_GENERATION|BUILD_HANDOFF","searchAllowed":bool,"preferredChartType":string|null,"preferredUiStyle":string|null,"allowCode":bool,"allowImages":bool}
            Rules: Never pick BUILD_HANDOFF unless the user asks to create a full multi-file project/repository. Single-screen/concept UI belongs in UI_PREVIEW. Return ONLY raw JSON.
            Prompt: ${userQuery.take(360)}
        """.trimIndent()
        val raw = withTimeoutOrNull(650L) {
            runCatching { fastClassifierCall(prompt) }.getOrNull()
        } ?: return deterministicPlan
        return parseLlmClassifierJson(raw, deterministicPlan)
    }

    fun buildPlanSystemDirective(plan: SparkResponsePlan): String {
        val sb = StringBuilder()
        sb.appendLine("[RESPONSE PLAN: mode=${plan.mode.name}, searchAllowed=${plan.searchAllowed}, allowCode=${plan.allowCode}, allowImages=${plan.allowImages}]")
        when (plan.mode) {
            SparkResponseMode.UI_PREVIEW -> {
                sb.appendLine(
                    "INTENT = UI_PREVIEW. Output ONE self-contained interactive prototype inside `<spark-block type=\"ui\">...</spark-block>` (HTML + CSS + vanilla JS inside that single tag, responsive 320px-420px phone viewport, CSS theme variables on :root and [data-theme=\"dark\"]). " +
                        "Do NOT generate images or call image tools, and do NOT print raw fenced ```html/```css/```js code blocks in the explanation prose."
                )
                if (!plan.preferredUiStyle.isNullOrBlank()) {
                    sb.appendLine("Preferred UI style cue: ${plan.preferredUiStyle}.")
                }
            }
            SparkResponseMode.CHART -> {
                val variantHint = plan.preferredChartType?.takeIf { it != SparkPreferredChartType.AUTO }?.wireVariant
                sb.appendLine(
                    "INTENT = CHART. Return ONE structured `<spark-block type=\"chart\">JSON</spark-block>` block (NEVER ASCII art)." +
                        (if (variantHint != null) " Preferred chart variant: \"$variantHint\"." else "") +
                        " If the user did not supply exact numbers, set `\"sample\":true` and clearly mark sample data; if they supplied numbers or P&L values, preserve exact signs (positive profit & negative loss) and let the app compute statistics/totals."
                )
            }
            SparkResponseMode.CODE_ANSWER -> {
                sb.appendLine(
                    "INTENT = CODE_ANSWER. Answer cleanly inside Chat using properly tagged Markdown fenced code blocks (```kotlin, ```python, etc.) with concise explanation. Do NOT claim to have edited workspace files."
                )
            }
            SparkResponseMode.WEB_RESEARCH -> {
                sb.appendLine(
                    "INTENT = WEB_RESEARCH. Summarize verified search findings clearly with source citations [1], [2]. " +
                        if (plan.allowImages) {
                            "Include `<spark-block type=\"images\">` only for grounded visual topics/news stories."
                        } else {
                            "Do NOT include `<spark-block type=\"images\">` or Markdown image links."
                        }
                )
            }
            SparkResponseMode.CHAT -> {
                sb.appendLine(
                    "INTENT = CHAT. Answer directly, accurately, and concisely without unnecessary tool blocks or workspace file edits."
                )
            }
            SparkResponseMode.IMAGE_GENERATION,
            SparkResponseMode.BUILD_HANDOFF -> Unit
        }
        if (plan.constraints.noCode) {
            sb.appendLine("STRICT CONSTRAINT (NO CODE): Do NOT include raw markdown code fences (```...```) or source code listings in your reply.")
        }
        if (plan.constraints.noImages || plan.constraints.noImageGeneration) {
            sb.appendLine("STRICT CONSTRAINT (NO IMAGES): Do NOT include `<spark-block type=\"images\">`, image placeholders, or generated artwork.")
        }
        if (plan.constraints.textOnly) {
            sb.appendLine("STRICT CONSTRAINT (TEXT ONLY): Respond in clean readable prose text only without rich blocks, images, or code blocks.")
        }
        return sb.toString().trim()
    }

    /**
     * Hard post-response safeguard guaranteeing negative user constraints ("image mat banana", "code bhi nahi", "sirf text")
     * are strictly honored even if the model drifted.
     */
    fun enforceOutputConstraints(
        rawText: String,
        plan: SparkResponsePlan
    ): String {
        if (rawText.isBlank()) return rawText
        var result = rawText

        if (plan.constraints.textOnly) {
            result = result
                .replace(Regex("""<spark-block\b[^>]*>[\s\S]*?(?:</spark-block>|$)""", RegexOption.IGNORE_CASE), "")
                .replace(Regex("""```[\s\S]*?```"""), "")
                .replace(Regex("""!\[[^\]\n]*]\([^)\n]*\)"""), "")
            return result.replace(Regex("\n{3,}"), "\n\n").trim()
        }

        if (plan.constraints.noImages || plan.constraints.noImageGeneration || !plan.allowImages) {
            result = result
                .replace(
                    Regex("""<spark-block\b[^>]*type=["']images["'][^>]*>[\s\S]*?(?:</spark-block>|$)""", RegexOption.IGNORE_CASE),
                    ""
                )
                .replace(Regex("""!\[[^\]\n]*]\([^)\n]*\)"""), "")
        }

        if (plan.constraints.noCode || !plan.allowCode) {
            // Note: In UI_PREVIEW mode, <spark-block type="ui"> is the sandboxed visual prototype itself, NOT a raw code listing,
            // while visible ```html / ```css / ```kotlin code fences MUST be removed.
            result = result.replace(Regex("""```[\s\S]*?```"""), "")
            if (plan.mode != SparkResponseMode.UI_PREVIEW) {
                result = result.replace(
                    Regex("""<spark-block\b[^>]*type=["']filetree["'][^>]*>[\s\S]*?(?:</spark-block>|$)""", RegexOption.IGNORE_CASE),
                    ""
                )
            }
        }

        return result.replace(Regex("\n{3,}"), "\n\n").trim()
    }
}
