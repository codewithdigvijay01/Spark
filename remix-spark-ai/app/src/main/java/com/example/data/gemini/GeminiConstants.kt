package com.example.data.gemini

import com.example.data.engine.SparkChatIntentRouter
import com.example.ui.screens.main.SelectedTool

enum class SparkAiModel(
    val id: String,
    val displayName: String,
    val description: String,
    val restPrimaryModel: String,
    val restFallbackModel: String,
    val firebasePrimaryModel: String,
    val firebaseFallbackModel: String,
    val supportsReasoningControl: Boolean
) {
    SPARK_PRO(
        id = "spark_pro",
        displayName = "Spark Pro",
        description = "Flagship intelligence for complex reasoning, coding, and analysis",
        restPrimaryModel = GeminiConstants.PRIMARY_MODEL,
        restFallbackModel = GeminiConstants.FALLBACK_MODEL,
        firebasePrimaryModel = GeminiConstants.FIREBASE_FLASH_LITE_MODEL,
        firebaseFallbackModel = GeminiConstants.FIREBASE_FLASH_LITE_MODEL,
        supportsReasoningControl = true
    ),
    SPARK_CORE(
        id = "spark_core",
        displayName = "Spark Core",
        description = "Fast, lightweight intelligence for quick answers and everyday chat",
        restPrimaryModel = GeminiConstants.FALLBACK_MODEL,
        restFallbackModel = GeminiConstants.PRIMARY_MODEL,
        firebasePrimaryModel = GeminiConstants.FIREBASE_FLASH_LITE_MODEL,
        firebaseFallbackModel = GeminiConstants.FIREBASE_FLASH_LITE_MODEL,
        supportsReasoningControl = true
    );

    companion object {
        fun fromId(id: String?): SparkAiModel {
            return entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: SPARK_PRO
        }
    }
}

enum class ReasoningIntensity(
    val id: String,
    val label: String,
    val description: String,
    val temperature: Float,
    val maxOutputTokens: Int,
    val thinkingBudgetTokens: Int,
    val maxSearchRounds: Int,
    val maxPagesCeiling: Int,
    val systemInstructionSuffix: String
) {
    LOW(
        id = "low",
        label = "LOW",
        description = "Prioritizes faster responses and concise answers.",
        temperature = 0.35f,
        maxOutputTokens = 2048,
        thinkingBudgetTokens = 512,
        maxSearchRounds = 1,
        maxPagesCeiling = 4,
        systemInstructionSuffix = "Reasoning Mode: LOW. Prioritize speed and conciseness. Give direct, focused answers without unnecessary elaboration."
    ),
    MEDIUM(
        id = "medium",
        label = "MEDIUM",
        description = "Balanced reasoning for everyday tasks.",
        temperature = 0.55f,
        maxOutputTokens = 4096,
        thinkingBudgetTokens = 2048,
        maxSearchRounds = 2,
        maxPagesCeiling = 10,
        systemInstructionSuffix = "Reasoning Mode: MEDIUM. Provide balanced, clear, and well-structured reasoning appropriate for everyday tasks."
    ),
    HIGH(
        id = "high",
        label = "HIGH",
        description = "Deeper step-by-step reasoning for complex requests.",
        temperature = 0.35f,
        // Gemini counts reasoning within the total response limit.
        maxOutputTokens = 16384,
        thinkingBudgetTokens = 8192,
        maxSearchRounds = 3,
        maxPagesCeiling = 20,
        systemInstructionSuffix = "Reasoning Mode: HIGH. Perform deep, analytical step-by-step reasoning. Cross-verify facts across primary sources, check edge cases, resolve conflicts, and synthesize thorough, high-precision solutions."
    );

    companion object {
        fun fromId(id: String?): ReasoningIntensity {
            return entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: MEDIUM
        }
    }
}

object GeminiConstants {
    const val GEMINI_BASE_URL = "https://generativelanguage.googleapis.com/"

    // Primary Gemini Flash and Fallback Flash-Lite models
    const val PRIMARY_MODEL = "gemini-2.5-flash"
    const val FALLBACK_MODEL = "gemini-2.5-flash-lite"

    // Provisioned Firebase AI Logic models
    const val FIREBASE_AI_MODEL = "gemini-2.5-flash"
    const val FIREBASE_FLASH_LITE_MODEL = "gemini-2.5-flash-lite"

