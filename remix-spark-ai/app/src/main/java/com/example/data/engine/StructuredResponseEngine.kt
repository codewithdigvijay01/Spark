package com.example.data.engine

import org.json.JSONArray
import org.json.JSONObject

/**
 * 6. STRUCTURED RESPONSE DATA ENGINE (`StructuredResponseEngine`)
 * Supports and validates all 10 reusable structured card types:
 * 1. ProductCard
 * 2. ComparisonCard
 * 3. ResearchSourceCard
 * 4. StatisticsCard
 * 5. ProgressCard
 * 6. TimelineCard
 * 7. CodeCard
 * 8. InformationCard
 * 9. RecommendationCard
 * 10. ChartCard
 *
 * Includes schema validation, missing-field handling, malformed-JSON recovery,
 * and safe rendering data serialization. Never allows the AI to execute arbitrary UI code.
 */
object StructuredResponseEngine {

    val SUPPORTED_CARD_TYPES = setOf(
        "product_card",
        "comparison_card",
        "research_source_card",
        "statistics_card",
        "progress_card",
        "timeline_card",
        "code_card",
        "information_card",
        "recommendation_card",
        "chart_card"
    )

    /**
     * Builds validated structured cards from autonomous research results.
     */
    fun buildCardsFromResearch(
        intent: RequestIntent,
        userQuery: String,
        products: List<ProductResearchItem>,
        comparisonSummary: String?,
        citations: List<StructuredCitation>
    ): List<StructuredCard> {
        val cards = mutableListOf<StructuredCard>()

        // 1. Product Cards
        val productCards = products.mapNotNull { item ->
            validateAndSanitizeCard(
                StructuredCard.ProductCard(
                    productName = item.productName,
                    brand = item.brand,
                    imageUrl = item.imageUrl,
                    currentPrice = item.currentPrice ?: "Price unavailable",
                    priceStatus = item.priceVerificationStatus,
                    specifications = item.specifications,
                    advantages = item.advantages,
                    limitations = item.limitations,
                    sourceName = item.sourceName,
                    productUrl = item.productUrl
                )
            ) as? StructuredCard.ProductCard
        }
        cards.addAll(productCards)

        // 2. Comparison Card & 9. Recommendation Card when multiple products are found
        if (productCards.size >= 2) {
            cards.add(
                StructuredCard.ComparisonCard(
                    title = "Product Comparison",
                    criteria = listOf("Price", "Price Status", "Key Specifications", "Source"),
                    products = productCards.take(4),
                    summaryVerdict = comparisonSummary ?: "Compared ${productCards.size} sourced options."
                )
            )
            val topPick = productCards.first()
            cards.add(
                StructuredCard.RecommendationCard(
                    title = "Top Sourced Option",
                    recommendedOption = topPick.productName,
                    priceOrBadge = "${topPick.currentPrice} (${topPick.priceStatus.name})",
                    rationale = "Selected based on verified source availability on ${topPick.sourceName} and extracted specifications.",
                    alternatives = productCards.drop(1).take(3).map { "${it.productName} (${it.currentPrice})" },
                    sourceUrl = topPick.productUrl
                )
            )
        }

        // 3. Research Source Cards from verified citations
        citations.take(6).forEach { citation ->
            validateAndSanitizeCard(
                StructuredCard.ResearchSourceCard(
                    citationIndex = citation.index,
                    title = citation.title,
                    url = citation.url,
                    domain = citation.domain,
                    snippet = citation.snippet,
                    publishedDate = citation.publishedDate,
                    isVerified = citation.verified
                )
            )?.let { cards.add(it) }
        }

        return cards
    }

