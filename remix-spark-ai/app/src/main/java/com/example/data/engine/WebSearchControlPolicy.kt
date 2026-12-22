package com.example.data.engine

import com.example.data.gemini.GeminiConstants
import com.example.ui.screens.main.SelectedTool

/**
 * Per-message Web Search control cleanly separated from global settings,
 * Deep Think / Think Harder mode, and Research intensity.
 */
enum class PerMessageWebOverride(
    val storageKey: String,
    val label: String
) {
    AUTO("auto", "Auto"),
    FORCE_ON("force_on", "Web ON"),
    FORCE_OFF("force_off", "Web OFF")
}

data class WebSearchPolicyInput(
    val globalWebSearchEnabled: Boolean,
    val perMessageOverride: PerMessageWebOverride = PerMessageWebOverride.AUTO,
    val deepThinkEnabled: Boolean = false,
    val explicitResearchTier: ResearchDepthTier? = null,
    val selectedTool: SelectedTool? = null,
    val userQuery: String,
    val detectedIntent: RequestIntent,
    val parentalWebAllowed: Boolean = true
)

data class WebSearchPolicyDecision(
    val allowExternalWeb: Boolean,
    val shouldExecuteSearch: Boolean,
    val effectiveDepthTier: ResearchDepthTier?,
    val offlineLimitationNotice: String?,
    val reason: String
)

/**
 * Deterministic policy engine governing when external web requests are allowed and triggered.
 *
 * Guarantees:
 * 1. Global Web Search OFF + AUTO override (and no explicit web-only tool) -> ZERO external web requests.
 * 2. Per-message FORCE_OFF -> ZERO external web requests.
 * 3. Deep Think / Think Harder NEVER auto-enables web search.
 * 4. Simple greetings and pure math NEVER trigger web search even when Web Search is ON.
 * 5. When Web Search is OFF and the user asks for live news/prices/current facts, returns a clear
 *    limitation notice instead of fabricating real-time facts.
 */
object WebSearchControlPolicy {

    private val GREETING_ONLY_REGEX = Regex(
        "(?i)^\\s*(hi+|hello+|hey+|hii+|heyy+|yo+|sup|namaste|hola|bonjour|" +
            "good\\s+morning|good\\s+afternoon|good\\s+evening|good\\s+night|" +
            "how\\s+are\\s+you|what'?s\\s+up|thanks|thank\\s+you|thx|ok|okay|cool|great|bye|goodbye)\\s*[!?.]*\\s*$"
    )

    private val PURE_MATH_OR_ARITHMETIC_REGEX = Regex(
        "(?i)^\\s*(?:(?:what\\s+is|whats|calculate|compute|solve|evaluate|find)\\s+)?" +
            "(?:[0-9]+(?:\\.[0-9]+)?\\s*(?:%|percent\\s+of)?\\s*[+\\-*/^x×÷]\\s*[0-9]+(?:\\.[0-9]+)?(?:\\s*[+\\-*/^x×÷()]\\s*[0-9.]+)*|" +
            "[0-9]+(?:\\.[0-9]+)?\\s*%\\s+of\\s+[0-9]+(?:\\.[0-9]+)?|" +
            "[0-9+\\-*/^()%.,=\\s]+)\\s*[?=.!]*\\s*$"
    )

    private val LIVE_OR_TEMPORAL_QUERY_REGEX = Regex(
        "(?i)\\b(today|tonight|yesterday|right\\s+now|currently|live\\s+score|breaking\\s+news|" +
            "latest\\s+news|today'?s\\s+news|tech\\s+news|stock\\s+price|share\\s+price|bitcoin\\s+price|" +
            "gold\\s+price|weather\\s+in|forecast\\s+in|current\\s+price|exchange\\s+rate|headlines)\\b"
    )

    fun isSimpleGreetingOrMath(query: String): Boolean {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return true
        if (IntentDetectionService.extractUrlsFromText(trimmed).isNotEmpty()) return false
        if (GREETING_ONLY_REGEX.matches(trimmed)) return true
        val hasDigits = trimmed.any { it.isDigit() }
        if (hasDigits && PURE_MATH_OR_ARITHMETIC_REGEX.matches(trimmed)) {
            // Ensure no temporal/live market markers are mixed in
            if (!LIVE_OR_TEMPORAL_QUERY_REGEX.containsMatchIn(trimmed)) {
                return true
            }
        }
        return false
    }

    fun needsLiveInformation(query: String, intent: RequestIntent): Boolean {
        if (intent in setOf(
                RequestIntent.LIVE_NEWS,
                RequestIntent.ONLINE_PRICE_RESEARCH,
                RequestIntent.PRODUCT_RESEARCH,
                RequestIntent.WEB_SEARCH
            )
        ) {
            return true
        }
        return LIVE_OR_TEMPORAL_QUERY_REGEX.containsMatchIn(query) ||
            IntentDetectionService.extractUrlsFromText(query).isNotEmpty()
    }

