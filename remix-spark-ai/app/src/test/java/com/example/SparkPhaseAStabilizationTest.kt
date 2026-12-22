package com.example

import android.content.Context
import android.util.Base64
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.agent.BuildRuntimeRegistryEngine
import com.example.data.builder.BuilderMode
import com.example.data.builder.BuilderStack
import com.example.data.builder.FakeBuilderRepository
import com.example.data.builder.RunEvent
import com.example.data.builder.RunRequest
import com.example.data.gemini.ConversationTurn
import com.example.data.gemini.GeminiConstants
import com.example.data.gemini.GeminiRestClient
import com.example.data.gemini.ReasoningIntensity
import com.example.data.gemini.ResolvedInlineAttachment
import com.example.data.local.ChatEntity
import com.example.data.local.MessageEntity
import com.example.data.local.SparkDatabase
import com.example.data.local.UltraProRecordEntity
import com.example.data.ultrapro.BrowserActionType
import com.example.data.ultrapro.BrowserWorkflowStep
import com.example.data.ultrapro.SparkComputerOperatorEngine
import com.example.data.ultrapro.SparkTrustPolicyEngine
import com.google.firebase.ai.type.InlineDataPart
import com.google.firebase.ai.type.TextPart
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Step 1 (Phase A — Immediate Stabilization & Hygiene) verification suite:
 * 1. Room multi-user uid isolation on ChatDao.searchMessagesByTextForUser & UltraProDao + lossless MIGRATION_9_10.
 * 2. Analytical Think Harder decoding temperature + Firebase AI generationConfig/multimodal fallback parity.
 * 3. Modular system prompt assembly (compact for plain chat, full v1.1 for rich-block intents).
 * 4. Retirement of FakeAgentRunEngine simulated streaming + removal of fabricated spark-sandbox.local URLs & fake screenshots.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SparkPhaseAStabilizationTest {

    private lateinit var context: Context
    private var db: SparkDatabase? = null

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        SparkTrustPolicyEngine.clearForTest(context)
        SparkComputerOperatorEngine.clearForTest()
        BuildRuntimeRegistryEngine.clearApprovedRuntimesForTest()
    }

    @After
    fun tearDown() {
        db?.close()
        db = null
        SparkDatabase.setTestInstance(null)
    }

    @Test
    fun `room message search and ultra_pro records enforce strict multi-user uid isolation`() = runBlocking {
        val testDb = Room.inMemoryDatabaseBuilder(context, SparkDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        db = testDb

        val chatDao = testDb.chatDao()
        chatDao.upsertChat(ChatEntity(id = "chat_alice", uid = "uid_alice", title = "Alice Secret"))
        chatDao.upsertChat(ChatEntity(id = "chat_bob", uid = "uid_bob", title = "Bob Secret"))
        chatDao.upsertChat(ChatEntity(id = "chat_alice_deleted", uid = "uid_alice", title = "Deleted", deleted = true))

        chatDao.upsertMessage(
            MessageEntity(id = "m1", chatId = "chat_alice", uid = "uid_alice", role = "user", text = "quarterly roadmap alpha")
        )
        // Legacy message row with blank uid inherits ownership from its parent chat
        chatDao.upsertMessage(
            MessageEntity(id = "m2", chatId = "chat_alice", uid = "", role = "assistant", text = "legacy roadmap note")
        )
        chatDao.upsertMessage(
            MessageEntity(id = "m3", chatId = "chat_bob", uid = "uid_bob", role = "user", text = "bob confidential roadmap")
        )
        chatDao.upsertMessage(
            MessageEntity(id = "m4", chatId = "chat_alice_deleted", uid = "uid_alice", role = "user", text = "deleted roadmap item")
        )

        val aliceHits = chatDao.searchMessagesByTextForUser("uid_alice", "roadmap")
        assertEquals(setOf("m1", "m2"), aliceHits.map { it.id }.toSet())

        val bobHits = chatDao.searchMessagesByTextForUser("uid_bob", "roadmap")
        assertEquals(listOf("m3"), bobHits.map { it.id })

        val guestHits = chatDao.searchMessagesByTextForUser("local_user", "roadmap")
        assertTrue(guestHits.isEmpty())

        // UltraProDao strict uid isolation
        val ultraDao = testDb.ultraProDao()
        ultraDao.upsertRecord(
            UltraProRecordEntity(
                recordId = "rec_alice",
                uid = "uid_alice",
                moduleKind = "POLICY_AUDIT",
                taskId = "task_shared_id",
                title = "Alice audit",
                status = "ALLOWED",
                payloadJson = "{}"
            )
        )
        ultraDao.upsertRecord(
            UltraProRecordEntity(
                recordId = "rec_bob",
                uid = "uid_bob",
                moduleKind = "POLICY_AUDIT",
                taskId = "task_shared_id",
                title = "Bob audit",
                status = "DENIED",
                payloadJson = "{}"
            )
        )

        assertEquals(listOf("rec_alice"), ultraDao.getByModuleForUser("uid_alice", "POLICY_AUDIT").map { it.recordId })
        assertEquals(listOf("rec_bob"), ultraDao.getByTaskForUser("uid_bob", "task_shared_id").map { it.recordId })

        ultraDao.deleteByIdForUser("uid_alice", "rec_bob") // Must NOT delete Bob's record
        assertEquals(1, ultraDao.getByModuleForUser("uid_bob", "POLICY_AUDIT").size)
    }

    @Test
    fun `MIGRATION_9_10 adds uid column and indices losslessly to ultra_pro_records`() {
        val helperConfig = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(null) // in-memory SQLite
            .callback(object : SupportSQLiteOpenHelper.Callback(9) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        """
                        CREATE TABLE `ultra_pro_records` (
                            `recordId` TEXT NOT NULL,
                            `moduleKind` TEXT NOT NULL,
                            `taskId` TEXT NOT NULL,
                            `title` TEXT NOT NULL,
                            `status` TEXT NOT NULL,
                            `payloadJson` TEXT NOT NULL,
                            `sha256Checksum` TEXT NOT NULL,
                            `createdAt` INTEGER NOT NULL,
                            `updatedAt` INTEGER NOT NULL,
                            PRIMARY KEY(`recordId`)
                        )
                        """.trimIndent()
                    )
                    db.execSQL(
                        """
                        INSERT INTO `ultra_pro_records`
                        (`recordId`, `moduleKind`, `taskId`, `title`, `status`, `payloadJson`, `sha256Checksum`, `createdAt`, `updatedAt`)
                        VALUES ('rec_legacy_1', 'TIME_MACHINE', 'task_9', 'Legacy trace', 'OK', '{"step":1}', 'abc', 1000, 2000)
                        """.trimIndent()
                    )
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()

        val openHelper = FrameworkSQLiteOpenHelperFactory().create(helperConfig)
        val sqliteDb = openHelper.writableDatabase
        try {
            SparkDatabase.MIGRATION_9_10.migrate(sqliteDb)

            sqliteDb.query("SELECT recordId, uid, title FROM ultra_pro_records WHERE recordId = 'rec_legacy_1'").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("rec_legacy_1", cursor.getString(0))
                assertEquals("", cursor.getString(1))
                assertEquals("Legacy trace", cursor.getString(2))
            }

            val indexNames = mutableSetOf<String>()
            sqliteDb.query("PRAGMA index_list(`ultra_pro_records`)").use { cursor ->
                while (cursor.moveToNext()) {
                    indexNames.add(cursor.getString(1))
                }
            }
            assertTrue(indexNames.contains("index_ultra_pro_records_uid_moduleKind_updatedAt"))
            assertTrue(indexNames.contains("index_ultra_pro_records_uid_taskId"))
        } finally {
            openHelper.close()
        }
    }

    @Test
    fun `Think Harder uses analytical temperature and Firebase fallback preserves generationConfig and multimodal content`() {
        // Analytical decoding: HIGH must stay <= 0.45f (not 0.85f)
        assertTrue(
            "ReasoningIntensity.HIGH temperature must be analytical (<= 0.45f), was ${ReasoningIntensity.HIGH.temperature}",
            ReasoningIntensity.HIGH.temperature <= 0.45f
        )
        assertTrue(ReasoningIntensity.LOW.temperature <= 0.45f)
        assertEquals(8192, ReasoningIntensity.HIGH.thinkingBudgetTokens)

        val client = GeminiRestClient(context)

        fun readField(target: Any, name: String): Any? {
            val f = target.javaClass.getDeclaredField(name)
            f.isAccessible = true
            return f.get(target)
        }

        val genCfgWithThinking = client.buildFirebaseGenerationConfig(
            reasoningIntensity = ReasoningIntensity.HIGH,
            includeThinkingConfig = true
        )
        assertEquals(ReasoningIntensity.HIGH.temperature, readField(genCfgWithThinking, "temperature"))
        assertEquals(ReasoningIntensity.HIGH.maxOutputTokens, readField(genCfgWithThinking, "maxOutputTokens"))
        assertNotNull(readField(genCfgWithThinking, "thinkingConfig"))

        val genCfgWithoutThinking = client.buildFirebaseGenerationConfig(
            reasoningIntensity = ReasoningIntensity.HIGH,
            includeThinkingConfig = false
        )
        assertEquals(ReasoningIntensity.HIGH.temperature, readField(genCfgWithoutThinking, "temperature"))
        assertNull(readField(genCfgWithoutThinking, "thinkingConfig"))

        // Multi-turn + PDF/text multimodal Content parity
        val pdfBytes = "%PDF-1.4 sample content".toByteArray(Charsets.UTF_8)
        val txtBytes = "quarterly revenue: 42M".toByteArray(Charsets.UTF_8)
        val turns = listOf(
            ConversationTurn(isUser = true, text = "Hello Spark"),
            ConversationTurn(isUser = false, text = "Hi! How can I help?"),
            ConversationTurn(
                isUser = true,
                text = "Summarize these two files",
                inlineAttachments = listOf(
                    ResolvedInlineAttachment(
                        name = "report.pdf",
                        mimeType = "application/pdf",
                        base64Data = Base64.encodeToString(pdfBytes, Base64.NO_WRAP),
                        sizeBytes = pdfBytes.size.toLong()
                    ),
                    ResolvedInlineAttachment(
                        name = "notes.txt",
                        mimeType = "text/plain",
                        base64Data = Base64.encodeToString(txtBytes, Base64.NO_WRAP),
                        sizeBytes = txtBytes.size.toLong()
                    )
                )
            )
        )

        val fbContents = client.buildFirebaseFallbackContents(turns, webSearchEnabled = false)
        assertEquals(3, fbContents.size)
        assertEquals("user", fbContents[0].role)
        assertEquals("model", fbContents[1].role)
        assertEquals("user", fbContents[2].role)

        val lastParts = fbContents[2].parts
        val pdfPart = lastParts.filterIsInstance<InlineDataPart>().firstOrNull { it.mimeType == "application/pdf" }
        assertNotNull("PDF inlineData must be preserved on Firebase fallback", pdfPart)
        assertEquals("%PDF-1.4 sample content", String(pdfPart!!.inlineData, Charsets.UTF_8))

        val textCombined = lastParts.filterIsInstance<TextPart>().joinToString("\n") { it.text }
        assertTrue(textCombined.contains("quarterly revenue: 42M"))
        assertTrue(textCombined.contains("Summarize these two files"))
    }

    @Test
    fun `modular system prompt shrinks everyday chat prompt while loading full protocol for rich block intents`() {
        val plainPrompt = GeminiConstants.buildSystemPrompt(
            selectedTool = null,
            userQuery = "What is the capital of Japan?",
            reasoningIntensity = ReasoningIntensity.LOW
        )
        val chartPrompt = GeminiConstants.buildSystemPrompt(
            selectedTool = null,
            userQuery = "Show a line chart of monthly active users",
            reasoningIntensity = ReasoningIntensity.MEDIUM
        )
        val uiPrompt = GeminiConstants.buildSystemPrompt(
            selectedTool = null,
            userQuery = "Design a landing page mockup for a coffee roaster",
            reasoningIntensity = ReasoningIntensity.HIGH
        )

        assertFalse(plainPrompt.contains("# SPARK AI — OUTPUT PROTOCOL v1.1"))
        assertTrue(plainPrompt.contains("# SPARK AI — CORE RESPONSE STYLE"))
        assertTrue(
            "Plain chat prompt (${plainPrompt.length} chars) should be substantially smaller than rich-block prompt (${chartPrompt.length} chars)",
            plainPrompt.length < chartPrompt.length / 2
        )
        assertTrue(chartPrompt.contains("# SPARK AI — OUTPUT PROTOCOL v1.1"))
        assertTrue(uiPrompt.contains("# SPARK AI — OUTPUT PROTOCOL v1.1"))
    }

    @Test
    fun `simulated builder runs and fake spark-sandbox-local or fake screenshot claims are eliminated`() = runBlocking {
        // 1. BuilderRepository never streams fake AgentRunEngine steps
        val builderRepo = FakeBuilderRepository(context)
        val events = builderRepo.streamRun(
            projectId = "proj_test_1",
            runId = "run_test_1",
            request = RunRequest(
                prompt = "Build a SaaS dashboard",
                stack = BuilderStack.entries.first(),
                mode = BuilderMode.entries.first()
            )
        ).toList()
        assertEquals(1, events.size)
        val failed = events.first() as? RunEvent.RunFailed
        assertNotNull("Expected honest RunFailed instead of simulated events", failed)
        assertEquals("CLOUD_BUILDER_UNAVAILABLE", failed!!.code)

        // 2. SparkTrustPolicyEngine rejects fabricated spark-sandbox.local and accepts honest local-preview
        assertFalse(SparkTrustPolicyEngine.isSafePublicOrSandboxDomain("spark-sandbox.local"))
        assertTrue(SparkTrustPolicyEngine.isSafePublicOrSandboxDomain("local-preview"))
        assertEquals("local-preview", SparkTrustPolicyEngine.extractNormalizedHost("local-preview://workspace/demo"))

        // 3. SparkComputerOperatorEngine never uses spark-sandbox.local and never fabricates screenshot claims
        val session = SparkComputerOperatorEngine.createIsolatedSession(context, "task_honest_1", "conv_honest")
        assertFalse(session.currentUrl.contains("spark-sandbox.local"))
        assertTrue(session.currentUrl.startsWith("local-preview://"))

        val afterCapture = SparkComputerOperatorEngine.executeWorkflowBatch(
            context = context,
            sessionId = session.sessionId,
            steps = listOf(
                BrowserWorkflowStep(
                    actionType = BrowserActionType.CAPTURE_SCREENSHOT,
                    target = session.currentUrl
                )
            )
        )
        assertNull("screenshotNote must remain null when no real bitmap was captured", afterCapture.screenshotNote)
        val captureLog = afterCapture.actionLogs.last()
        assertEquals("unavailable", captureLog.status)
        assertTrue(captureLog.detail.contains("unavailable", ignoreCase = true))

        // 4. BuildRuntimeRegistryEngine honestly reports manifest-only when native binary is absent
        val entry = BuildRuntimeRegistryEngine.provisionApprovedRuntime(
            context = context,
            projectId = "proj_runtime_check",
            runtimeId = "nonexistent_tool_xyz",
            requestedVersion = "1.0.0"
        )
        assertFalse(entry.installedVersion.orEmpty().contains("project-local env provisioned"))
        assertTrue(entry.installedVersion.orEmpty().contains("manifest only", ignoreCase = true))
    }
}
