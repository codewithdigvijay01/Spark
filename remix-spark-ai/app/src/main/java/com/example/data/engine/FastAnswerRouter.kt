package com.example.data.engine

import com.example.data.gemini.ResolvedInlineAttachment
import com.example.data.gemini.ReasoningIntensity
import com.example.ui.screens.main.SelectedTool
import java.util.Locale

/**
 * Step 12: Fast Answers router.
 *
 * Routes simple general-knowledge queries to the fast Gemini model (`SPARK_CORE`) without
 * memory, persona, or plugin overhead so answers start streaming almost instantaneously.
 * Complex, personal, owner-identity, memory, space-search, tool, attachment, deep-research,
 * or live web queries always stay on the normal full path.
 */
object FastAnswerRouter {

    private val personalOrIdentitySignals = listOf(
        "my name", "who am i", "how old am i", "my age", "my nickname",
        "remember", "memory", "my chat", "we discuss", "we talk", "my space",
        "my file", "my note", "my email", "my gmail", "my calendar", "my schedule",
        "my drive", "my project", "call ", "turn on", "turn off", "open ",
        "मेरा नाम", "मेरी उम्र", "मैं कितने साल", "मेरी मेमोरी", "हमने क्या चर्चा",
        "मेरे ईमेल", "मेरा कैलेंडर", "मेरा शेड्यूल"
    )

    private val complexSignals = listOf(
        "write a complete", "full app", "architecture", "debug", "refactor",
        "step by step proof", "prove that", "compare ", "analyze ", "analyse ",
        "research", "deep dive", "comprehensive", "essay", "report", "strategy",
        "schedule ", "remind me", "send email", "draft email", "create event",
        "today's news", "latest price", "current score", "live weather", "stock price"
    )

    fun shouldUseFastPath(
        fastAnswersEnabled: Boolean,
        userQuery: String,
        attachments: List<ResolvedInlineAttachment>,
        selectedTool: SelectedTool?,
        explicitWebSearch: Boolean,
        deepResearchEnabled: Boolean,
        shouldWebSearch: Boolean,
        reasoningIntensity: ReasoningIntensity,
        historyTurnCount: Int
    ): Boolean {
        if (!fastAnswersEnabled) return false
        if (attachments.isNotEmpty()) return false
        if (selectedTool != null) return false
        if (explicitWebSearch || deepResearchEnabled || shouldWebSearch) return false
        if (reasoningIntensity == ReasoningIntensity.HIGH) return false

        val trimmed = userQuery.trim()
        if (trimmed.length < 3 || trimmed.length > 140) return false
        if (trimmed.contains("\n") || trimmed.contains("```")) return false

        val lower = trimmed.lowercase(Locale.US)
        if (personalOrIdentitySignals.any { lower.contains(it) }) return false
        if (complexSignals.any { lower.contains(it) }) return false
        if (com.example.data.space.SpaceSearchEngine.shouldInvokeSpaceSearchTool(trimmed)) return false

        val words = trimmed.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.size > 22) return false

        // General-knowledge factual questions, definitions, quick translations, simple math, trivia
        val quickFactStarters = listOf(
            "what is ", "what's ", "whats ", "who is ", "who was ", "when was ",
            "where is ", "capital of", "define ", "meaning of", "translate ",
            "how many ", "how much is ", "convert ", "formula for ", "unit of ",
            "why is ", "why does ", "when did ", "which country", "which planet",
            "क्या है", "कौन है", "राजधानी", "अर्थ क्या", "अनुवाद"
        )
        if (quickFactStarters.any { lower.startsWith(it) || lower.contains(it) }) {
            return true
        }

        // Pure arithmetic expression (e.g. "24 * 17", "15% of 480")
        if (Regex("^[0-9\\s+\\-*/().%^=]+$").matches(trimmed)) {
            return true
        }

        // Very short single-turn general question ending with '?'
        return historyTurnCount <= 4 && words.size <= 10 && trimmed.endsWith("?")
    }
}
