package com.example

import androidx.test.core.app.ApplicationProvider
import com.example.data.chat.ChatErrorClassifier
import com.example.data.gemini.*
import com.example.data.taskspine.SparkTaskEventRecord
import com.example.data.taskspine.SparkTaskSpineClient
import com.example.data.vibe.VibeProjectStore
import com.example.ui.screens.coding.*
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.SocketTimeoutException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SparkStudioProtocolTest {
    @Test fun githubLinksStayOnTheExpectedOriginAndNamesCannotInjectIntoTheStarter() {
        val good = "https://github.com/login/device"
        assertEquals(good, checkedGitHubUrl(good))
        for (bad in listOf("http://github.com/x", "https://github.com.attacker.invalid/", "https://user@github.com/x",
            "https://github.com/a/../b", "https://github.com/a%2Fb", "intent://github.com/")) {
            assertTrue(runCatching { checkedGitHubUrl(bad) }.isFailure)
        }
        val context: android.content.Context = ApplicationProvider.getApplicationContext()
        val code = context.assets.open("spark-android.json").bufferedReader().use { it.readText() }
        val id = java.util.UUID.randomUUID().toString()
        val project = androidStarter(code, id, "Sky Notes")
        assertTrue(project.getString("app/build.gradle.kts").contains("dev.spark.starter.a"))
        assertTrue(project.getString("app/src/main/res/values/strings.xml").contains("Sky Notes"))
        assertTrue(runCatching { androidStarter(code, id, "X</string>") }.isFailure)
        project.keys().forEach { path -> validateStudioPath(path); screenStudioText(project.getString(path)) }
    }
    private fun frame(seq: Long, id: String = "task") = SparkTaskEventRecord.fromSseFrame(
        null, null, JSONObject().put("taskId", id).put("eventId", "e$seq").put("sequenceNumber", seq)
            .put("timestamp", 1735000999L).put("status", "running").put("actor", "Primary")
            .put("stage", "implement").put("eventType", "file.modified")
            .put("payload", JSONObject().put("message", "index.html").put("tool", "apply_patch")).toString(),
        "owner", "task")!!

    @Test fun orderedReplaySurvivesReconnectAndRejectsWrongTask() {
        val first = frame(1)
        assertEquals("file.modified", first.eventType)
        assertEquals("apply_patch", first.toolName)
        assertEquals("implement", first.stageLabel)
        assertEquals("index.html", first.message)
        assertEquals(1735000999L, first.createdAtMs)
        val active = StudioTimeline("task", "owner").reduce(first)
        assertSame(active, active.reduce(first))
        assertSame(active, active.reduce(frame(2, "other")))
        assertSame(active, active.reduce(frame(2).copy(uid = "different")))
        assertThrows(MissingStudioEvent::class.java) { active.reduce(frame(3)) }
        val replay = SparkTaskSpineClient.parseSseLines(
            sequenceOf(": heartbeat", "") + first.toSseFrame().lineSequence() +
                frame(2).toSseFrame().lineSequence() + frame(3).toSseFrame().lineSequence(),
            "owner", "task", afterSequence = 1)
        val next = replay.fold(active, StudioTimeline::reduce)
        assertEquals(listOf(1L,2L,3L), next.events.map { it.sequence })
        assertEquals(3L, next.lastEdit)
        assertEquals("running", next.events.last().status)
    }

    @Test fun progressUsesOnlyWeightedActualTasksAndElapsedUsesWorkerTime() {
        val json = JSONObject("""{"taskId":"t","projectId":"p","name":"Demo","status":"running","stage":"implement",
            "modelId":"m","seq":12,"prompt":"build","runMs":300,"runningSince":1000,"tasks":[]}""")
        assertNull(StudioTask.parse(json).progress)
        json.put("tasks", JSONArray("""[{"key":"a","title":"One","weight":2,"status":"done"},
            {"key":"b","title":"Two","weight":8,"status":"pending"}]"""))
        val progress = StudioTask.parse(json)
        assertEquals(.2f, progress.progress!!, .0001f)
        assertEquals(1000L, progress.duration(1700L))
        assertEquals(1, progress.done)
        json.put("status", "partial").put("activeWorkers", 0)
            .put("verification", JSONObject("""{"pending":["Lint unavailable"],"verifiedChecks":3}"""))
        val complete = StudioTask.parse(json)
        assertEquals(300L, complete.duration(999999L))
        assertEquals(0, complete.activeWorkers)
        assertEquals(listOf("Lint unavailable"), complete.pendingChecks)
        assertEquals(3, complete.passedTests)
    }

    @Test fun repeatedStartAfterProcessRecreationReusesBothIdsWithoutStoringPromptOrFiles() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val prefs = context.getSharedPreferences("studio.retry.test", android.content.Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        fun payload() = JSONObject().put("prompt", "start a private draft").put("files", JSONObject().put("a.js", "const demo = 2"))
        val original = payload()
        val id = prepareStudioRequest(prefs, "owner", original, "first", true)
        val retry = payload()
        assertEquals(id, prepareStudioRequest(prefs, "owner", retry, "second", true))
        assertEquals(original.toString(), retry.toString())
        assertFalse(prefs.all.toString().contains("private draft"))
        assertFalse(prefs.all.toString().contains("const demo"))
        assertNotEquals(id, prepareStudioRequest(prefs, "other", payload(), "second", true))
        assertNotEquals(id, prepareStudioRequest(prefs, "owner", payload(), "second", false))
    }

    @Test fun githubCommandsRequireASeparateActionAndAnAndroidProject() {
        assertEquals("demo", StudioCommand.parse("/apk demo")!!.argument)
        assertTrue(StudioCommand.parse("/github")!!.github)
        assertEquals("Blue Sky",StudioCommand.parse("/android Blue Sky")!!.argument)
        assertNull(StudioCommand.parse("Explain /apk"))
        assertNull(StudioCommand.parse("/repo org/other"))
        assertNull(StudioCommand.parse("/apk\nextra instruction"))
        assertTrue(requiresActionsConsent("create", true, emptyList()))
        assertTrue(requiresActionsConsent("push", false, listOf("ci.yml")))
        assertFalse(requiresActionsConsent("create", false, emptyList()))
        assertFalse(mapOf("settings.gradle" to "").hasAndroidAppModule())
        assertTrue(mapOf("settings.gradle.kts" to "", "app/build.gradle" to "").hasAndroidAppModule())
    }

    @Test fun modelRequiresWorkerHealthExactIdentityAndIndependentReviewer() {
        val primary = developmentModels.keys.first()
        val entries = JSONArray().put(JSONObject().put("id",primary).put("enabled",true).put("paid",false))
        val json = JSONObject().put("worker", true).put("models",entries).put("qaCap",.05)
        assertFalse(StudioCatalog.parse(json).ready(primary))
        json.put("optionalQa",true)
        assertTrue(StudioCatalog.parse(json).ready(primary, requestQa = false))
        assertFalse(StudioCatalog.parse(json).ready(primary, requestQa = true))
        json.remove("optionalQa")
        entries.put(JSONObject().put("id", META_ID).put("enabled",true).put("paid",true))
        assertTrue(StudioCatalog.parse(json).ready(primary))
        assertFalse(StudioCatalog.parse(json).ready(META_ID))
        assertFalse(StudioCatalog.parse(json).ready("other"))
        json.put("worker",false)
        assertFalse(StudioCatalog.parse(json).ready(primary))
        json.put("worker",true)
        entries.getJSONObject(0).put("paid",true)
        assertFalse(StudioCatalog.parse(json).ready(primary))
    }

    @Test fun cloudExportsRequireIntegrityAndCredentialsAreCaughtBeforeUpload() {
        val bytes = "abc".toByteArray()
        val digest = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
        SparkTaskSpineClient.verifyStudioArtifact(bytes, digest)
        assertThrows(SparkTaskSpineClient.StudioHttpException::class.java) {
            SparkTaskSpineClient.verifyStudioArtifact("changed".toByteArray(), digest)
        }
        assertThrows(SparkTaskSpineClient.StudioHttpException::class.java) {
            SparkTaskSpineClient.verifyStudioArtifact(bytes, null)
        }
        screenStudioText("fun welcome() = \"Hi\"")
        assertThrows(StudioInputError::class.java) { screenStudioText("Bearer " + "x".repeat(45)) }
        assertThrows(StudioInputError::class.java) { screenStudioText("client_secret = \"test-value\"") }
        assertThrows(StudioInputError::class.java) { screenStudioText("private@example.invalid") }
    }

    @Test fun urlAndCloudPathsRejectUnsafeInputs() {
        listOf("http://example.org", "https://admin@example.org", "https://127.0.0.1",
            "https://localhost", "https://169.254.169.254", "https://example.org/?token=1",
            "https://2130706433", "https://0x7f000001", "https://studio.local", "https://metadata.google.internal",
            "https://[::1]", "https://studio.example.org:8443", "https://example.org/foo/../../admin", "https://example.org#bad").forEach {
            assertNull(it, SparkTaskSpineClient.validatedStudioUrl(it))
        }
        assertEquals("https://studio.example.org", SparkTaskSpineClient.validatedStudioUrl("https://studio.example.org/"))
        listOf("../x","/bin", "google-services.json","app/.env", "id_rsa", "build/key", "secret.json",
            "private@example.invalid/file.kt", "src/.config/name", "tool.cmd", "test\nnew.txt", "password.json",
            "folder//example", "example.txt ", "x".repeat(101)).forEach {
            assertThrows(StudioInputError::class.java) { validateStudioPath(it) }
        }
        assertEquals("app/Main.kt",validateStudioPath("app/Main.kt"))
    }

    @Test fun noBundledProviderOrOAuthSecretsAndGemini25Retained() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        assertTrue(GeminiKeyManager(context).getOrderedAvailableKeys().isEmpty())
        assertFalse(BuildConfig::class.java.declaredFields.any { Regex("KEY|TOKEN|SECRET").containsMatchIn(it.name) })
        SparkAiModel.entries.forEach { assertEquals("gemini-2.5-flash-lite", it.firebasePrimaryModel) }
        assertFalse(SparkChatRelay.eligible("Spark. " + SparkChatFailure.Reason.SAFETY.detail))
    }

    @Test fun onlyThinkingValidationCanRetryAndProviderOutputStaysPrivate() {
        val failure = SparkChatFailure.from(Exception("HTTP 403 PERMISSION_DENIED private diagnostic payload"))
        assertEquals(SparkChatFailure.Reason.ACCESS, failure.reason)
        val visible = ChatErrorClassifier.toCleanInlineMessage(null, failure)
        assertFalse(visible.contains("private diagnostic"))
        assertTrue(visible.contains("Firebase AI access"))
        assertEquals(SparkChatFailure.Reason.SAFETY, SparkChatFailure.from(Exception("SAFETY blocked")).reason)
        assertEquals(SparkChatFailure.Reason.QUOTA, SparkChatFailure.from(Exception("429")).reason)
        assertEquals(SparkChatFailure.Reason.MODEL, SparkChatFailure.from(Exception("404")).reason)
        assertEquals(SparkChatFailure.Reason.TIMEOUT, SparkChatFailure.from(SocketTimeoutException()).reason)
        assertTrue(SparkChatFailure.retryWithoutThinking(Exception("400 invalid thinking_budget")))
        assertFalse(SparkChatFailure.retryWithoutThinking(Exception("403 AppCheck thinking")))
        assertFalse(SparkChatFailure.retryWithoutThinking(Exception("400 invalid file")))
    }

    @Test fun sourceZipImportLimitsExpansionAndDropsCredentialsAndBinaryData() {
        fun archive(vararg pairs: Pair<String, String>): ByteArrayInputStream {
            val output = ByteArrayOutputStream()
            ZipOutputStream(output).use { zip ->
                pairs.forEach { (name, value) ->
                    zip.putNextEntry(ZipEntry(name)); zip.write(value.toByteArray()); zip.closeEntry()
                }
            }
            return ByteArrayInputStream(output.toByteArray())
        }
        val clean = VibeProjectStore.parseZipFiles(archive("src/main.js" to "hello\r\n", ".env" to "private",
            "google-services.json" to "private", "img.png" to "binary", "ignore" to "\u0000", "../outside" to "unsafe"))
        assertEquals(mapOf("src/main.js" to "hello\n"), clean)
        val repo = VibeProjectStore.parseZipFiles(archive(
            "sample-main/index.html" to "web", "sample-main/src/app.js" to "js",
            "sample-main/.gitignore" to "out", "sample-main/.git/config" to "omit",
            "sample-main/.idea/workspace.xml" to "omit", "sample-main/node_modules/lib/x.js" to "omit"
        ))
        assertEquals(mapOf("index.html" to "web","src/app.js" to "js",".gitignore" to "out"), repo)
        val original = VibeProjectStore.parseZipFiles(archive(
            "spark-manifest.json" to "{}", "web/index.html" to "unchanged"
        ))
        assertEquals(mapOf("web/index.html" to "unchanged"), original)
        assertThrows(IllegalArgumentException::class.java) {
            VibeProjectStore.parseZipFiles(archive("file" to "x","File/nested" to "y"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            VibeProjectStore.parseZipFiles(archive("big" to "x".repeat(1024 * 1024 + 1)))
        }
        assertThrows(IllegalArgumentException::class.java) {
            VibeProjectStore.parseZipFiles(archive("a" to "1","A" to "2"))
        }
        assertThrows(StudioInputError::class.java) { ByteArrayInputStream(ByteArray(21)).studioRead(20) }
    }

    @Test fun treeOpensOnlySelectedFoldersAndKeepsDeletedEntries() {
        val paths = setOf("app/src/A.kt", "app/src/B.kt", "index.html")
        assertEquals(listOf("app", "index.html"), fileTree(paths, emptySet()).map { it.path })
        assertEquals(5, fileTree(paths, setOf("app","app/src")).size)
        val data = StudioFiles.parse(JSONObject("""{"files":{},"changes":[{"kind":"deleted","path":"gone.txt","patch":"-line","added":0,"removed":1}],"sequenceNumber":5}"""))
        assertEquals("deleted", data.changes["gone.txt"]?.kind)
        assertEquals(LogLevel.ERROR, classifyOutput("e: Compilation failed"))
        assertEquals(LogLevel.WARN, classifyOutput("warning: unused"))
        assertEquals(LogLevel.INFO, classifyOutput("7 passed"))
    }
}