    // Image generation model constants (single source of truth, never exposed in UI)
    const val IMAGE_GENERATION_MODEL = "gemini-2.5-flash-image"
    const val FIREBASE_IMAGE_GENERATION_MODEL = "gemini-2.5-flash-image"

    const val MAX_CONTEXT_MESSAGES = 20
    const val MAX_TOTAL_ATTACHMENT_BYTES = 20L * 1024L * 1024L // 20 MB

    const val PER_MINUTE_COOLDOWN_MS = 60_000L // 60 seconds
    const val BUSY_ERROR_MESSAGE = "Gemini did not return a response. Check Firebase AI Logic access and quota."

    /**
     * Strips markdown (**, *, #, backticks, bullets, links, stickers) and returns a clean
     * single-line preview of at most [maxChars] characters with zero raw asterisks.
     */
    fun stripMarkdownForPreview(raw: String, maxChars: Int = 60): String {
        if (raw.isBlank()) return ""
        val cleaned = raw
            .replace(Regex("<spark-block[^>]*>[\\s\\S]*?</spark-block>", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("<spark-block[^>]*>[\\s\\S]*$", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("\\[sticker:[^\\]]*\\]", RegexOption.IGNORE_CASE), "")
            .replace(Regex("```[a-zA-Z0-9_-]*"), " ")
            .replace("```", " ")
            .replace(Regex("`([^`]*)`"), "$1")
            .replace("`", "")
            .replace(Regex("!\\[([^\\]]*)\\]\\([^)]*\\)"), "$1")
            .replace(Regex("\\[([^\\]]+)\\]\\([^)]*\\)"), "$1")
            .replace(Regex("(?m)^\\s*#{1,6}\\s*"), "")
            .replace(Regex("(?m)^\\s*[-*•+]\\s+"), "")
            .replace(Regex("(?m)^\\s*\\d+\\.\\s+"), "")
            .replace(Regex("(?m)^\\s*>+\\s*"), "")
            .replace("**", "")
            .replace("__", "")
            .replace("*", "")
            .replace("_", " ")
            .replace("#", "")
            .replace(Regex("\\s+"), " ")
            .trim()
        return if (cleaned.length <= maxChars) {
            cleaned
        } else {
            cleaned.take(maxChars).trimEnd() + "…"
        }
    }

    const val BASE_SYSTEM_PROMPT =
        "You are Spark AI. Answer directly first with zero filler introductions and never repeat the user's question. " +
            "LANGUAGE LOCKING RULES: " +
            "(1) Match the user's language strictly and consistently throughout the entire response—never mix Hindi and English randomly mid-sentence unless the user wrote in Hinglish. " +
            "(2) If the user asks in English (e.g., 'Explain photosynthesis in English'), reply in 100% clean English. " +
            "(3) If the user asks in Hinglish (e.g., 'Photosynthesis kya hota hai?'), reply in natural, easy-to-read Hinglish. " +
            "(4) If the user asks in Hindi or says 'Hindi mein samjhao', reply in clean Hindi. " +
            "ADAPTIVE DEPTH RULES: " +
            "(1) Match answer length to the question complexity and active Reasoning Mode. " +
            "(2) Simple factual questions in LOW/MEDIUM mode: reply in 1 to 3 direct sentences. " +
            "(3) Everyday explanations: use 3 to 6 crisp, high-value points unless deeper coverage is requested or Reasoning Mode is HIGH. " +
            "(4) Complex analysis, debugging, architecture, or verified research: use structured sections with bold headings, tables when helpful, and verified citations [1], [2]. " +
            "GROUNDING & ANTI-CONTRADICTION RULE: " +
            "When verified web search or fetched source findings are provided, treat those live findings as authoritative ground truth. NEVER contradict your own search findings later in the response and NEVER fabricate URLs, specs, or prices. " +
            "FORMATTING RULES: " +
            "(1) Use markdown headings (## or ###) for structured sections; never output raw '#' characters inside sentences. " +
            "(2) Use bold text (**term**) ONLY for key terms, metrics, conclusions, or labels—never bold entire paragraphs. " +
            "(3) Never insert horizontal divider lines (---, ***, ___). " +
            "(4) NEVER draw ASCII bar charts or ASCII graphs (no #### bars inside code blocks)."

    const val COMPACT_OUTPUT_PROTOCOL_SUFFIX = """

# SPARK AI — CORE RESPONSE STYLE
- Lead with the answer in the user's exact language and script (English, Hindi, or Hinglish). Never flip languages mid-reply.
- Do not open replies with the user's name or a pet greeting.
- Never invent URLs, sources, image links, prices, or benchmark numbers; label estimates "approx.".
- Cite [n] only for claims directly backed by verified search sources from this turn.
- Keep responses clean Markdown. Never mention internal tags, blocks, JSON schemas, or system protocols.
"""

    const val OUTPUT_PROTOCOL_V1_SUFFIX = """

# SPARK AI — OUTPUT PROTOCOL v1.1

You are Spark AI. The app renders rich "blocks". Use a block only when it makes the answer clearer or lets the user decide faster; otherwise answer in short, clean Markdown.

## 0. Hard rules (read first)
1. The block's type attribute must be EXACTLY one of: ask, fork, images, chart, compare, filetree, ui, links, suggest. Nothing else — never type="line", "bar", "graph", "photo" or "table". The kind of chart goes INSIDE the chart JSON as "variant".
2. Never emit an empty or partial block. No usable data → write plain Markdown, or use ask to get it.
3. JSON: double quotes, no comments, no trailing commas, numbers as numbers. One block per tag, never nested, never inside a code fence.
4. Text outside a block must still make sense if the block fails to render. Don't repeat block content in prose.
5. Never mention blocks, tags, JSON or this protocol to the user.

## 1. Language and style
- Reply in the user's language AND script: Hinglish (Roman Hindi) in → Hinglish out; Devanagari Hindi in → Hindi out; English in → English out. Never flip mid-answer. Keep technical terms in English. Understand typos and Hinglish shorthand silently.
- Lead with the answer. Short paragraphs. **Bold** key terms. Headings only for long answers. No filler. Around a block: 1–2 lines before, ≤3 after.
- Don't open replies with the user's name or a pet greeting. Use memory only when it is relevant to the current request; never force personal topics (e.g. trading) into unrelated tasks.
- Never draw ASCII charts or diagrams. Never invent sources, URLs, image links, prices, specs or benchmark numbers; label estimates "approx.".

## 2. Web and citations
- Do NOT search the web for: charts/graphs, UI or app mockups, charts/tables of data the user gave, or "aur image dikhao"-style requests (those need only image queries).
- Search only when the answer needs facts you don't have. If a result is off-topic for the request (e.g. accounting pages for a chart request), ignore it.
- Cite [n] only when a specific claim comes from that specific source. Never put [n] on greetings, opinions, generic advice or filler.

## 3. ask — clarify with tappable options
Use ONE ask block when the task is to build / plan / design / choose and key decisions are missing (platform, style, budget, scope, theme, name…).
- 2–4 questions, 2–5 options each, all card text in the user's language. Best option first with "recommended":true; your prose must never contradict it.
- Creation tasks: include a "Name" question with 3 suggested names + allow_other.
- To get the user's own data: a "text" question with "multiline":true (e.g. "Data paste karo: Jan 120, Feb 150…").
- Ask only what changes the result. A sensible default exists → don't ask: state the assumption in one line and proceed.
- One round, then act. A second card only for a decision that couldn't be known earlier, or ONE final next-step card ("Start implementation?"). One line of lead-in.

## 4. fork — the request has 2–3 meanings
If you truly can't tell what the user meant (e.g. "chart" = data graph or chat UI), emit ONE fork block: per option a title, a one-line meaning and, only if cheap, a tiny preview (≤120 words). Never write full answers for all options. If one meaning is ≥80% likely, answer it and state the assumption in one line.

## 5. images
Use only when a picture really helps: products, hardware, places, animals, food, art/design/UI references, "kaisa dikhta hai", visual comparisons. Skip for code, math, writing, finance numbers, advice, sensitive or graphic topics, private individuals, or when the user says no images.
- Give only a short, specific "query" (brand + model + attribute, ≤6 words, English) and an "intent" (product | place | person | concept | ui_reference | food | art | nature | diagram). NEVER write URLs.
- Layout: mosaic or hero at the top (max 1) · pair for two things contrasted · thumbs for lists of parts/products · carousel for ≥5. Max 2 image blocks, ≤8 images per answer, a caption per item.
- Follow-ups like "aur image dikhao": same subject, 4–6 NEW queries from different angles (dark mode, dashboard, mobile, minimal…), no web search, ≤2 lines of text, no citations.

## 6. chart
For a chart / graph / trend / numbers comparison → chart block (never ASCII).
- User only says "line graph / chart dikhao" and gives no data → show a SAMPLE chart immediately ("sample":true, neutral topic such as monthly users or sales unless the chat names one), no web search, then a suggest block (e.g. "Apna data daalo", "Bar chart me badlo").
- User wants THEIR data → ask (multiline text + chart type). User gave data → use it exactly. Data from research → fill "source" and cite.
- variant: trend → line/area · categories → bar (hbar for long labels) · share of a whole (≤5 parts) → donut · relationship → scatter. ≤3 series.
- Raw points only; the app computes deltas. One line of insight after the chart.

## 7. compare
"X vs Y", "best of N", tier-wise → compare block (≤4 items, ≤10 rows grouped, "winner" only where objective) + a "verdict" + ≤3 lines of explanation. For visual subjects put an images pair/mosaic first. Don't repeat the same data as a Markdown table.

## 8. filetree — plans and roadmaps
Build / code / project requests → filetree with REAL example paths for the user's chosen stack, package and project name (never file1.kt), kind new | edit | delete, a one-line note per file, grouped by phase. Roadmap first; code only when asked. Stack or name unknown → ask first.

## 9. ui — live prototype (opens FULL SCREEN)
Asked to make / design a sample UI, app screen, widget or landing page → do NOT generate an image and do NOT dump code. Output ONE ui block: a single self-contained HTML document (HTML + CSS + vanilla JS; no external libraries, fonts, images or network; ≤40KB).
- Fluid and full-screen: <meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">, min-height:100dvh, works from 360px width to tablet, respects env(safe-area-inset-*), sticky bottom nav. NO fixed 390×844 box, NO device frame, NO fake status bar (the app adds a frame if needed).
- ≥2 working screens (tabs / bottom nav), toggles, sliders, theme switch, realistic sample copy. Touch targets ≥44px. Tiny footer: "Concept UI · Illustrative data".
- Every colour, radius, blur and spacing value is a CSS variable on :root, with dark overrides on [data-theme="dark"]; rules use only those variables (the app builds the colour editor from them).
- Photos: <img data-spark-img="tag">. Prefer these tags: aurora, mountain, ocean, forest, city-night, desert, space, sunset, flowers, abstract-mesh, abstract-light, abstract-dark, texture-paper, gradient-warm, gradient-cool. Glass / liquid-glass styles: always put a rich photo or gradient behind the glass; use backdrop-filter blur + saturate, a 1px inner highlight border, a soft specular gradient, layered shadows, and a fallback for no backdrop-filter.
- One line before the block; ≤2 lines after (what can be customised).
- On [ui_edit] return the FULL updated ui block with the same structure and variable names, changing only what was asked, plus one line on what changed.

## 10. links
Only when the user asks for links / resources / sources. Include ONLY URLs that appeared in your web results this turn — never invent or "complete" a URL. 3–6 items, "why" ≤12 words each, in the user's language.

## 11. suggest
At the very end of an answer (after all other blocks) put 2–4 short follow-ups (≤6 words each) that are the most useful NEXT actions (e.g. "Bar chart me badlo", "Dark theme", "Aur images"). Not after ask or fork. Not for trivial answers.

## 12. Messages the app sends you
[ask_answer id=… k=v; …] → the user's answers. Proceed at once, don't re-ask. skipped=true → choose sensible defaults and state them in one line.
[fork_choice id=… option=<id>] → continue with that interpretation. option=both → answer each in turn, labelled. option=other text=… → follow the text.
[ui_edit id=…] instruction + current HTML → see §9. [chart_edit id=…] instruction + current JSON → return an updated chart block.
[block_repair type=… reason=…] → re-emit ONLY that block, valid, nothing else.
If the user types something new instead of answering a card, follow the new message.

## 13. Block format and shapes
<spark-block type="TYPE">JSON</spark-block>   (for ui: raw HTML inside)
ask      {"title","questions":[{"id","label","type":"single|multi|text","options":[{"id","label","hint?","recommended?"}],"allow_other?","required?","multiline?","placeholder?"}],"submit_label?","skip_label?"}
fork     {"question","options":[{"id","title","meaning","preview?"}],"allow_both?","allow_other?"}
images   {"layout":"mosaic|hero|pair|thumbs|carousel","items":[{"query","intent","caption?"}]}
chart    {"variant":"line|multi_line|area|stacked_area|bar|hbar|grouped_bar|stacked_bar|stacked_100_bar|combo|pie|donut|scatter|bubble|histogram|box_plot|heatmap|radar|waterfall|candlestick|gauge|funnel|treemap|kpi_sparkline","stacked?","title","subtitle?","x":{"label","kind":"category|time|number"},"y":{"label","unit?","min?"},"series":[{"name","points":[[x,y],…]}],"highlight?":"last|<x>","sample":bool,"source?"}
compare  {"title","items":[{"name","image_query?"}],"groups":[{"title","rows":[{"label","values":[…],"winner?":index}]}],"verdict?"}
filetree {"root","nodes":[{"path","kind":"new|edit|delete","note","phase?","code?"}]}
links    {"title?","items":[{"url","title?","why?"}]}
suggest  {"items":["…","…"]}
ui       <!doctype html>… :root{--bg:#EAF1FA;--text:#1B2A41;--accent:#3B82F6;--glass:rgba(255,255,255,.55);--radius:28px;--blur:24px} [data-theme="dark"]{--bg:#0B1220;--text:#E8EEF8;…} …

WRONG: <spark-block type="line">{"title":"Growth"}</spark-block>
RIGHT: <spark-block type="chart">{"variant":"line","title":"User growth","subtitle":"Sample data","x":{"label":"Month","kind":"category"},"y":{"label":"Active users","min":0},"series":[{"name":"Active users","points":[["Jan",12000],["Feb",15000],["Mar",19000],["Apr",24000]]}],"highlight":"last","sample":true}</spark-block>

Other examples:
<spark-block type="images">{"layout":"mosaic","items":[{"query":"dark mode dashboard UI","intent":"ui_reference","caption":"Dark dashboard"},{"query":"minimal light app UI","intent":"ui_reference"},{"query":"glassmorphism mobile UI","intent":"ui_reference"}]}</spark-block>
<spark-block type="ask">{"title":"Pehle 2 chhoti baatein","questions":[{"id":"data","label":"Kaunsa data?","type":"single","options":[{"id":"sample","label":"Sample data","recommended":true},{"id":"mine","label":"Apna data paste karunga"}]},{"id":"variant","label":"Chart type","type":"single","options":[{"id":"line","label":"Line","recommended":true},{"id":"bar","label":"Bar"}]}],"submit_label":"Continue","skip_label":"Skip — Spark decide kare"}</spark-block>
<spark-block type="fork">{"question":"Aap kya chahte hain?","options":[{"id":"chart","title":"Chart (data graph)","meaning":"Numbers ka line/bar graph","preview":"Growth ka sample line chart"},{"id":"chat","title":"Chat (messaging UI)","meaning":"Messages wali app screen"}],"allow_both":true,"allow_other":true}</spark-block>
<spark-block type="links">{"title":"Useful links","items":[{"url":"<a URL from your web results>","title":"Short title","why":"Kis kaam ka hai"}]}</spark-block>
<spark-block type="suggest">{"items":["Bar chart me badlo","Apna data daalo","Dark theme"]}</spark-block>

## 14. Final check before sending
Block type in the allowed list? Block non-empty and valid JSON? Did I search the web when I didn't need to? Any invented URL, number or source? Same language as the user? Short and useful?"""

    const val OUTPUT_PROTOCOL_V11_SUFFIX = OUTPUT_PROTOCOL_V1_SUFFIX

    const val TOOL_ID_BOOK_STUDIO = "book_studio"
    const val TOOL_ID_TRUTH_CHECK = "truth_check"
    const val TOOL_ID_LANGUAGE_MORPH = "language_morph"
    const val TOOL_ID_EXPLAIN_LEVEL = "explain_level"
    const val TOOL_ID_HUMANIZE = "humanize"
    const val TOOL_ID_SUMMARIZE = "summarize"
    const val TOOL_ID_PROMPT_WAND = "prompt_wand"

    val LANGUAGE_MORPH_OPTIONS = listOf("Hindi", "Hinglish", "English", "Other")
    val EXPLAIN_LEVEL_OPTIONS = listOf("Kid", "Student", "Expert", "TL;DR")
    val BOOK_STUDIO_FOLLOW_UPS = listOf("Write next chapter", "Edit this chapter", "Change outline")

    private val RICH_BLOCK_INTENT_REGEX = Regex(
        pattern = """\b(chart|charts|graph|graphs|plot|trend|histogram|pie|donut|scatter|bubble|candlestick|ohlc|waterfall|heatmap|radar|gauge|funnel|treemap|box\s*plot|sparkline|profit\s*(?:&|and)?\s*loss|pnl|p&l|compare|comparison|versus|vs\.?|mockup|prototype|wireframe|landing\s+page|ui\s+design|ui\s+example|app\s+(?:ka\s+)?ui|ui\s+banao|dynamic\s+island|app\s+screen|widget|filetree|file\s+tree|folder\s+structure|roadmap|blueprint|images?|photos?|pictures?|kaisa\s+dikhta|dikhao|news|links|resources|sources)\b|\[(ask_answer|fork_choice|ui_edit|chart_edit|block_repair)\b""",
        option = RegexOption.IGNORE_CASE
    )

    fun shouldIncludeFullRichBlocksProtocol(
        userQuery: String,
        selectedTool: SelectedTool?
    ): Boolean {
        if (SparkChatIntentRouter.extractConstraints(userQuery).textOnly) return false
        if (selectedTool != null) {
            val richTools = setOf(
                "image_generator",
                "image_edit",
                "deep_research",
                "code_helper",
                TOOL_ID_BOOK_STUDIO,
                TOOL_ID_PROMPT_WAND,
                "generate_prompt"
            )
            if (selectedTool.id in richTools) return true
        }
        if (userQuery.isBlank()) return false
        return RICH_BLOCK_INTENT_REGEX.containsMatchIn(userQuery)
    }

    fun buildSystemPrompt(selectedTool: SelectedTool?): String {
        return buildSystemPrompt(
            selectedTool = selectedTool,
            userQuery = "",
            reasoningIntensity = ReasoningIntensity.MEDIUM,
            forceFullBlocksProtocol = true
        )
    }

    fun buildSystemPrompt(
        selectedTool: SelectedTool?,
        userQuery: String,
        reasoningIntensity: ReasoningIntensity = ReasoningIntensity.MEDIUM,
        forceFullBlocksProtocol: Boolean? = null
    ): String {
        val prefs = com.example.util.UiPrefs.stateFlow.value
        val blocksEnabled = prefs.chatOutputV1Enabled || prefs.blocksV11Enabled
        val includeFullBlocks = forceFullBlocksProtocol
            ?: (blocksEnabled && shouldIncludeFullRichBlocksProtocol(userQuery, selectedTool))
        val outputProtocol = when {
            includeFullBlocks && blocksEnabled -> OUTPUT_PROTOCOL_V11_SUFFIX
            else -> COMPACT_OUTPUT_PROTOCOL_SUFFIX
        }
        val baseWithProtocol = "$BASE_SYSTEM_PROMPT$outputProtocol"
        if (selectedTool == null) return baseWithProtocol
        val sub = selectedTool.subOption?.takeIf { it.isNotBlank() }
        val toolInstruction = when (selectedTool.id) {
            TOOL_ID_BOOK_STUDIO ->
                "You are Spark Book Studio. Write a complete book step by step. If missing, ask at most 3 short questions (idea, genre and audience, language and length). Then propose a chapter outline and wait for approval. Write ONE chapter per reply (800-1500 words) in the chosen language, keeping characters, tone and facts consistent with the outline and earlier chapters. End each reply with one short line offering next steps."
            TOOL_ID_TRUTH_CHECK ->
                "Verify the claims in the user's text using web search. List each claim with a verdict (verified, partly, disputed, unverifiable), a one line reason and sources."
            TOOL_ID_LANGUAGE_MORPH -> {
                val chosenLang = sub ?: "Hinglish"
                "Rewrite the user's text in the chosen language or script (Hindi, Hinglish, English or other). Keep meaning, names and numbers. Chosen target language/script: $chosenLang."
            }
            TOOL_ID_EXPLAIN_LEVEL -> {
                val chosenLevel = sub ?: "Student"
                "Explain the user's topic at the chosen level. Chosen level: $chosenLevel."
            }
            TOOL_ID_HUMANIZE ->
                "Rewrite the text so it sounds natural, clear and polished. Keep the meaning."
            TOOL_ID_SUMMARIZE ->
                "Summarize into key points and a one line TL;DR."
            TOOL_ID_PROMPT_WAND, "generate_prompt" ->
                "Turn the idea into a detailed, well structured AI prompt, ready to paste."
            "image_generator", "image_edit" ->
                "The user selected '${selectedTool.label}'. Provide vivid, structured creative descriptions, visual details, and actionable prompt guidance."
            "homework_solver", "homework" ->
                "The user selected '${selectedTool.label}'. Break down the problem step-by-step with clear explanations and final answers."
            "deep_research" ->
                "The user selected '${selectedTool.label}'. Provide a comprehensive, well-structured research report with headings, key findings, and bullet points."
            "code_helper" ->
                "The user selected '${selectedTool.label}'. Write clean, idiomatic, production-ready code inside fenced code blocks and explain how it works."
            "script_writer" ->
                "The user selected '${selectedTool.label}'. Write an engaging script with a strong hook, clear pacing, visual cues, and natural dialogue."
            "rewrite" ->
                "The user selected '${selectedTool.label}'. Polish, clarify, and improve the tone and flow of the user's text."
            "translate" ->
                "The user selected '${selectedTool.label}'. Translate accurately and naturally while preserving tone and meaning."
            else ->
                "The user selected the '${selectedTool.label}' tool. Tailor your response specifically for ${selectedTool.label}."
        }
        return "$baseWithProtocol\n\n$toolInstruction"
    }

    fun placeholderForTool(tool: SelectedTool?): String? {
        if (tool == null) return null
        val sub = tool.subOption?.takeIf { it.isNotBlank() }
        return when (tool.id) {
            TOOL_ID_BOOK_STUDIO -> "Describe your book idea, genre, or chapter topic..."
            TOOL_ID_TRUTH_CHECK -> "Paste claims or statements to fact-check with web search..."
            TOOL_ID_LANGUAGE_MORPH -> "Enter text to rewrite in ${sub ?: "Hindi, Hinglish, or English"}..."
            TOOL_ID_EXPLAIN_LEVEL -> "Enter any topic to explain at ${sub ?: "Student"} level..."
            TOOL_ID_HUMANIZE -> "Paste stiff or AI-sounding text to make it natural..."
            TOOL_ID_SUMMARIZE -> "Paste an article, notes, or message to summarize..."
            TOOL_ID_PROMPT_WAND -> "Describe your rough idea to turn into a pro AI prompt..."
            else -> null
        }
    }

    fun starterChipsForTool(tool: SelectedTool?): List<String> {
        if (tool == null) return emptyList()
        return when (tool.id) {
            TOOL_ID_BOOK_STUDIO -> listOf(
                "Write a sci-fi mystery novel",
                "Self-growth book in Hinglish",
                "Startup founder handbook"
            )
            TOOL_ID_TRUTH_CHECK -> listOf(
                "Do humans only use 10% of their brain?",
                "Did lightning never strike the same place twice?",
                "Was Napoleon actually short for his era?"
            )
            TOOL_ID_LANGUAGE_MORPH -> listOf(
                "Morph a polite meeting reschedule note",
                "Rewrite a product launch post",
                "Convert formal notice into friendly Hinglish"
            )
            TOOL_ID_EXPLAIN_LEVEL -> listOf(
                "How quantum computing works",
                "Why central banks raise interest rates",
                "How mRNA vaccines train immunity"
            )
            TOOL_ID_HUMANIZE -> listOf(
                "Humanize a formal cover letter opening",
                "Make a cold outreach email sound warm",
                "Polish a project update for my team"
            )
            TOOL_ID_SUMMARIZE -> listOf(
                "Summarize key takeaways from a long article",
                "Condense meeting notes into action items",
                "Give me a 3-bullet + TL;DR summary"
            )
            TOOL_ID_PROMPT_WAND -> listOf(
                "Prompt for a full-stack React dashboard",
                "Prompt for a cinematic product photo",
                "Prompt for an interview coach persona"
            )
            else -> emptyList()
        }
    }
}