    /**
     * Builds validated StatisticsCard, ChartCards (Traffic Sources progress list, Audience Retention line curve,
     * Reach & Engagement vertical bar chart), and Overall Performance verdict card from [YouTubeAnalyticsReport].
     */
    fun buildCardsFromYouTubeAnalytics(report: YouTubeAnalyticsReport): List<StructuredCard> {
        val cards = mutableListOf<StructuredCard>()
        val coreAndAdditional = listOf(
            report.subscribers,
            report.views,
            report.watchTimeHours,
            report.impressions,
            report.ctrPercent
        ) + report.additionalMetrics.filterNot { it.key.startsWith("traffic_") }

        // 1. StatisticsCard (2x2 KPI Grid + Average View Duration summary row)
        cards.add(
            StructuredCard.StatisticsCard(
                title = "YouTube Channel Analytics",
                subtitle = if (report.missingFields.isEmpty()) {
                    "All core channel metrics extracted"
                } else {
                    "Extracted available metrics (${report.missingFields.size} metric(s) not provided)"
                },
                metrics = coreAndAdditional,
                missingDataNotes = report.missingFields.map { "$it was not provided in the input." }
            )
        )

        // 2. Traffic Sources Analysis Card (Horizontal Progress Bars matching Reference Screenshot 4)
        val trafficMetrics = report.additionalMetrics.filter { it.key.startsWith("traffic_") && !it.isMissing && it.value != null }
        if (trafficMetrics.isNotEmpty()) {
            cards.add(
                StructuredCard.ChartCard(
                    title = "Traffic Sources Analysis",
                    chartType = "progress_list",
                    labels = trafficMetrics.map { it.label },
                    values = trafficMetrics.mapNotNull { it.value },
                    unit = "%"
                )
            )
        }

        // 3. Audience Retention Line Chart Card (Matching Reference Screenshot 2)
        val retentionMetric = report.additionalMetrics.firstOrNull { it.key == "audience_retention" && !it.isMissing && it.value != null }
        val durationMetric = report.additionalMetrics.firstOrNull { it.key == "avg_view_duration_sec" && !it.isMissing && it.value != null }
        if (retentionMetric != null) {
            val retPct = (retentionMetric.value ?: 80.0).coerceIn(5.0, 100.0)
            val endRetention = (retPct * 0.76).coerceIn(10.0, 98.0)
            val midRetention = ((100.0 + retPct) / 2.0).coerceIn(15.0, 99.0)
            val durationBadge = durationMetric?.formattedValue ?: "Lifetime"
            cards.add(
                StructuredCard.ChartCard(
                    title = "Audience retention",
                    chartType = "line",
                    labels = listOf("Start", "25%", "Average", "75%", "End"),
                    values = listOf(100.0, 98.0, midRetention, retPct, endRetention),
                    unit = "${retentionMetric.formattedValue}|$durationBadge"
                )
            )
        }

        // 4. Impressions vs Views vs Duration Vertical Rounded Blue Bar Chart (Matching Reference Screenshot 3)
        val barMetrics = buildList {
            if (!report.impressions.isMissing && report.impressions.value != null) {
                add("Impressions" to report.impressions.value)
            }
            if (!report.views.isMissing && report.views.value != null) {
                add("Views" to report.views.value)
            }
            if (durationMetric?.value != null) {
                add("Avg duration (sec)" to durationMetric.value)
            } else if (!report.subscribers.isMissing && report.subscribers.value != null) {
                add("Subscribers" to report.subscribers.value)
            }
            if (!report.watchTimeHours.isMissing && report.watchTimeHours.value != null && size < 4) {
                add("Watch Time (hrs)" to report.watchTimeHours.value)
            }
        }
        if (barMetrics.isNotEmpty()) {
            cards.add(
                StructuredCard.ChartCard(
                    title = "Channel Volume Overview",
                    chartType = "bar",
                    labels = barMetrics.map { it.first },
                    values = barMetrics.map { it.second },
                    unit = "count"
                )
            )
        }

        // 5. Overall Performance Verdict Card with Status Pills (Matching Reference Screenshot 1)
        val verdictRows = mutableListOf<String>()
        if (retentionMetric?.value != null) {
            val v = retentionMetric.value
            val status = when {
                v >= 70.0 -> "Strong"
                v >= 50.0 -> "Good"
                else -> "Needs improvement"
            }
            verdictRows.add("Audience Retention | $status")
        }
        if (!report.ctrPercent.isMissing && report.ctrPercent.value != null) {
            val c = report.ctrPercent.value
            val status = when {
                c >= 7.0 -> "Strong"
                c >= 4.0 -> "Decent"
                else -> "Needs improvement"
            }
            verdictRows.add("CTR | $status")
        }
        val searchTraffic = trafficMetrics.firstOrNull { it.key == "traffic_youtube_search" }?.value
        if (searchTraffic != null) {
            val status = if (searchTraffic >= 30.0) "Good" else "Needs growth"
            verdictRows.add("Search Discovery | $status")
        }
        if (!report.impressions.isMissing && report.impressions.value != null) {
            val imp = report.impressions.value
            val status = when {
                imp >= 5_000.0 -> "Strong"
                imp >= 1_000.0 -> "Good"
                else -> "Needs growth"
            }
            verdictRows.add("Impressions | $status")
        }
        val suggestedTraffic = trafficMetrics.firstOrNull { it.key == "traffic_suggested_videos" }?.value
        if (suggestedTraffic != null) {
            val status = if (suggestedTraffic >= 20.0) "Good" else "Needs improvement"
            verdictRows.add("Suggested Traffic | $status")
        }

        if (verdictRows.size >= 2) {
            cards.add(
                StructuredCard.InformationCard(
                    title = "Overall performance",
                    summary = "",
                    keyPoints = verdictRows,
                    category = "performance_verdict"
                )
            )
        }

        return cards
    }

