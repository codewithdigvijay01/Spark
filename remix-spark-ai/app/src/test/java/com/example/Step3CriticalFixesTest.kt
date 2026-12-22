package com.example

import com.example.data.engine.DataAnalysisService
import com.example.data.engine.IntentDetectionService
import com.example.data.engine.LanguageAndLengthController
import com.example.data.engine.RequestIntent
import com.example.data.engine.SearchDecisionEngine
import com.example.data.engine.StructuredCard
import com.example.data.engine.StructuredResponseEngine
import com.example.data.gemini.ResolvedInlineAttachment
import com.example.ui.screens.main.MarkdownBlock
import com.example.ui.screens.main.parseMarkdownBlocks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Step3CriticalFixesTest {

    @Test
    fun `multimodal image plus URL and web search enables search and browser inspection`() {
        val attachments = listOf(
            ResolvedInlineAttachment(
                name = "analytics_screenshot.jpg",
                mimeType = "image/jpeg",
                base64Data = "AQIDBA==",
                sizeBytes = 128L
            )
        )
        val prompt = "Check this screenshot and inspect https://developer.android.com/about/versions/16 for latest details"
        val intent = IntentDetectionService.detectIntent(
            userQuery = prompt,
            attachments = attachments,
            selectedTool = null,
            explicitWebSearch = false
        )
        assertEquals(RequestIntent.VISION_ANALYSIS, intent)

        val decision = SearchDecisionEngine.evaluate(
            userQuery = prompt,
            intent = intent,
            explicitWebSearch = false
        )
        assertTrue("Multimodal prompt with URL must trigger web search", decision.shouldSearch)
        assertTrue("Multimodal prompt with URL must trigger browser inspection", decision.requiresBrowserInspection)
        assertEquals(
            listOf("https://developer.android.com/about/versions/16"),
            IntentDetectionService.extractUrlsFromText(prompt)
        )
    }

    @Test
    fun `language detection accurately distinguishes English Hinglish and Hindi`() {
        assertEquals(
            LanguageAndLengthController.DetectedLanguage.ENGLISH,
            LanguageAndLengthController.detectUserLanguage("What is photosynthesis and how does it work?")
        )
        assertEquals(
            LanguageAndLengthController.DetectedLanguage.HINGLISH,
            LanguageAndLengthController.detectUserLanguage("Mera YouTube channel ka CTR kaise improve karein batao")
        )
        assertEquals(
            LanguageAndLengthController.DetectedLanguage.HINDI,
            LanguageAndLengthController.detectUserLanguage("प्रकाश संश्लेषण क्या है?")
        )
    }

    @Test
    fun `android 17 and android 16 queries generate verified developer android com search queries`() {
        val decision = SearchDecisionEngine.evaluate(
            userQuery = "Tell me about Android 17 release and codename",
            intent = RequestIntent.WEB_SEARCH,
            explicitWebSearch = false
        )
        assertTrue(decision.shouldSearch)
        assertTrue(decision.generatedQueries.any { it.contains("Android 17") })
        assertTrue(decision.generatedQueries.any { it.contains("Android 16") })
    }

    @Test
    fun `youtube screenshot metrics generate all 5 reference dashboard cards`() {
        val sampleAnalyticsText = """
            | Metric | Result | Analysis |
            | --- | --- | --- |
            | Impressions | 110 | Limited reach |
            | Views | 18 | Initial audience |
            | CTR | 5.4% | Decent |
            | Audience retention | 88.9% | Strong |
            | Average view duration | 30 sec | Promising |

            Traffic Sources Analysis:
            YouTube Search: 52.6%
            Channel Pages: 26.3%
            Browse Features: 15.8%
            Suggested Videos: 5.3%
        """.trimIndent()

        val report = DataAnalysisService.analyzeYouTubeMetrics(
            rawText = sampleAnalyticsText,
            conversationId = "test-conv",
            researchTaskId = "test-task"
        )

        val cards = StructuredResponseEngine.buildCardsFromYouTubeAnalytics(report)
        assertTrue(cards.any { it is StructuredCard.StatisticsCard })
        assertTrue(cards.any { it is StructuredCard.ChartCard && it.chartType == "progress_list" && it.title == "Traffic Sources Analysis" })
        assertTrue(cards.any { it is StructuredCard.ChartCard && it.chartType == "line" && it.title == "Audience retention" })
        assertTrue(cards.any { it is StructuredCard.ChartCard && it.chartType == "bar" })
        assertTrue(cards.any { it is StructuredCard.InformationCard && it.category == "performance_verdict" && it.title == "Overall performance" })
    }

    @Test
    fun `markdown parser converts standalone numbered section titles to headings and parses tables`() {
        val md = """
            2. Traffic Sources Analysis

            Tumhare viewers video tak kahan se pahunch rahe hain:

            5. Impressions vs Views vs CTR

            | Metric | Result | Analysis |
            | --- | --- | --- |
            | Impressions | 110 | Limited reach |
            | Views | 18 | Initial audience |
        """.trimIndent()

        val blocks = parseMarkdownBlocks(md)
        assertTrue(blocks.any { it is MarkdownBlock.Heading && it.text == "2. Traffic Sources Analysis" })
        assertTrue(blocks.any { it is MarkdownBlock.Heading && it.text == "5. Impressions vs Views vs CTR" })
        assertTrue(blocks.any { it is MarkdownBlock.Table && it.headers == listOf("Metric", "Result", "Analysis") })
    }
}
