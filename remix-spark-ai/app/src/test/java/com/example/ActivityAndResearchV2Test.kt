package com.example

import com.example.data.engine.ActivityEvent
import com.example.data.engine.ActivityHumanizer
import com.example.data.engine.ExecutionStatus
import com.example.data.engine.HumanizedStepKind
import com.example.data.engine.IntentDetectionService
import com.example.data.engine.ResearchPlanner
import com.example.data.engine.SearchDecisionEngine
import com.example.data.engine.SourceDomainChip
import com.example.data.engine.SparkWorkspaceSandbox
import com.example.data.gemini.ReasoningIntensity
import com.example.data.memory.SparkMemoryEngine
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ActivityAndResearchV2Test {

    @Test
    fun activityHumanizer_mergesPageReadBurstsAndCapsVisibleSteps() {
        val events = mutableListOf<ActivityEvent>()
        events.add(
            ActivityEvent(
                conversationId = "s_1",
                researchTaskId = "task_1",
                agentName = "SearchAgent",
                toolName = "web_search",
                operation = "Searched for \"Android Studio latest release\"",
                status = ExecutionStatus.COMPLETED,
                metadata = mapOf("queryPreview" to "Android Studio latest release")
            )
        )
        for (i in 1..10) {
            events.add(
                ActivityEvent(
                    conversationId = "s_1",
                    researchTaskId = "task_1",
                    agentName = "BrowserAgent",
                    toolName = "browser_inspect",
                    operation = "Read developer.android.com",
                    status = ExecutionStatus.COMPLETED,
                    metadata = mapOf(
                        "stage" to "page_read",
                        "url" to "https://developer.android.com/studio/releases/page-$i",
                        "domain" to "developer.android.com",
                        "title" to "Android Studio Release Notes $i"
                    )
                )
            )
        }

        val summary = ActivityHumanizer.buildSummary(
            events = events,
            sources = emptyList(),
            isStreaming = false,
            hasAnswerStarted = true,
            userQueryHint = "What is the latest stable Android Studio version?"
        )

        assertTrue(summary.hasMeaningfulWork)
        assertTrue(summary.steps.size <= 12)
        assertTrue(summary.steps.any { it.primaryText == "Read 10 pages" })
    }

    @Test
    fun activityHumanizer_stripsBannedWordsAndSerializesRoundTrip() {
        val dirty = "SearchAgent BrowserAgent HTTP 200 OK authenticity verified"
        val cleaned = ActivityHumanizer.sanitizeUserFacingStepText(dirty)
        assertFalse(cleaned.contains("SearchAgent", ignoreCase = true))
        assertFalse(cleaned.contains("BrowserAgent", ignoreCase = true))
        assertFalse(cleaned.contains("HTTP 200", ignoreCase = true))
        assertFalse(cleaned.contains("authenticity verified", ignoreCase = true))

        val events = listOf(
            ActivityEvent(
                conversationId = "s_cal",
                researchTaskId = "t_cal",
                agentName = "PluginRuntime",
                toolName = "Google Calendar",
                operation = "Connected to Google Calendar",
                status = ExecutionStatus.COMPLETED,
                metadata = mapOf(
                    "pluginName" to "Google Calendar",
                    "pluginIcon" to "GOOGLE_CALENDAR",
                    "accountEmail" to "user@gmail.com"
                )
            ),
            ActivityEvent(
                conversationId = "s_cal",
                researchTaskId = "t_cal",
                agentName = "PluginRuntime",
                toolName = "Google Calendar",
                operation = "Looked at tomorrow's events",
                status = ExecutionStatus.COMPLETED,
                metadata = mapOf(
                    "pluginName" to "Google Calendar",
                    "pluginIcon" to "GOOGLE_CALENDAR",
                    "accountEmail" to "user@gmail.com"
                )
            )
        )

        val summary = ActivityHumanizer.buildSummary(
            events = events,
            sources = listOf(
                SourceDomainChip(
                    url = "https://calendar.google.com",
                    title = "Google Calendar",
                    domain = "calendar.google.com"
                )
            ),
            isStreaming = false,
            hasAnswerStarted = true,
            userQueryHint = "Check my calendar tomorrow"
        )

        assertEquals("user@gmail.com", summary.connectedAccountEmail)
        val json = ActivityHumanizer.serializeCompactSummaryToJson(summary)
        val restored = ActivityHumanizer.parseCompactSummaryFromJson(json)
        assertNotNull(restored)
        assertEquals(summary.title, restored!!.title)
        assertEquals(summary.steps.size, restored.steps.size)
        assertEquals("user@gmail.com", restored.connectedAccountEmail)
        assertTrue(restored.steps.any { it.primaryText == "Connected to Google Calendar" })
    }

    @Test
    fun reasoningIntensity_levelsAndTenQuestionRegressionSuite() {
        assertEquals(1, ReasoningIntensity.LOW.maxSearchRounds)
        assertEquals(4, ReasoningIntensity.LOW.maxPagesCeiling)
        assertEquals(512, ReasoningIntensity.LOW.thinkingBudgetTokens)

        assertEquals(2, ReasoningIntensity.MEDIUM.maxSearchRounds)
        assertEquals(10, ReasoningIntensity.MEDIUM.maxPagesCeiling)
        assertEquals(2048, ReasoningIntensity.MEDIUM.thinkingBudgetTokens)

        assertEquals(3, ReasoningIntensity.HIGH.maxSearchRounds)
        assertEquals(20, ReasoningIntensity.HIGH.maxPagesCeiling)
        assertEquals(8192, ReasoningIntensity.HIGH.thinkingBudgetTokens)

        val regressionQuestions = listOf(
            "What is the latest stable Android Studio version and patch?",
            "Kotlin 2.1 release notes and new language features",
            "Compare Jetpack Compose vs SwiftUI performance in 2026",
            "Latest Gemini API model names and pricing",
            "Current Android targetSdk requirement for Google Play Store",
            "OpenAI GPT-4o vs Gemini 2.5 Pro benchmark comparison",
            "Latest Linux kernel stable version today",
            "What changed in Android 16 developer preview?",
            "Python 3.13 free-threaded mode release details",
            "Current gold price and market summary today"
        )

        for (question in regressionQuestions) {
            val intent = IntentDetectionService.detectIntent(question, emptyList())
            val decision = SearchDecisionEngine.evaluate(
                userQuery = question,
                intent = intent,
                explicitWebSearch = false
            )
            assertTrue("Expected search enabled for: $question", decision.shouldSearch)
            assertTrue("Expected diversified queries for: $question", decision.generatedQueries.isNotEmpty())
            assertEquals(30 * 60 * 1000L, decision.freshnessTtlMs)

            val plan = ResearchPlanner.createPlan(
                conversationId = "conv_test",
                researchTaskId = "task_test",
                userQuery = question,
                intent = intent,
                searchDecision = decision
            )
            assertTrue(plan.isNotEmpty())
            assertTrue(plan.any { it.toolName == "web_search" })
        }
    }

    @Test
    fun sparkWorkspaceSandbox_executesMathAndCsvAndBlocksUnsafeCode() = runBlocking {
        // Security checks: block network/process/env/path traversal
        assertFalse(SparkWorkspaceSandbox.validatePythonCodeSafety("import subprocess\nsubprocess.run(['ls'])").first)
        assertFalse(SparkWorkspaceSandbox.validatePythonCodeSafety("import socket\ns = socket.socket()").first)
        assertFalse(SparkWorkspaceSandbox.validatePythonCodeSafety("import os\nprint(os.environ)").first)
        assertFalse(SparkWorkspaceSandbox.validatePythonCodeSafety("open('../../etc/passwd')").first)

        val tempDir = File(System.getProperty("java.io.tmpdir"), "spark_test_ws_${System.currentTimeMillis()}")
        tempDir.mkdirs()
        try {
            assertNull(SparkWorkspaceSandbox.resolveSafeWorkspaceFile(tempDir, "../secret.txt"))
            val safeFile = SparkWorkspaceSandbox.resolveSafeWorkspaceFile(tempDir, "sales.csv")
            assertNotNull(safeFile)

            // Execute compound interest calculation in isolated sandbox
            val (mathSummary, mathCode) = SparkWorkspaceSandbox.buildPythonScriptForTask(
                userQuery = "Calculate compound interest on 10000 at 7.5% for 10 years",
                materializedFiles = emptyList()
            )
            val mathResult = SparkWorkspaceSandbox.runSandboxedPython(
                code = mathCode,
                workspaceDir = tempDir,
                summaryLabel = mathSummary
            )
            assertTrue(mathResult.ran)
            assertTrue(mathResult.stdout.contains("Final Amount:") && mathResult.stdout.contains("20610"))

            // Execute CSV analysis in isolated sandbox
            val csvContent = "Month,Revenue,Cost\nJan,1200,800\nFeb,1500,900\nMar,1800,950\nApr,2100,1100"
            safeFile!!.writeText(csvContent)
            val (csvSummary, csvCode) = SparkWorkspaceSandbox.buildPythonScriptForTask(
                userQuery = "Analyze this CSV and compute mean and median revenue",
                materializedFiles = listOf(safeFile)
            )
            val csvResult = SparkWorkspaceSandbox.runSandboxedPython(
                code = csvCode,
                workspaceDir = tempDir,
                summaryLabel = csvSummary
            )
            assertTrue(csvResult.ran)
            assertTrue(csvResult.stdout.contains("Data rows: 4"))
            assertTrue(csvResult.structuredCards.isNotEmpty())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun memoryHook_detectsExplicitRememberCommandsAndRendersTimelineStep() {
        assertTrue(SparkMemoryEngine.isExplicitRememberCommand("Remember that I prefer Kotlin and Jetpack Compose"))
        assertTrue(SparkMemoryEngine.isExplicitRememberCommand("Yaad rakhna my favorite color is midnight blue"))
        assertFalse(SparkMemoryEngine.isExplicitRememberCommand("What is the weather in Tokyo?"))

        val extracted = SparkMemoryEngine.extractExplicitRememberFact("Remember that I prefer dark mode in IDEs")
        assertEquals("Prefers dark mode in IDEs", extracted)

        val memEvent = ActivityEvent(
            conversationId = "s_mem",
            researchTaskId = "t_mem",
            agentName = "MemoryEngine",
            toolName = "memory_save",
            operation = "Added to memory",
            status = ExecutionStatus.COMPLETED,
            metadata = mapOf(
                "memoryId" to "mem_12345",
                "memoryPreview" to "I prefer dark mode in IDEs"
            )
        )
        val summary = ActivityHumanizer.buildSummary(
            events = listOf(memEvent),
            sources = emptyList(),
            isStreaming = false,
            hasAnswerStarted = true,
            userQueryHint = "Remember that I prefer dark mode in IDEs"
        )
        val memoryStep = summary.steps.firstOrNull { it.kind == HumanizedStepKind.MEMORY }
        assertNotNull(memoryStep)
        assertEquals("Added to memory", memoryStep!!.primaryText)
        assertEquals("mem_12345", memoryStep.memoryId)
    }

    @Test
    fun edgeCases_stoppedEarlyAndPartialBudgetProduceHonestSummaries() {
        val cancelledEvents = listOf(
            ActivityEvent(
                conversationId = "s_cancel",
                researchTaskId = "t_cancel",
                agentName = "SearchAgent",
                toolName = "web_search",
                operation = "Searched for \"Android 16 release schedule\"",
                status = ExecutionStatus.COMPLETED,
                metadata = mapOf("queryPreview" to "Android 16 release schedule")
            ),
            ActivityEvent(
                conversationId = "s_cancel",
                researchTaskId = "t_cancel",
                agentName = "ResearchEngine",
                toolName = "research_pipeline",
                operation = "Stopped early",
                status = ExecutionStatus.CANCELLED
            )
        )

        val stoppedSummary = ActivityHumanizer.buildSummary(
            events = cancelledEvents,
            sources = emptyList(),
            isStreaming = false,
            hasAnswerStarted = false,
            userQueryHint = "Android 16 release schedule"
        )
        assertEquals("Stopped early", stoppedSummary.title)
        assertTrue(stoppedSummary.steps.any { it.primaryText == "Stopped" })

        val budgetEvents = listOf(
            ActivityEvent(
                conversationId = "s_budget",
                researchTaskId = "t_budget",
                agentName = "SearchAgent",
                toolName = "web_search",
                operation = "Searched for \"Kotlin multiplatform benchmarks\"",
                status = ExecutionStatus.COMPLETED,
                metadata = mapOf(
                    "queryPreview" to "Kotlin multiplatform benchmarks",
                    "budgetReached" to "true"
                )
            )
        )
        val budgetSummary = ActivityHumanizer.buildSummary(
            events = budgetEvents,
            sources = emptyList(),
            isStreaming = false,
            hasAnswerStarted = true,
            userQueryHint = "Kotlin multiplatform benchmarks"
        )
        assertTrue(budgetSummary.isPartialBudget)
        assertTrue(budgetSummary.steps.any { it.secondaryText == "Answered with verified sources found within limit" })
    }
}