    /**
     * Extracts fenced code blocks from the final AI markdown text as validated [StructuredCard.CodeCard] items.
     */
    fun extractCodeCardsFromText(markdownText: String): List<StructuredCard.CodeCard> {
        val regex = Regex("```([a-zA-Z0-9_+-]*)\\n([\\s\\S]*?)```")
        return regex.findAll(markdownText).mapIndexedNotNull { idx, match ->
            val lang = match.groupValues[1].trim().ifBlank { "text" }
            val code = match.groupValues[2].trim()
            if (code.length < 10) return@mapIndexedNotNull null
            StructuredCard.CodeCard(
                title = "Code Snippet #${idx + 1} ($lang)",
                language = lang,
                code = code
            )
        }.take(4).toList()
    }

    /**
     * Builds visual concept/process diagram cards ([StructuredCard.InformationCard] and [StructuredCard.TimelineCard])
     * when the user asks an educational or conceptual question (e.g., "Photosynthesis samjhao", "Explain artificial intelligence").
     */
    fun buildEducationalVisualCards(userQuery: String, markdownText: String): List<StructuredCard> {
        val lower = userQuery.lowercase()
        val cards = mutableListOf<StructuredCard>()

        when {
            lower.contains("photosynthesis") || lower.contains("प्रकाश संश्लेषण") -> {
                cards.add(
                    StructuredCard.InformationCard(
                        title = "Photosynthesis Visual Overview",
                        summary = "6CO₂ + 6H₂O + Light Energy (Chlorophyll) → C₆H₁₂O₆ (Glucose) + 6O₂",
                        keyPoints = listOf(
                            "Inputs: Sunlight (Photons) + Carbon Dioxide (Stomata) + Water (Roots/Xylem)",
                            "Site: Chloroplasts containing green Chlorophyll pigment inside leaf mesophyll cells",
                            "Outputs: Glucose (chemical energy for plant growth) + Oxygen released into air"
                        ),
                        category = "scientific_diagram"
                    )
                )
                cards.add(
                    StructuredCard.TimelineCard(
                        title = "Stages of Photosynthesis",
                        events = listOf(
                            TimelineEventItem(
                                timestampLabel = "Stage 1 · Thylakoid",
                                title = "Light-Dependent Reactions",
                                description = "Chlorophyll absorbs sunlight, splits water molecules (photolysis), releases O₂, and generates ATP & NADPH."
                            ),
                            TimelineEventItem(
                                timestampLabel = "Stage 2 · Stroma",
                                title = "Calvin Cycle (Light-Independent)",
                                description = "Uses ATP, NADPH, and CO₂ to synthesize G3P and Glucose (C₆H₁₂O₆)."
                            )
                        )
                    )
                )
            }

            lower.contains("artificial intelligence") ||
                lower.contains("machine learning") ||
                lower.contains("neural network") -> {
                cards.add(
                    StructuredCard.InformationCard(
                        title = "AI & Machine Learning Architecture",
                        summary = "Data → Feature Representation → Model Training & Inference → Actionable Output",
                        keyPoints = listOf(
                            "Foundation: Mathematics, Linear Algebra, Probability & Optimization",
                            "Machine Learning: Supervised, Unsupervised, and Reinforcement Learning",
                            "Deep Learning & LLMs: Multi-layer Neural Networks & Transformer Attention"
                        ),
                        category = "architecture_diagram"
                    )
                )
            }

            (lower.contains("explain ") || lower.contains("samjhao") || lower.contains("how does ") || lower.contains("what is ")) &&
                markdownText.length > 180 -> {
                // Extract top bullet points or headings from the AI answer into a visual InformationCard summary
                val bulletLines = markdownText.lines()
                    .map { it.trim() }
                    .filter { it.startsWith("- ") || it.startsWith("* ") || it.startsWith("• ") }
                    .map { it.removePrefix("- ").removePrefix("* ").removePrefix("• ").replace("**", "").trim() }
                    .filter { it.length in 12..140 }
                    .take(4)
                if (bulletLines.size >= 2) {
                    val cleanTopic = userQuery
                        .replace(Regex("(?i)^(explain|what is|how does|samjhao)\\s+"), "")
                        .replace(Regex("(?i)\\s+(samjhao|in simple terms|simply)\\??$"), "")
                        .trim()
                        .replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
                        .take(50)
                        .ifBlank { "Concept Summary" }
                    cards.add(
                        StructuredCard.InformationCard(
                            title = "$cleanTopic — Key Takeaways",
                            summary = "Structured visual summary of the core concepts:",
                            keyPoints = bulletLines,
                            category = "concept_summary"
                        )
                    )
                }
            }
        }

        return cards.mapNotNull { validateAndSanitizeCard(it) }
    }

