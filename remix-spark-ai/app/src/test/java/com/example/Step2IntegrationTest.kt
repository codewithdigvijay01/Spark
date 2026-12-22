package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.example.data.engine.ActivityEventEngine
import com.example.data.engine.DataAnalysisService
import com.example.data.engine.ExecutionStatus
import com.example.data.engine.IntentDetectionService
import com.example.data.engine.PriceVerificationStatus
import com.example.data.engine.ProductResearchItem
import com.example.data.engine.RequestIntent
import com.example.data.engine.SearchDecisionEngine
import com.example.data.engine.StructuredCard
import com.example.data.engine.StructuredCitation
import com.example.data.engine.StructuredResponseEngine
import com.example.data.engine.TrendDirection
import com.example.data.engine.VisionService
import com.example.data.gemini.ResolvedInlineAttachment
import com.example.ui.screens.main.SparkResearchLogoState
import com.example.ui.screens.main.buildResearchTeamStatuses
import com.example.ui.screens.main.resolveResearchLogoState
import com.example.util.UiPrefs
import java.io.ByteArrayOutputStream
import android.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Step2IntegrationTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        UiPrefs.init(context)
        UiPrefs.setAutomaticWebResearch(context, true)
        UiPrefs.setShowResearchActivity(context, true)
        UiPrefs.setVisualResponsesEnabled(context, true)
        UiPrefs.setEnhancedResponseAnimation(context, true)
        UiPrefs.setBatteryFriendlyMode(context, false)
        UiPrefs.setReduceMotion(context, false)
    }

    @Test
    fun test1_normalChat_noUnnecessarySearchAndVisualConceptCard() {
        val query = "Explain artificial intelligence in simple terms"
        val intent = IntentDetectionService.detectIntent(
            userQuery = query,
            attachments = emptyList(),
            selectedTool = null,
            explicitWebSearch = false
        )
        assertEquals(RequestIntent.NORMAL_CHAT, intent)

        val decision = SearchDecisionEngine.evaluate(
            userQuery = query,
            intent = intent,
            explicitWebSearch = false
        )
        assertFalse("Normal conceptual chat must not trigger unnecessary web search", decision.shouldSearch)

        val visualCards = StructuredResponseEngine.buildEducationalVisualCards(
            userQuery = query,
            markdownText = "Artificial intelligence enables machines to learn from data and make decisions."
        )
        assertTrue("Expected visual InformationCard for AI architecture", visualCards.any { it is StructuredCard.InformationCard })
    }

    @Test
    fun test2_onlineSearch_automaticWebSearchWithoutManualToggle() {
        val query = "Latest AI news today"
        val intent = IntentDetectionService.detectIntent(
            userQuery = query,
            attachments = emptyList(),
            selectedTool = null,
            explicitWebSearch = false
        )
        assertEquals(RequestIntent.LIVE_NEWS, intent)

        val decision = SearchDecisionEngine.evaluate(
            userQuery = query,
            intent = intent,
            explicitWebSearch = false
        )
        assertTrue("Automatic web research must trigger without manual toggle", decision.shouldSearch)
        assertTrue(decision.generatedQueries.isNotEmpty())
    }

    @Test
    fun test3_productResearch_productCardsComparisonAndPriceVerification() {
        val query = "Find best laptop under 60000 in India"
        val intent = IntentDetectionService.detectIntent(
            userQuery = query,
            attachments = emptyList(),
            selectedTool = null,
            explicitWebSearch = false
        )
        assertEquals(RequestIntent.PRODUCT_RESEARCH, intent)

        val sampleProducts = listOf(
            ProductResearchItem(
                productName = "ASUS Vivobook 16X Ryzen 7",
                brand = "ASUS",
                imageUrl = "https://www.asus.com/media/vivobook16x.jpg",
                currentPrice = "₹57,990",
                priceVerificationStatus = PriceVerificationStatus.VERIFIED,
                specifications = mapOf("Processor" to "Ryzen 7 5800HS", "RAM" to "16GB", "Storage" to "512GB SSD"),
                advantages = listOf("Strong multi-core performance", "16-inch WUXGA display"),
                limitations = listOf("Integrated graphics variant"),
                sourceName = "amazon.in",
                productUrl = "https://www.amazon.in/dp/B0C123456"
            ),
            ProductResearchItem(
                productName = "Acer Aspire 5 Intel Core i5 13th Gen",
                brand = "Acer",
                imageUrl = null,
                currentPrice = "₹54,990",
                priceVerificationStatus = PriceVerificationStatus.ESTIMATED,
                specifications = mapOf("Processor" to "Core i5-1335U", "RAM" to "16GB", "Storage" to "512GB SSD"),
                advantages = listOf("Lightweight aluminum lid", "Thunderbolt 4 port"),
                limitations = listOf("Average speaker volume"),
                sourceName = "flipkart.com",
                productUrl = "https://www.flipkart.com/acer-aspire-5"
            )
        )
        val citations = listOf(
            StructuredCitation(
                index = 1,
                title = "ASUS Vivobook 16X on Amazon India",
                url = "https://www.amazon.in/dp/B0C123456",
                domain = "amazon.in",
                snippet = "ASUS Vivobook 16X Ryzen 7 16GB RAM 512GB SSD at ₹57,990.",
                publishedDate = "2025-02-10",
                verified = true
            )
        )

        val cards = StructuredResponseEngine.buildCardsFromResearch(
            intent = intent,
            userQuery = query,
            products = sampleProducts,
            comparisonSummary = "ASUS Vivobook 16X leads in multi-core CPU performance while Acer Aspire 5 offers Thunderbolt 4 connectivity.",
            citations = citations
        )

        val productCards = cards.filterIsInstance<StructuredCard.ProductCard>()
        val comparisonCard = cards.filterIsInstance<StructuredCard.ComparisonCard>().firstOrNull()
        val recommendationCard = cards.filterIsInstance<StructuredCard.RecommendationCard>().firstOrNull()
        val sourceCards = cards.filterIsInstance<StructuredCard.ResearchSourceCard>()

        assertEquals(2, productCards.size)
        assertEquals("https://www.asus.com/media/vivobook16x.jpg", productCards[0].imageUrl)
        assertEquals(PriceVerificationStatus.VERIFIED, productCards[0].priceStatus)
        assertEquals(PriceVerificationStatus.ESTIMATED, productCards[1].priceStatus)
        assertNotNull("ComparisonCard must be generated when 2+ products are compared", comparisonCard)
        assertNotNull("RecommendationCard must be generated for top sourced pick", recommendationCard)
        assertEquals(1, sourceCards.size)
    }

    @Test
    fun test4_imageUnderstandingAndEducationalVisualDiagramCards() {
        // Part A: Educational visual diagram card for "Photosynthesis samjhao"
        val eduCards = StructuredResponseEngine.buildEducationalVisualCards(
            userQuery = "Photosynthesis samjhao",
            markdownText = "Photosynthesis is the process by which green plants convert light energy into chemical energy."
        )
        assertTrue(eduCards.any { it is StructuredCard.InformationCard })
        assertTrue(eduCards.any { it is StructuredCard.TimelineCard })

        // Part B: Real image attachment inspection
        val bitmap = Bitmap.createBitmap(80, 60, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.WHITE)
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        val base64Png = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)

        val taskId = "task_vision_step2"
        val visionInput = VisionService.prepareVisionInput(
            userQuestion = "Explain this screenshot",
            attachments = listOf(
                ResolvedInlineAttachment(
                    name = "screenshot_ui.png",
                    mimeType = "image/png",
                    base64Data = base64Png,
                    sizeBytes = out.size().toLong()
                )
            ),
            conversationId = "conv_step2",
            researchTaskId = taskId
        )
        assertEquals(1, visionInput.images.size)
        assertEquals(80, visionInput.images.first().width)
        assertEquals(60, visionInput.images.first().height)
    }

    @Test
    fun test5_youtubeDashboard_accurateMetricsAndMissingDataHandling() {
        val prompt = "Create a YouTube channel growth dashboard from these stats: Subscribers 12000 (+15%), Views 450000 (+22%), Watch time 18000 hours"
        val report = DataAnalysisService.analyzeYouTubeMetrics(
            rawText = prompt,
            conversationId = "conv_yt",
            researchTaskId = "task_yt_step2"
        )
        assertEquals(12000.0, report.subscribers.value!!, 0.01)
        assertEquals(15.0, report.subscribers.growthPercent!!, 0.01)
        assertEquals(TrendDirection.UPWARD, report.subscribers.trend)
        assertEquals(450000.0, report.views.value!!, 0.01)
        assertEquals(22.0, report.views.growthPercent!!, 0.01)
        assertEquals(18000.0, report.watchTimeHours.value!!, 0.01)
        assertTrue("Impressions was not provided and must be marked missing", report.impressions.isMissing)
        assertTrue("CTR was not provided and must be marked missing", report.ctrPercent.isMissing)

        val cards = StructuredResponseEngine.buildCardsFromYouTubeAnalytics(report)
        val statsCard = cards.filterIsInstance<StructuredCard.StatisticsCard>().firstOrNull()
        val chartCard = cards.filterIsInstance<StructuredCard.ChartCard>().firstOrNull()

        assertNotNull(statsCard)
        assertNotNull(chartCard)
        assertTrue(statsCard!!.missingDataNotes.any { it.contains("Impressions") })
        assertTrue(statsCard.missingDataNotes.any { it.contains("CTR") })
    }

    @Test
    fun test6_liveResearchActivityPanelAndAnimatedLogoStates() {
        val taskId = "task_live_panel_step2"
        ActivityEventEngine.recordEvent(
            conversationId = "conv_1",
            researchTaskId = taskId,
            agentName = "ResearchPlanner",
            toolName = "plan_research",
            operation = "Planning research steps",
            status = ExecutionStatus.COMPLETED
        )
        val searchEvt = ActivityEventEngine.recordEvent(
            conversationId = "conv_1",
            researchTaskId = taskId,
            agentName = "SearchAgent",
            toolName = "search_web",
            operation = "Searching the web",
            status = ExecutionStatus.RUNNING
        )

        val runningEvents = ActivityEventEngine.getTaskEvents(taskId)
        assertEquals(
            SparkResearchLogoState.RESEARCH,
            resolveResearchLogoState(
                isStreaming = true,
                isSearchingWeb = true,
                errorText = null,
                activityEvents = runningEvents
            )
        )

        ActivityEventEngine.recordEvent(
            conversationId = "conv_1",
            researchTaskId = taskId,
            agentName = "SearchAgent",
            toolName = "search_web",
            operation = "Found 5 verified web sources",
            status = ExecutionStatus.COMPLETED,
            eventId = searchEvt.eventId
        )
        ActivityEventEngine.recordEvent(
            conversationId = "conv_1",
            researchTaskId = taskId,
            agentName = "ExtractionAgent",
            toolName = "extract_product_data",
            operation = "Extracting specifications",
            status = ExecutionStatus.RUNNING
        )

        val processingEvents = ActivityEventEngine.getTaskEvents(taskId)
        assertEquals(
            SparkResearchLogoState.PROCESSING,
            resolveResearchLogoState(
                isStreaming = true,
                isSearchingWeb = false,
                errorText = null,
                activityEvents = processingEvents
            )
        )

        val team = buildResearchTeamStatuses(processingEvents)
        assertEquals(3, team.size)
        assertEquals("Planner Agent", team[0].displayName)
        assertEquals(ExecutionStatus.COMPLETED, team[0].status)
        assertEquals("Search Agent", team[1].displayName)
        assertEquals(ExecutionStatus.COMPLETED, team[1].status)
        assertEquals("Extraction Agent", team[2].displayName)
        assertEquals(ExecutionStatus.RUNNING, team[2].status)

        assertEquals(
            SparkResearchLogoState.COMPLETED,
            resolveResearchLogoState(
                isStreaming = false,
                isSearchingWeb = false,
                errorText = null,
                activityEvents = processingEvents
            )
        )
    }

    @Test
    fun test7_cancellation_stopsActiveResearchTaskCleanly() {
        val taskId = "task_cancel_step2"
        ActivityEventEngine.recordEvent(
            conversationId = "conv_cancel",
            researchTaskId = taskId,
            agentName = "BrowserAgent",
            toolName = "open_url",
            operation = "Inspecting source page",
            status = ExecutionStatus.RUNNING
        )
        ActivityEventEngine.cancelTask(taskId, "conv_cancel")
        assertTrue(ActivityEventEngine.isTaskCancelled(taskId))
        val events = ActivityEventEngine.getTaskEvents(taskId)
        assertTrue(events.any { it.status == ExecutionStatus.CANCELLED })
    }

    @Test
    fun test8_responseAnimationModes_standardAndEnhancedSwitchCleanly() {
        assertTrue(UiPrefs.stateFlow.value.enhancedResponseAnimation)
        UiPrefs.setEnhancedResponseAnimation(context, false)
        assertFalse(UiPrefs.stateFlow.value.enhancedResponseAnimation)
        UiPrefs.setEnhancedResponseAnimation(context, true)
        assertTrue(UiPrefs.stateFlow.value.enhancedResponseAnimation)
    }

    @Test
    fun test9_lowEndPerformance_batteryFriendlyModeReducesMotionOverhead() {
        assertFalse(UiPrefs.shouldReduceMotionOrBatterySaver(context))
        UiPrefs.setBatteryFriendlyMode(context, true)
        assertTrue(UiPrefs.stateFlow.value.batteryFriendlyMode)
        assertTrue(
            "Battery-friendly mode must activate reduced motion / animation pause",
            UiPrefs.shouldReduceMotionOrBatterySaver(context)
        )
    }

    @Test
    fun test10_settingsPersistence_survivesAppRestart() {
        UiPrefs.setAutomaticWebResearch(context, false)
        UiPrefs.setShowResearchActivity(context, false)
        UiPrefs.setVisualResponsesEnabled(context, false)
        UiPrefs.setEnhancedResponseAnimation(context, false)
        UiPrefs.setBatteryFriendlyMode(context, true)

        // Simulate cold process restart
        UiPrefs.reloadFromDisk(context)
        val reloaded = UiPrefs.stateFlow.value

        assertFalse("automaticWebResearch should persist as false", reloaded.automaticWebResearch)
        assertFalse("showResearchActivity should persist as false", reloaded.showResearchActivity)
        assertFalse("visualResponsesEnabled should persist as false", reloaded.visualResponsesEnabled)
        assertFalse("enhancedResponseAnimation should persist as false", reloaded.enhancedResponseAnimation)
        assertTrue("batteryFriendlyMode should persist as true", reloaded.batteryFriendlyMode)
    }
}
