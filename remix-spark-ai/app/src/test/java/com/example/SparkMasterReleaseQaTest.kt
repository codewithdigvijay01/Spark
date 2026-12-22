package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.automations.AutomationRunRecord
import com.example.data.automations.AutomationRunStatus
import com.example.data.automations.SparkAutomationsEngine
import com.example.data.callassistant.CallAssistantCapabilities
import com.example.data.callassistant.CallAssistantConfig
import com.example.data.callassistant.CallAssistantLanguage
import com.example.data.callassistant.CallAssistantMessageRecord
import com.example.data.callassistant.CallAssistantPolicyEngine
import com.example.data.callassistant.CallAssistantStore
import com.example.data.callassistant.EligibleContactsPolicy
import com.example.data.callassistant.ScreenedCallDecision
import com.example.data.callassistant.UnknownCallerPolicy
import com.example.data.coding.CodingLanguage
import com.example.data.coding.CodingLogRedactor
import com.example.data.coding.CodingProjectZipManager
import com.example.data.coding.CodingWorkspaceEngine
import com.example.data.coding.DiffChangeKind
import com.example.data.coding.UnsafeZipArchiveException
import com.example.data.context.DeviceContextItem
import com.example.data.context.DeviceContextManager
import com.example.data.context.DeviceContextScope
import com.example.data.context.DeviceContextSourceType
import com.example.data.context.SparkThinkHarderStore
import com.example.data.context.ThinkHarderPersistenceMode
import com.example.data.gemini.ReasoningIntensity
import com.example.data.gemini.SparkAiModel
import com.example.ui.screens.settings.SettingsDestination
import com.example.ui.screens.settings.SettingsSearchRegistry
import com.example.ui.theme.SparkDismissalPolicy
import com.example.ui.theme.SparkMotionTokens
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Master Production Release QA Suite (Parts 3.6 & 19).
 * Verifies 70% gesture physics, motion/blur guardrails, Think Harder persistence,
 * Web Search vs Device Context separation, Coding Workspace sandbox/ZIP/diff/snapshots,
 * genuine Automation Health Score, and Optional AI Call Assistant privacy & policy rules.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SparkMasterReleaseQaTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        SparkThinkHarderStore.clearAllForTest(context)
        DeviceContextManager.clearAllForTest(context)
        CodingWorkspaceEngine.clearAllForTest(context)
        CallAssistantStore.clearAllForTest(context)
    }

    // -------------------------------------------------------------------------
    // PART 3.6 — STRICT > 70% SIDEBAR & BOTTOM SHEET DISMISSAL PHYSICS
    // -------------------------------------------------------------------------

    @Test
    fun sidebarDismissal_strictlyRequiresMoreThan70PercentEvenWithFastVelocity() {
        val subThresholdFractions = listOf(0.10f, 0.30f, 0.35f, 0.50f, 0.65f, 0.70f)
        for (fraction in subThresholdFractions) {
            assertFalse(
                "Sidebar drag ${(fraction * 100).toInt()}% must NEVER dismiss (zero velocity)",
                SparkDismissalPolicy.shouldDismissSidebar(fraction, velocityPxPerSec = 0f)
            )
            assertFalse(
                "Sidebar drag ${(fraction * 100).toInt()}% must NEVER dismiss even with fast velocity -3500f",
                SparkDismissalPolicy.shouldDismissSidebar(fraction, velocityPxPerSec = -3500f)
            )
            val openProgress = 1f - fraction
            assertFalse(
                "Sidebar openProgress=$openProgress must spring back open",
                SparkDismissalPolicy.shouldDismissSidebarFromOpenProgress(openProgress, velocityPxPerSec = -3500f)
            )
        }

        assertTrue(SparkDismissalPolicy.shouldDismissSidebar(0.71f))
        assertTrue(SparkDismissalPolicy.shouldDismissSidebar(0.90f))
        assertTrue(SparkDismissalPolicy.shouldDismissSidebarFromOpenProgress(0.28f))
    }

    @Test
    fun bottomSheetDismissal_strictlyRequiresMoreThan70PercentEvenWithFastVelocity() {
        val subThresholdFractions = listOf(0.10f, 0.30f, 0.50f, 0.65f, 0.70f)
        for (fraction in subThresholdFractions) {
            assertFalse(
                "Sheet drag ${(fraction * 100).toInt()}% must spring back open even with high fling velocity",
                SparkDismissalPolicy.shouldDismissBottomSheet(fraction, velocityPxPerSec = 4200f)
            )
        }
        assertTrue(SparkDismissalPolicy.shouldDismissBottomSheet(0.71f))
        assertTrue(SparkDismissalPolicy.shouldDismissBottomSheet(0.92f))
    }

    @Test
    fun motionAndTransientBlurTokens_respectReducedMotionAndClampMax4Dp() {
        assertEquals(0f, SparkMotionTokens.resolveTransientBlurDp(0.5f, reduceMotion = true, liteGlass = false), 0.001f)
        assertEquals(0f, SparkMotionTokens.resolveTransientBlurDp(0.5f, reduceMotion = false, liteGlass = true), 0.001f)
        assertEquals(0f, SparkMotionTokens.resolveTransientBlurDp(0.0f, reduceMotion = false, liteGlass = false), 0.001f)
        assertEquals(0f, SparkMotionTokens.resolveTransientBlurDp(1.0f, reduceMotion = false, liteGlass = false), 0.001f)

        val midBlur = SparkMotionTokens.resolveTransientBlurDp(0.5f, reduceMotion = false, liteGlass = false)
        assertTrue("Mid-transition blur must be > 0 and <= 4.dp", midBlur > 0f && midBlur <= 4f)
        assertEquals(SparkMotionTokens.DURATION_REDUCED_MS, SparkMotionTokens.effectiveDurationMs(340, reduceMotion = true))
    }

    // -------------------------------------------------------------------------
    // PART 9 — THINK HARDER PERSISTENT VS ONE-MESSAGE-ONLY & MODEL CHECK
    // -------------------------------------------------------------------------

    @Test
    fun thinkHarder_persistentSurvivesColdRestart_andOneMessageResetsAfterSend() {
        SparkThinkHarderStore.init(context)
        assertFalse("Think Harder must default to OFF", SparkThinkHarderStore.state.value.enabled)

        // Persistent mode survives simulated cold restart
        SparkThinkHarderStore.enable(context, mode = ThinkHarderPersistenceMode.PERSISTENT)
        assertEquals(
            ReasoningIntensity.HIGH,
            SparkThinkHarderStore.state.value.resolveEffectiveIntensity(ReasoningIntensity.LOW, SparkAiModel.SPARK_PRO)
        )
        SparkThinkHarderStore.resetInMemoryForTest()
        SparkThinkHarderStore.init(context)
        assertTrue("Persistent Think Harder must survive cold restart", SparkThinkHarderStore.state.value.enabled)
        assertEquals(ThinkHarderPersistenceMode.PERSISTENT, SparkThinkHarderStore.state.value.persistenceMode)

        // One-Message-Only disables cleanly after consumeAfterMessageSent
        SparkThinkHarderStore.enable(context, mode = ThinkHarderPersistenceMode.ONE_MESSAGE_ONLY)
        assertTrue(SparkThinkHarderStore.state.value.enabled)
        assertEquals("Think Harder · 1 msg", SparkThinkHarderStore.state.value.composerChipLabel)
        SparkThinkHarderStore.consumeAfterMessageSent(context)
        assertFalse("One-Message-Only must reset to OFF after one send", SparkThinkHarderStore.state.value.enabled)
    }

    // -------------------------------------------------------------------------
    // PART 10 — DEVICE CONTEXT SCOPING, BADGES, PERSISTENCE & REVOCATION
    // -------------------------------------------------------------------------

    @Test
    fun deviceContext_includesOnlyExplicitItems_persistsOnlyPersistentScope_andRevokesCleanly() {
        DeviceContextManager.init(context)
        assertNull(DeviceContextManager.state.value.composerBadgeText)
        assertEquals("", DeviceContextManager.state.value.buildPromptContextBlock())

        // Add 1 persistent file + 1 temporary file
        DeviceContextManager.addItem(
            context,
            DeviceContextItem(
                sourceType = DeviceContextSourceType.DOCUMENT,
                displayName = "architecture.md",
                snippetPreview = "Spark uses Room + Firestore.",
                scope = DeviceContextScope.PERSISTENT_UNTIL_REVOKED
            )
        )
        DeviceContextManager.addItem(
            context,
            DeviceContextItem(
                sourceType = DeviceContextSourceType.DOCUMENT,
                displayName = "notes.txt",
                snippetPreview = "Meeting summary for release.",
                scope = DeviceContextScope.TEMPORARY_THIS_CHAT
            )
        )

        val state = DeviceContextManager.state.value
        assertEquals("Device Context · 2 files", state.composerBadgeText)
        val promptBlock = state.buildPromptContextBlock()
        assertTrue(promptBlock.contains("architecture.md"))
        assertTrue(promptBlock.contains("notes.txt"))

        // Clearing temporary items preserves persistent items
        DeviceContextManager.clearTemporaryItems(context)
        assertEquals(1, DeviceContextManager.state.value.items.size)
        assertEquals("architecture.md", DeviceContextManager.state.value.items.first().displayName)

        // Reloading from storage restores persistent item cleanly
        DeviceContextManager.reloadFromStorage(context)
        assertEquals(1, DeviceContextManager.state.value.items.size)
        assertEquals("Device Context · 1 file", DeviceContextManager.state.value.composerBadgeText)

        // Revoke all clears everything immediately
        DeviceContextManager.revokeAll(context)
        assertTrue(DeviceContextManager.state.value.items.isEmpty())
        assertNull(DeviceContextManager.state.value.composerBadgeText)
        assertEquals("", DeviceContextManager.state.value.buildPromptContextBlock())
    }

    // -------------------------------------------------------------------------
    // PARTS 11 & 12 — CODING WORKSPACE SANDBOX, LOG REDACTION, ZIP & ROLLBACK
    // -------------------------------------------------------------------------

    @Test
    fun codingLogRedactor_stripsSecretsAndTokens() {
        val raw = "Using api_key=AIzaSyDummyKey12345678901234567890 and Authorization: Bearer tok_secret_998877 with password=supersecret!"
        val redacted = CodingLogRedactor.redact(raw)
        assertFalse(redacted.contains("AIzaSyDummyKey"))
        assertFalse(redacted.contains("tok_secret_998877"))
        assertFalse(redacted.contains("supersecret"))
    }

    @Test
    fun codingZipExportImport_excludesSecrets_blocksTraversalAndBinaries_diffsAndRollsBack() {
        CodingWorkspaceEngine.ensureInitialized(context)
        val project = CodingWorkspaceEngine.createProject(
            context = context,
            name = "Spark Demo Web",
            language = CodingLanguage.HTML_JS_CSS
        )
        // Add a secret .env file that MUST be excluded on export
        val withSecret = CodingWorkspaceEngine.upsertFile(
            context = context,
            projectId = project.projectId,
            relativePath = ".env",
            content = "API_SECRET=should_never_export"
        ).getOrThrow()

        val exportBaos = ByteArrayOutputStream()
        val exportResult = CodingProjectZipManager.exportProjectToZip(withSecret, exportBaos)
        assertTrue("Export must exclude .env secret file", exportResult.excludedSecretFiles.contains(".env"))
        assertTrue("Export must include project files", exportResult.includedFiles >= 2)
        val manifest = JSONObject(exportResult.manifestJson)
        assertEquals("spark_coding_project_v1", manifest.getString("schema"))
        assertTrue(manifest.getJSONArray("files").length() >= 2)

        // Security test: Path traversal archive must throw UnsafeZipArchiveException
        val maliciousTraversalZip = buildCustomZip(mapOf("../evil.txt" to "pwned"))
        try {
            CodingProjectZipManager.inspectZipForImport(ByteArrayInputStream(maliciousTraversalZip), withSecret)
            fail("Path traversal ZIP must be rejected")
        } catch (_: UnsafeZipArchiveException) {
            // Expected
        }

        // Security test: Executable binaries (.dex / .jar) must be rejected cleanly
        val binaryZip = buildCustomZip(
            mapOf(
                "index.html" to "<h1>Updated</h1>",
                "payload.dex" to "binary",
                "lib.jar" to "binary"
            )
        )
        val binaryPreview = CodingProjectZipManager.inspectZipForImport(ByteArrayInputStream(binaryZip), withSecret)
        assertEquals(2, binaryPreview.rejectedEntries.size)
        assertFalse(binaryPreview.incomingFiles.containsKey("payload.dex"))
        assertFalse(binaryPreview.incomingFiles.containsKey("lib.jar"))

        // Diff, Conflict Preservation, Pre-Import Backup Snapshot & Rollback test
        // Modify local index.html after initial snapshot so incoming index.html triggers CONFLICT
        val edited = CodingWorkspaceEngine.upsertFile(
            context = context,
            projectId = withSecret.projectId,
            relativePath = "index.html",
            content = "<h1>Local User Manual Edit</h1>"
        ).getOrThrow()

        val modifiedArchiveZip = buildCustomZip(
            mapOf(
                "index.html" to "<h1>Incoming External Edit</h1>",
                "extra.js" to "console.log('added');"
            )
        )
        val diffPreview = CodingProjectZipManager.inspectZipForImport(ByteArrayInputStream(modifiedArchiveZip), edited)
        assertTrue(diffPreview.diffEntries.any { it.relativePath == "extra.js" && it.kind == DiffChangeKind.ADDED })
        assertTrue(diffPreview.diffEntries.any { it.relativePath == "index.html" && it.kind == DiffChangeKind.CONFLICT })

        val applied = CodingWorkspaceEngine.applyApprovedZipImport(
            context = context,
            preview = diffPreview,
            preserveConflicts = true
        ).getOrThrow()

        // Conflict was preserved, new file added, and backup snapshot created
        assertEquals("<h1>Local User Manual Edit</h1>", applied.files["index.html"]?.content)
        assertEquals("console.log('added');", applied.files["extra.js"]?.content)
        val preImportSnap = applied.snapshots.lastOrNull { it.label.startsWith("Pre-ZIP import backup") }
        assertNotNull("Applying ZIP import must create a recoverable backup snapshot", preImportSnap)

        // Rollback removes extra.js cleanly
        val rolledBack = CodingWorkspaceEngine.restoreSnapshot(context, applied.projectId, preImportSnap!!.snapshotId).getOrThrow()
        assertFalse("Rollback must revert added files from ZIP import", rolledBack.files.containsKey("extra.js"))
    }

    // -------------------------------------------------------------------------
    // PART 8 — GENUINE AUTOMATION HEALTH SCORE
    // -------------------------------------------------------------------------

    @Test
    fun automationHealthScore_neverFabricatesOnZeroRuns_andSurfacesFailuresHonestly() {
        val emptyReport = SparkAutomationsEngine.calculateHealthReport(history = emptyList(), automations = emptyList())
        assertNull("Health score must be null when 0 executions exist", emptyReport.scorePercent)
        assertEquals("No executions yet", emptyReport.statusLabel)
        assertEquals(0, emptyReport.evaluatedExecutions)

        val now = System.currentTimeMillis()
        val runs = listOf(
            AutomationRunRecord(
                automationId = "a1",
                automationName = "Morning Brief",
                triggerSummary = "Daily 8:00 AM",
                actionLabel = "Summarize",
                pluginSummary = "Spark AI",
                status = AutomationRunStatus.COMPLETED,
                resultSummary = "Brief delivered",
                startedAtMillis = now - 30_000,
                completedAtMillis = now - 25_000
            ),
            AutomationRunRecord(
                automationId = "a1",
                automationName = "Morning Brief",
                triggerSummary = "Daily 8:00 AM",
                actionLabel = "Summarize",
                pluginSummary = "Spark AI",
                status = AutomationRunStatus.COMPLETED,
                resultSummary = "Brief delivered",
                startedAtMillis = now - 20_000,
                completedAtMillis = now - 15_000
            ),
            AutomationRunRecord(
                automationId = "a2",
                automationName = "Inbox Digest",
                triggerSummary = "Gmail Check",
                actionLabel = "Draft Reply",
                pluginSummary = "Gmail",
                status = AutomationRunStatus.FAILED,
                resultSummary = "Network timeout",
                errorDetails = "HTTP 503 upstream unavailable",
                startedAtMillis = now - 10_000,
                completedAtMillis = now - 5_000
            )
        )

        val report = SparkAutomationsEngine.calculateHealthReport(history = runs, automations = emptyList())
        assertEquals(3, report.evaluatedExecutions)
        assertEquals(2, report.successfulRuns)
        assertEquals(1, report.failedRuns)
        assertEquals(66, report.scorePercent)
        assertEquals("Needs Attention", report.statusLabel)
        assertTrue(report.latestErrorSummary.orEmpty().contains("Inbox Digest"))
        assertTrue(report.latestErrorSummary.orEmpty().contains("HTTP 503"))
    }

    // -------------------------------------------------------------------------
    // PART 13 — OPTIONAL TRANSPARENT AI CALL ASSISTANT
    // -------------------------------------------------------------------------

    @Test
    fun callAssistant_disabledByDefault_requiresConsent_respectsOfflineAndPolicies() {
        CallAssistantStore.init(context)
        val initial = CallAssistantStore.config.value
        assertFalse("Call Assistant must be strictly disabled by default", initial.enabled)
        assertFalse("Secret audio recording must always be false", initial.retainAudioRecordings)

        // Attempting to enable without consent MUST fail safely
        CallAssistantStore.updateConfig(context) { it.copy(enabled = true, consentAccepted = false) }
        assertFalse("Cannot enable Call Assistant without explicit consent", CallAssistantStore.config.value.enabled)

        // Enable with explicit consent
        CallAssistantStore.updateConfig(context) {
            it.copy(
                consentAccepted = true,
                enabled = true,
                ownerDisplayName = "Digvijay",
                eligibleContactsPolicy = EligibleContactsPolicy.SELECTED_CONTACTS,
                eligibleContactNumbers = setOf("9876543210"),
                unknownCallerPolicy = UnknownCallerPolicy.SILENCE_UNKNOWN,
                language = CallAssistantLanguage.ENGLISH
            )
        }
        val activeCfg = CallAssistantStore.config.value
        assertTrue(activeCfg.enabled)
        assertFalse(activeCfg.retainAudioRecordings)
        assertTrue(activeCfg.buildTransparentDisclosureScript().contains("Spark"))
        assertTrue(activeCfg.buildTransparentDisclosureScript().contains("AI assistant"))

        val roleDeniedCaps = CallAssistantCapabilities(
            supportsCallScreeningRole = true,
            holdsCallScreeningRole = false,
            supportsLocalSpeechRecognition = true,
            supportsTextToSpeech = true,
            supportsOfflineConversationalModel = false,
            supportsTwoWayCallAudioRouting = false,
            isNetworkOnline = true
        )
        assertEquals(
            ScreenedCallDecision.BYPASSED_DISABLED,
            CallAssistantPolicyEngine.evaluateIncomingCall(activeCfg, roleDeniedCaps, "9876543210", isKnownContact = true)
        )

        val offlineCaps = roleDeniedCaps.copy(holdsCallScreeningRole = true, isNetworkOnline = false)
        assertEquals(
            ScreenedCallDecision.BYPASSED_OFFLINE_UNAVAILABLE,
            CallAssistantPolicyEngine.evaluateIncomingCall(activeCfg, offlineCaps, "9876543210", isKnownContact = true)
        )

        val onlineCaps = offlineCaps.copy(isNetworkOnline = true)
        // User manual answer always overrides
        assertEquals(
            ScreenedCallDecision.BYPASSED_DISABLED,
            CallAssistantPolicyEngine.evaluateIncomingCall(activeCfg, onlineCaps, "9876543210", isKnownContact = true, userAnsweredManually = true)
        )
        // Eligible selected contact -> screened
        assertEquals(
            ScreenedCallDecision.SCREENED_AND_NOTIFIED,
            CallAssistantPolicyEngine.evaluateIncomingCall(activeCfg, onlineCaps, "+91 98765-43210", isKnownContact = true)
        )
        // Non-selected contact -> normal ring
        assertEquals(
            ScreenedCallDecision.ALLOW_NORMAL_RING,
            CallAssistantPolicyEngine.evaluateIncomingCall(activeCfg, onlineCaps, "9999999999", isKnownContact = true)
        )
        // Unknown caller -> silenced per configured policy
        assertEquals(
            ScreenedCallDecision.SILENCED_UNKNOWN,
            CallAssistantPolicyEngine.evaluateIncomingCall(activeCfg, onlineCaps, "8001112222", isKnownContact = false)
        )

        // Urgent keyword detection
        assertTrue(CallAssistantPolicyEngine.isUrgentMessage("This is an emergency at the hospital, call back ASAP!"))
        assertFalse(CallAssistantPolicyEngine.isUrgentMessage("Just checking in about tomorrow's lunch."))

        // Records deletion & full revocation
        CallAssistantStore.appendRecord(
            context,
            CallAssistantMessageRecord(
                callerDisplay = "Test Caller",
                decision = ScreenedCallDecision.SCREENED_AND_NOTIFIED,
                summary = "Callback requested"
            )
        )
        assertEquals(1, CallAssistantStore.records.value.size)
        CallAssistantStore.deleteAllRecords(context)
        assertTrue(CallAssistantStore.records.value.isEmpty())

        CallAssistantStore.revokeAndDisable(context)
        assertFalse(CallAssistantStore.config.value.enabled)
        assertTrue(CallAssistantStore.config.value.eligibleContactNumbers.isEmpty())

        // Verify Settings Search indexes Call Assistant properly
        val searchHits = SettingsSearchRegistry.search("call assistant")
        assertTrue(searchHits.any { it.destination == SettingsDestination.CALL_ASSISTANT })
    }

    private fun buildCustomZip(entries: Map<String, String>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            entries.forEach { (name, content) ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }
}