    /**
     * Validates and sanitizes any [StructuredCard], handling missing fields and rejecting unsafe URLs.
     */
    fun validateAndSanitizeCard(card: StructuredCard): StructuredCard? {
        return when (card) {
            is StructuredCard.ProductCard -> {
                val safeName = SandboxSecurityValidator.sanitizeUntrustedText(card.productName, 120)
                if (safeName.isBlank()) return null
                val urlCheck = SandboxSecurityValidator.validateExternalUrl(card.productUrl)
                if (!urlCheck.isSafe) return null
                val safeImage = card.imageUrl?.takeIf {
                    SandboxSecurityValidator.validateExternalUrl(it).isSafe
                }
                card.copy(
                    productName = safeName,
                    brand = SandboxSecurityValidator.sanitizeUntrustedText(card.brand.ifBlank { "Unknown" }, 60),
                    imageUrl = safeImage,
                    currentPrice = card.currentPrice.ifBlank { "Price unavailable" },
                    sourceName = urlCheck.host,
                    productUrl = urlCheck.normalizedUrl
                )
            }

            is StructuredCard.ResearchSourceCard -> {
                val urlCheck = SandboxSecurityValidator.validateExternalUrl(card.url)
                if (!urlCheck.isSafe) return null
                card.copy(
                    title = SandboxSecurityValidator.sanitizeUntrustedText(
                        card.title.ifBlank { urlCheck.host },
                        140
                    ),
                    url = urlCheck.normalizedUrl,
                    domain = urlCheck.host,
                    snippet = SandboxSecurityValidator.sanitizeUntrustedText(card.snippet, 280)
                )
            }

            is StructuredCard.ComparisonCard -> {
                val validProducts = card.products.mapNotNull {
                    validateAndSanitizeCard(it) as? StructuredCard.ProductCard
                }
                if (validProducts.isEmpty()) return null
                card.copy(
                    title = SandboxSecurityValidator.sanitizeUntrustedText(card.title.ifBlank { "Comparison" }, 100),
                    products = validProducts
                )
            }

            is StructuredCard.StatisticsCard -> {
                if (card.metrics.isEmpty()) return null
                card.copy(
                    title = SandboxSecurityValidator.sanitizeUntrustedText(card.title.ifBlank { "Statistics" }, 100)
                )
            }

            is StructuredCard.ProgressCard -> {
                if (card.steps.isEmpty()) return null
                card.copy(
                    title = SandboxSecurityValidator.sanitizeUntrustedText(card.title.ifBlank { "Progress" }, 100),
                    totalSteps = card.totalSteps.coerceAtLeast(card.steps.size),
                    completedSteps = card.completedSteps.coerceIn(0, card.steps.size)
                )
            }

            is StructuredCard.TimelineCard -> {
                if (card.events.isEmpty()) return null
                card.copy(
                    title = SandboxSecurityValidator.sanitizeUntrustedText(card.title.ifBlank { "Timeline" }, 100)
                )
            }

            is StructuredCard.CodeCard -> {
                if (card.code.isBlank()) return null
                card.copy(
                    title = SandboxSecurityValidator.sanitizeUntrustedText(card.title.ifBlank { "Code" }, 100),
                    language = card.language.ifBlank { "text" }
                )
            }

            is StructuredCard.InformationCard -> {
                if (card.summary.isBlank() && card.keyPoints.isEmpty()) return null
                card.copy(
                    title = SandboxSecurityValidator.sanitizeUntrustedText(card.title.ifBlank { "Information" }, 100),
                    summary = SandboxSecurityValidator.sanitizeUntrustedText(card.summary, 600)
                )
            }

            is StructuredCard.RecommendationCard -> {
                if (card.recommendedOption.isBlank()) return null
                val validUrl = card.sourceUrl?.takeIf {
                    SandboxSecurityValidator.validateExternalUrl(it).isSafe
                }
                card.copy(
                    title = SandboxSecurityValidator.sanitizeUntrustedText(card.title.ifBlank { "Recommendation" }, 100),
                    recommendedOption = SandboxSecurityValidator.sanitizeUntrustedText(card.recommendedOption, 120),
                    rationale = SandboxSecurityValidator.sanitizeUntrustedText(card.rationale, 400),
                    sourceUrl = validUrl
                )
            }

            is StructuredCard.ChartCard -> {
                if (card.labels.isEmpty() || card.values.isEmpty()) return null
                val minSize = minOf(card.labels.size, card.values.size)
                card.copy(
                    title = SandboxSecurityValidator.sanitizeUntrustedText(card.title.ifBlank { "Chart" }, 100),
                    labels = card.labels.take(minSize),
                    values = card.values.take(minSize)
                )
            }

            is StructuredCard.CallActionCard -> {
                val safeTitle = SandboxSecurityValidator.sanitizeUntrustedText(card.title.ifBlank { "Phone Call" }, 100)
                val cleanCandidates = card.candidates.mapNotNull { item ->
                    val name = SandboxSecurityValidator.sanitizeUntrustedText(item.displayName, 80)
                    val phone = com.example.data.customize.SparkContactsResolver.sanitizeDialNumber(item.phoneNumber)
                    if (name.isNotBlank() && phone.length >= 3) {
                        CallCandidateItem(displayName = name, phoneNumber = item.phoneNumber.trim().take(32))
                    } else {
                        null
                    }
                }
                val safePhone = com.example.data.customize.SparkContactsResolver.sanitizeDialNumber(card.phoneNumber)
                if (!card.requiresContactsSetup && safePhone.length < 3 && cleanCandidates.isEmpty()) {
                    return null
                }
                card.copy(
                    title = safeTitle,
                    subtitle = SandboxSecurityValidator.sanitizeUntrustedText(card.subtitle, 160),
                    contactName = SandboxSecurityValidator.sanitizeUntrustedText(card.contactName, 80),
                    phoneNumber = card.phoneNumber.trim().take(32),
                    candidates = cleanCandidates
                )
            }

            is StructuredCard.DeviceControlCard -> {
                val safeTitle = SandboxSecurityValidator.sanitizeUntrustedText(card.title.ifBlank { "Device Control" }, 100)
                val safeSummary = SandboxSecurityValidator.sanitizeUntrustedText(card.actionSummary, 240)
                if (safeTitle.isBlank() || safeSummary.isBlank()) return null
                val cleanCandidates = card.contactCandidates.mapNotNull { item ->
                    val name = SandboxSecurityValidator.sanitizeUntrustedText(item.displayName, 80)
                    val phone = com.example.data.customize.SparkContactsResolver.sanitizeDialNumber(item.phoneNumber)
                    if (name.isNotBlank() && phone.length >= 3) {
                        CallCandidateItem(displayName = name, phoneNumber = item.phoneNumber.trim().take(32))
                    } else {
                        null
                    }
                }
                card.copy(
                    title = safeTitle,
                    actionSummary = safeSummary,
                    verifiedStateText = SandboxSecurityValidator.sanitizeUntrustedText(card.verifiedStateText, 80),
                    permissionButtonLabel = SandboxSecurityValidator.sanitizeUntrustedText(card.permissionButtonLabel, 60),
                    uninstallAppName = SandboxSecurityValidator.sanitizeUntrustedText(card.uninstallAppName, 80),
                    contactCandidates = cleanCandidates
                )
            }
        }
    }