    fun resolve(input: WebSearchPolicyInput): WebSearchPolicyDecision {
        val query = input.userQuery.trim()
        val toolRequiresWeb = input.selectedTool?.id == GeminiConstants.TOOL_ID_TRUTH_CHECK ||
            input.selectedTool?.id == "deep_research"

        // 0. Parental controls override everything
        if (!input.parentalWebAllowed) {
            return WebSearchPolicyDecision(
                allowExternalWeb = false,
                shouldExecuteSearch = false,
                effectiveDepthTier = null,
                offlineLimitationNotice = buildOfflineNoticeIfNeeded(query, input.detectedIntent, restricted = true),
                reason = "Blocked by parental web controls"
            )
        }

        // 1. Simple greetings & pure math NEVER trigger external web requests, even if Web Search is ON
        if (!toolRequiresWeb && isSimpleGreetingOrMath(query)) {
            val allowWebForContext = when (input.perMessageOverride) {
                PerMessageWebOverride.FORCE_OFF -> false
                PerMessageWebOverride.FORCE_ON -> true
                PerMessageWebOverride.AUTO -> input.globalWebSearchEnabled
            }
            return WebSearchPolicyDecision(
                allowExternalWeb = allowWebForContext,
                shouldExecuteSearch = false,
                effectiveDepthTier = null,
                offlineLimitationNotice = null,
                reason = "Simple greeting or pure arithmetic — answered directly without web search"
            )
        }

        // 2. Resolve whether external web access is allowed
        // Note: input.deepThinkEnabled intentionally has ZERO effect on allowExternalWeb!
        val allowExternalWeb = when {
            input.perMessageOverride == PerMessageWebOverride.FORCE_OFF && !toolRequiresWeb -> false
            input.perMessageOverride == PerMessageWebOverride.FORCE_ON -> true
            toolRequiresWeb -> true
            else -> input.globalWebSearchEnabled
        }

        if (!allowExternalWeb) {
            return WebSearchPolicyDecision(
                allowExternalWeb = false,
                shouldExecuteSearch = false,
                effectiveDepthTier = null,
                offlineLimitationNotice = buildOfflineNoticeIfNeeded(query, input.detectedIntent, restricted = false),
                reason = if (input.deepThinkEnabled) {
                    "Web search is OFF (Deep Think runs offline without web calls)"
                } else {
                    "Web search is OFF"
                }
            )
        }

        // 3. Web access is allowed — decide if this prompt actually needs external web search
        val shouldExecute = when {
            toolRequiresWeb -> true
            input.perMessageOverride == PerMessageWebOverride.FORCE_ON -> {
                !IntentDetectionService.isChartOrUiMockupRequest(query) &&
                    !IntentDetectionService.isImageFollowUpRequest(query)
            }
            else -> {
                needsLiveInformation(query, input.detectedIntent) ||
                    IntentDetectionService.hasWebOrUrlSignal(query)
            }
        }

        val depthTier = if (shouldExecute) {
            input.explicitResearchTier ?: AdaptiveResearchPlanner.plan(
                userQuery = query,
                intent = input.detectedIntent,
                explicitDepthOverride = if (input.selectedTool?.id == "deep_research") ResearchDepthTier.DEEP else null
            ).depthTier
        } else {
            null
        }

        return WebSearchPolicyDecision(
            allowExternalWeb = true,
            shouldExecuteSearch = shouldExecute,
            effectiveDepthTier = depthTier,
            offlineLimitationNotice = null,
            reason = if (shouldExecute) {
                "Web search enabled (${depthTier?.displayLabel ?: "Standard research"})"
            } else {
                "Web search allowed, but prompt is answerable cleanly without external search"
            }
        )
    }

    private fun buildOfflineNoticeIfNeeded(
        query: String,
        intent: RequestIntent,
        restricted: Boolean
    ): String? {
        if (!needsLiveInformation(query, intent)) return null
        return if (restricted) {
            "WEB ACCESS RESTRICTED: Live web browsing is restricted by Parental Controls. " +
                "Do NOT fabricate live news, real-time prices, or web citations. Clearly state that live web access is disabled."
        } else {
            "WEB SEARCH IS OFF: The user has Web Search turned OFF for this request. " +
                "Do NOT claim you searched the web, do NOT fabricate live news/prices/scores or URLs. " +
                "Answer using general knowledge where helpful and clearly note that live web search is turned off so current real-time data could not be verified."
        }
    }
}
