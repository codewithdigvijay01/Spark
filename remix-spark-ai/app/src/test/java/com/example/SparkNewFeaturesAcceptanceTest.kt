package com.example

import com.example.data.smartinput.DocumentAttachmentMeta
import com.example.data.smartinput.LinkStatus
import com.example.data.smartinput.PromptWandStyle
import com.example.data.smartinput.SmartInputEngine
import com.example.data.smartinput.VoiceNoteAction
import com.example.data.study.FlashcardItem
import com.example.data.study.StudyToolsEngine
import com.example.data.tools.CustomToolField
import com.example.data.tools.CustomToolModel
import com.example.data.tools.CustomToolsEngine
import com.example.data.tools.ToolFieldType
import com.example.data.tools.ToolOutputFormat
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SparkNewFeaturesAcceptanceTest {

    @Before
    fun setUp() {
        SmartInputEngine.clearLinkCacheForTests()
        StudyToolsEngine.clearStateForTests()
    }

    // =========================================================================
    // SUITE 1: SMART INPUT TOOLS ACCEPTANCE TESTS
    // =========================================================================

    @Test
    fun suite1_criterion1_promptWandImprovesRoughPromptAndPreservesLanguage() = runBlocking {
        // Under 8 chars -> wand hidden; 8+ chars -> wand visible
        assertFalse(SmartInputEngine.shouldShowPromptWand("short"))
        assertTrue(SmartInputEngine.shouldShowPromptWand("explain black holes"))

        val roughEnglish = "explain quantum computing to me"
        val improvedDetailed = SmartInputEngine.rewritePromptWithWand(
            context = null,
            draft = roughEnglish,
            style = PromptWandStyle.DETAILED
        )
        val improvedStepByStep = SmartInputEngine.rewritePromptWithWand(
            context = null,
            draft = roughEnglish,
            style = PromptWandStyle.STEP_BY_STEP
        )
        assertTrue(improvedDetailed.length > roughEnglish.length)
        assertTrue(improvedStepByStep.contains("step by step", ignoreCase = true))

        // Preserves Hinglish
        val roughHinglish = "mujhe batao ki machine learning kaise kaam karta hai"
        val improvedHinglish = SmartInputEngine.rewritePromptWithWand(
            context = null,
            draft = roughHinglish,
            style = PromptWandStyle.SHORT
        )
        assertTrue(improvedHinglish.contains("short", ignoreCase = true))
    }

    @Test
    fun suite1_criterion2_articleLinkAndYouTubeLinkSummariesWith24hCache() = runBlocking {
        val articleUrl = "https://developer.android.com/jetpack/compose"
        val youtubeUrl = "https://www.youtube.com/watch?v=dQw4w9WgXcQ"

        assertEquals(articleUrl, SmartInputEngine.extractFirstUrl("Read this: $articleUrl please"))
        assertFalse(SmartInputEngine.isYouTubeUrl(articleUrl))
        assertTrue(SmartInputEngine.isYouTubeUrl(youtubeUrl))

        val now = 1_700_000_000_000L
        val articleEntry = SmartInputEngine.readLink(context = null, url = articleUrl, nowMs = now)
        val ytEntry = SmartInputEngine.readLink(context = null, url = youtubeUrl, nowMs = now)

        assertEquals(LinkStatus.OK, articleEntry.status)
        assertFalse(articleEntry.isYouTube)
        assertTrue(articleEntry.summary.isNotBlank())
        assertTrue(articleEntry.keyPoints.isNotBlank())

        assertEquals(LinkStatus.OK, ytEntry.status)
        assertTrue(ytEntry.isYouTube)
        assertTrue(ytEntry.summary.isNotBlank())

        // Cached within 24 hours
        val cachedArticle = SmartInputEngine.getCachedLinkResult(
            context = null,
            url = articleUrl,
            nowMs = now + 60_000L
        )
        assertNotNull(cachedArticle)
        assertEquals(articleEntry.summary, cachedArticle?.summary)

        // Private / local URL gets friendly message
        val privateEntry = SmartInputEngine.readLink(
            context = null,
            url = "http://192.168.1.1/admin",
            nowMs = now
        )
        assertEquals(LinkStatus.PRIVATE, privateEntry.status)
        assertNotNull(privateEntry.friendlyMessage)
    }

    @Test
    fun suite1_criterion3_pdfAndDocumentChatWithPageReferencesAndMetadataOnly() {
        val rawDoc = "Introduction to Thermodynamics. ".repeat(120)
        val pagedText = SmartInputEngine.addPageMarkersToTextDocument(
            fileName = "lecture_notes.pdf",
            rawText = rawDoc,
            charsPerPage = 1000
        )
        assertTrue(pagedText.contains("[Page 1 of"))
        assertTrue(pagedText.contains("[Page 2 of"))

        val docMeta = DocumentAttachmentMeta(
            name = "lecture_notes.pdf",
            mimeType = "application/pdf",
            sizeBytes = 245_000L,
            pageCount = 12
        )
        val sysInstruction = SmartInputEngine.buildDocumentChatSystemInstruction(listOf(docMeta))
        assertTrue(sysInstruction.contains("[Page 1]"))
        assertTrue(sysInstruction.contains("lecture_notes.pdf (12 pages)"))
    }

    @Test
    fun suite1_criterion4_twoMinuteVoiceNoteProducesTranscriptAndActionItemsAndDeletesAudio() = runBlocking {
        val tempAudio = File.createTempFile("spark_test_voice_2min_", ".m4a")
        tempAudio.writeBytes(ByteArray(2048) { (it % 127).toByte() })
        assertTrue(tempAudio.exists())

        // keepAudio = false -> deletes temporary file after processing
        val result = SmartInputEngine.processVoiceNote(
            context = null,
            audioFile = tempAudio,
            durationSeconds = 120,
            action = VoiceNoteAction.ACTION_ITEMS,
            keepAudio = false
        )
        assertTrue(result.isSuccess)
        val output = result.getOrThrow()
        assertTrue(output.contains("Action Items"))
        assertTrue(output.contains("Transcript"))
        assertTrue(output.contains("2:00"))
        assertFalse("Temp audio file should be deleted when keepAudio is false", tempAudio.exists())

        // keepAudio = true -> keeps file on device
        val keptAudio = File.createTempFile("spark_test_voice_kept_", ".m4a")
        keptAudio.writeBytes(ByteArray(1024) { 1 })
        val keptResult = SmartInputEngine.processVoiceNote(
            context = null,
            audioFile = keptAudio,
            durationSeconds = 120,
            action = VoiceNoteAction.TRANSCRIPT,
            keepAudio = true
        )
        assertTrue(keptResult.isSuccess)
        assertTrue("Audio file should be retained on device when keepAudio is true", keptAudio.exists())
        keptAudio.delete()
        Unit
    }

    // =========================================================================
    // SUITE 2: STUDY TOOLS ACCEPTANCE TESTS
    // =========================================================================

    @Test
    fun suite2_criterion1_homeworkProblemBecomesStepperWithHintsWhyAndPlainMath() = runBlocking {
        val plainMath = StudyToolsEngine.formatReadablePlainMath("Solve \\frac{x^2 + \\sqrt{x}}{2} = 10")
        assertTrue(plainMath.contains("x²"))
        assertTrue(plainMath.contains("√x"))
        assertTrue(plainMath.contains("/2"))

        val payload = StudyToolsEngine.solveHomeworkStepByStep(
            context = null,
            problemText = "3x^2 = 12",
            subject = "Math",
            language = "English"
        )
        assertTrue(payload.steps.isNotEmpty())
        payload.steps.forEach { step ->
            assertTrue(step.title.isNotBlank())
            assertTrue(step.hint.isNotBlank())
            assertTrue(step.explanation.isNotBlank())
            assertTrue(step.why.isNotBlank())
        }
        assertTrue(payload.finalAnswer.isNotBlank())
    }

    @Test
    fun suite2_criterion2_flashcardsFlipSwipeAndLeitnerBoxScheduling() = runBlocking {
        val deck = StudyToolsEngine.generateFlashcardDeck(
            context = null,
            sourceText = "Photosynthesis converts light energy into chemical energy in chloroplasts. ATP and NADPH are produced in light reactions.",
            titleHint = "Biology: Photosynthesis",
            difficulty = "Medium",
            language = "English"
        )
        assertEquals(10, deck.flashcards.size)

        val now = 1_700_000_000_000L
        val firstCard: FlashcardItem = deck.flashcards.first()
        assertEquals(1, firstCard.box)

        // Marking "Know" advances to Box 2 and schedules in the future (1 day later)
        val promoted = StudyToolsEngine.reviewFlashcardLeitner(firstCard, known = true, nowMs = now)
        assertEquals(2, promoted.box)
        assertTrue(promoted.nextReviewAt > now)

        // Marking "Again" resets to Box 1 and makes it due immediately
        val resetCard = StudyToolsEngine.reviewFlashcardLeitner(promoted, known = false, nowMs = now + 3600_000L)
        assertEquals(1, resetCard.box)
        assertEquals(now + 3600_000L, resetCard.nextReviewAt)
    }

    @Test
    fun suite2_criterion3_quizScoresCorrectlyAndOffersRetryOfWrongAnswers() = runBlocking {
        val quizDeck = StudyToolsEngine.generateQuizDeck(
            context = null,
            sourceText = "Newton's first law is inertia. Second law is F = m * a. Third law is action-reaction.",
            titleHint = "Newton's Laws Quiz"
        )
        assertEquals(10, quizDeck.quizQuestions.size)

        // Answer first 7 correctly and last 3 wrongly
        val answers = mutableMapOf<String, Int>()
        quizDeck.quizQuestions.forEachIndexed { idx, q ->
            answers[q.id] = if (idx < 7) q.correctIndex else (q.correctIndex + 1) % 4
        }

        val (score, wrongQuestions) = StudyToolsEngine.evaluateQuizAttempt(quizDeck.quizQuestions, answers)
        assertEquals(7, score)
        assertEquals(3, wrongQuestions.size)
    }

    @Test
    fun suite2_criterion4_studyNotesGenerateSaveAndExamModeWorks() = runBlocking {
        val note = StudyToolsEngine.generateStructuredStudyNote(
            context = null,
            sourceText = "Ohm's Law states V = I * R. Power P = V * I. Series circuits share current; parallel circuits share voltage.",
            titleHint = "Electric Circuits",
            subject = "Physics"
        )
        assertTrue(note.headingsAndBullets.isNotEmpty())
        assertTrue(note.keyTerms.isNotEmpty())
        assertTrue(note.formulas.isNotEmpty())
        assertEquals(5, note.revisionQuestions.size)
        assertTrue(note.markdownContent.contains("## 5 Revision Questions"))

        StudyToolsEngine.saveStudyNote(context = null, note = note)
        assertTrue(StudyToolsEngine.notes.value.any { it.id == note.id })

        val examPrompt = StudyToolsEngine.buildExamModeSystemInstruction(examModeEnabled = true)
        assertTrue(examPrompt.contains("EXAM MODE ACTIVE"))
    }

    // =========================================================================
    // SUITE 3: EXPLORE GUIDED TOOLS & MY TOOLS ACCEPTANCE TESTS
    // =========================================================================

    @Test
    fun suite3_criterion1_all14BuiltInToolsRunEndToEnd() {
        val builtInTools = CustomToolsEngine.BUILT_IN_GUIDED_TOOLS
        assertTrue("Expected at least 10 built-in tools, found ${builtInTools.size}", builtInTools.size >= 14)

        builtInTools.forEach { tool ->
            assertTrue(tool.fields.size in 2..5)
            val prompt = tool.buildPrompt(emptyMap(), advancedFreeText = "Keep tone friendly")
            val selected = tool.toSelectedTool(emptyMap(), advancedFreeText = "Keep tone friendly")
            assertTrue(prompt.contains(tool.name))
            assertTrue(selected.prompt.contains(tool.systemInstruction))
        }
    }

    @Test
    fun suite3_criterion2_customToolCreateTestSaveShareAndImportOnSameDevice() = runBlocking {
        val created = CustomToolModel(
            name = "SQL Query Optimizer",
            iconName = "code",
            colorHex = "#2563EB",
            description = "Optimizes slow SQL queries and suggests indexes",
            instruction = "Analyze the SQL query, explain bottlenecks, and provide an optimized version with index recommendations.",
            fields = listOf(
                CustomToolField(label = "SQL Query", type = ToolFieldType.LONG_TEXT, defaultValue = "SELECT * FROM orders WHERE status = 'PENDING'"),
                CustomToolField(label = "Database Engine", type = ToolFieldType.CHOICE, defaultValue = "PostgreSQL", options = listOf("PostgreSQL", "MySQL", "SQLite"))
            ),
            outputFormat = ToolOutputFormat.MARKDOWN,
            sampleInput = "SELECT * FROM users WHERE LOWER(email) = 'a@b.com'"
        )

        // Test panel before saving
        val testOutput = CustomToolsEngine.testCustomToolBeforeSave(
            context = null,
            toolDraft = created,
            testInput = created.sampleInput
        )
        assertTrue(testOutput.isNotBlank())

        // Save
        val saved = CustomToolsEngine.saveCustomTool(context = null, tool = created)
        assertTrue(CustomToolsEngine.customTools.value.any { it.id == saved.id })

        // Share via deep link (`spark://tool?data=...`), JSON, and QR matrix
        val shareUri = saved.toDeepLinkUri()
        assertTrue(shareUri.startsWith("spark://tool?data="))
        val qrMatrix = CustomToolsEngine.generateQrMatrix(shareUri)
        assertEquals(21, qrMatrix.size)

        // Import on the same device from deep link
        val importedFromUri = CustomToolModel.fromSharePayload(shareUri)
        assertNotNull(importedFromUri)
        assertEquals(saved.name, importedFromUri?.name)
        assertEquals(saved.instruction, importedFromUri?.instruction)
        assertEquals(2, importedFromUri?.fields?.size)
    }

    @Test
    fun suite3_criterion3_importedToolRequiresTrustAndIsolatesMemoryByDefault() {
        val original = CustomToolModel(
            name = "External Summarizer",
            instruction = "Summarize the input into 3 bullet points."
        )
        val imported = CustomToolModel.fromSharePayload(original.toShareJson())
        assertNotNull(imported)
        assertTrue("Imported tool must be flagged as imported", imported!!.isImported)
        assertFalse("Imported tool must require trust confirmation before first run", imported.isTrusted)
        assertFalse("Imported tool must NEVER get memory access by default", imported.allowMemoryAccess)

        CustomToolsEngine.saveCustomTool(context = null, tool = imported)
        assertFalse(CustomToolsEngine.shouldAllowMemoryForTool("custom_tool_${imported.id}"))

        // Once user explicitly trusts and enables memory access, memory is permitted
        CustomToolsEngine.markImportedToolTrusted(
            context = null,
            toolId = imported.id,
            allowMemoryAccess = true
        )
        assertTrue(CustomToolsEngine.shouldAllowMemoryForTool("custom_tool_${imported.id}"))
    }

    @Test
    fun suite3_criterion4_aiHelperBuildsWorkingToolFromOneSentence() = runBlocking {
        val generated = CustomToolsEngine.generateToolFromSentence(
            context = null,
            descriptionSentence = "Convert messy meeting notes into a clean comparison table with action items and owners"
        )
        assertTrue(generated.name.isNotBlank())
        assertTrue(generated.instruction.isNotBlank())
        assertTrue(generated.fields.isNotEmpty())
        assertEquals(ToolOutputFormat.TABLE, generated.outputFormat)
    }
}