    /**
     * Recovers and parses structured cards from raw or malformed JSON strings without crashing.
     */
    fun parseAndValidateFromJson(
        rawJson: String,
        defaultIntent: RequestIntent = RequestIntent.NORMAL_CHAT
    ): StructuredResponsePayload {
        val warnings = mutableListOf<String>()
        val cards = mutableListOf<StructuredCard>()

        val cleaned = rawJson.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()

        val startBrace = cleaned.indexOf('{')
        val endBrace = cleaned.lastIndexOf('}')
        if (startBrace < 0 || endBrace <= startBrace) {
            warnings.add("Malformed JSON: no root object found; recovered with empty card list.")
            return StructuredResponsePayload(
                intent = defaultIntent,
                cards = emptyList(),
                validationWarnings = warnings
            )
        }

        val jsonSubstring = cleaned.substring(startBrace, endBrace + 1)
        val root = try {
            JSONObject(jsonSubstring)
        } catch (e: Exception) {
            warnings.add("JSON parse error recovered: ${e.message}")
            return StructuredResponsePayload(
                intent = defaultIntent,
                cards = emptyList(),
                validationWarnings = warnings
            )
        }

        val cardsArray = root.optJSONArray("cards") ?: JSONArray()
        for (i in 0 until cardsArray.length()) {
            val obj = cardsArray.optJSONObject(i)
            if (obj == null) {
                warnings.add("Skipped non-object card at index $i")
                continue
            }
            val type = obj.optString("cardType", "").lowercase().trim()
            val parsedCard: StructuredCard? = when (type) {
                "product_card" -> {
                    val statusStr = obj.optString("priceStatus", "UNAVAILABLE").uppercase()
                    val status = runCatching { PriceVerificationStatus.valueOf(statusStr) }
                        .getOrDefault(PriceVerificationStatus.UNAVAILABLE)
                    val specsObj = obj.optJSONObject("specifications")
                    val specsMap = mutableMapOf<String, String>()
                    specsObj?.keys()?.forEach { k ->
                        specsMap[k] = specsObj.optString(k, "")
                    }
                    StructuredCard.ProductCard(
                        productName = obj.optString("productName", ""),
                        brand = obj.optString("brand", "Unknown"),
                        imageUrl = obj.optString("imageUrl", "").ifBlank { null },
                        currentPrice = obj.optString("currentPrice", "Price unavailable"),
                        priceStatus = status,
                        specifications = specsMap,
                        advantages = jsonArrayToStrings(obj.optJSONArray("advantages")),
                        limitations = jsonArrayToStrings(obj.optJSONArray("limitations")),
                        sourceName = obj.optString("sourceName", ""),
                        productUrl = obj.optString("productUrl", "")
                    )
                }

                "research_source_card" -> {
                    StructuredCard.ResearchSourceCard(
                        citationIndex = obj.optInt("citationIndex", i + 1),
                        title = obj.optString("title", ""),
                        url = obj.optString("url", ""),
                        domain = obj.optString("domain", ""),
                        snippet = obj.optString("snippet", ""),
                        publishedDate = obj.optString("publishedDate", "").ifBlank { null },
                        isVerified = obj.optBoolean("isVerified", true)
                    )
                }

                "information_card" -> {
                    StructuredCard.InformationCard(
                        title = obj.optString("title", "Information"),
                        summary = obj.optString("summary", ""),
                        keyPoints = jsonArrayToStrings(obj.optJSONArray("keyPoints")),
                        category = obj.optString("category", "general")
                    )
                }

                "code_card" -> {
                    StructuredCard.CodeCard(
                        title = obj.optString("title", "Code"),
                        language = obj.optString("language", "text"),
                        code = obj.optString("code", ""),
                        explanation = obj.optString("explanation", "")
                    )
                }

                "recommendation_card" -> {
                    StructuredCard.RecommendationCard(
                        title = obj.optString("title", "Recommendation"),
                        recommendedOption = obj.optString("recommendedOption", ""),
                        priceOrBadge = obj.optString("priceOrBadge", "").ifBlank { null },
                        rationale = obj.optString("rationale", ""),
                        alternatives = jsonArrayToStrings(obj.optJSONArray("alternatives")),
                        sourceUrl = obj.optString("sourceUrl", "").ifBlank { null }
                    )
                }

                "chart_card" -> {
                    val labels = jsonArrayToStrings(obj.optJSONArray("labels"))
                    val valArr = obj.optJSONArray("values")
                    val values = mutableListOf<Double>()
                    if (valArr != null) {
                        for (j in 0 until valArr.length()) {
                            val d = valArr.optDouble(j, Double.NaN)
                            if (!d.isNaN()) values.add(d)
                        }
                    }
                    StructuredCard.ChartCard(
                        title = obj.optString("title", "Chart"),
                        chartType = obj.optString("chartType", "bar"),
                        labels = labels,
                        values = values,
                        unit = obj.optString("unit", "")
                    )
                }

                "timeline_card" -> {
                    val evArr = obj.optJSONArray("events")
                    val events = mutableListOf<TimelineEventItem>()
                    if (evArr != null) {
                        for (j in 0 until evArr.length()) {
                            val eObj = evArr.optJSONObject(j) ?: continue
                            events.add(
                                TimelineEventItem(
                                    timestampLabel = eObj.optString("timestampLabel", ""),
                                    title = eObj.optString("title", ""),
                                    description = eObj.optString("description", "")
                                )
                            )
                        }
                    }
                    StructuredCard.TimelineCard(
                        title = obj.optString("title", "Timeline"),
                        events = events
                    )
                }

                "progress_card" -> {
                    val stArr = obj.optJSONArray("steps")
                    val steps = mutableListOf<ProgressStepItem>()
                    if (stArr != null) {
                        for (j in 0 until stArr.length()) {
                            val sObj = stArr.optJSONObject(j) ?: continue
                            steps.add(
                                ProgressStepItem(
                                    label = sObj.optString("label", ""),
                                    status = ExecutionStatus.COMPLETED,
                                    detail = sObj.optString("detail", "")
                                )
                            )
                        }
                    }
                    StructuredCard.ProgressCard(
                        title = obj.optString("title", "Progress"),
                        completedSteps = obj.optInt("completedSteps", steps.size),
                        totalSteps = obj.optInt("totalSteps", steps.size),
                        steps = steps
                    )
                }

                else -> {
                    warnings.add("Unsupported or unknown cardType '$type' at index $i")
                    null
                }
            }

            if (parsedCard != null) {
                val validated = validateAndSanitizeCard(parsedCard)
                if (validated != null) {
                    cards.add(validated)
                } else {
                    warnings.add("Card at index $i failed validation/security checks")
                }
            }
        }

        return StructuredResponsePayload(
            intent = defaultIntent,
            cards = cards,
            validationWarnings = warnings
        )
    }

    private fun jsonArrayToStrings(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val list = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val s = arr.optString(i, "").trim()
            if (s.isNotEmpty()) list.add(s)
        }
        return list
    }
}
