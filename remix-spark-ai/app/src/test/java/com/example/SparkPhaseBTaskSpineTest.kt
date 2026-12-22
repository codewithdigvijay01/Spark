package com.example

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.engine.ActivityEventEngine
import com.example.data.local.SparkDatabase
import com.example.data.taskspine.RemoteTaskCreateRequest
import com.example.data.taskspine.SparkArtifactKind
import com.example.data.taskspine.SparkBackendAvailability
import com.example.data.taskspine.SparkTaskEventType
import com.example.data.taskspine.SparkTaskSpine
import com.example.data.taskspine.SparkTaskSpineClient
import com.example.data.taskspine.SparkTaskState
import com.example.data.taskspine.SparkTaskType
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
 * Step 2 (Phase B — Spark Core Shared Task Spine) verification suite:
 * 1. Lossless MIGRATION_10_11 creating spark_tasks, spark_task_events, spark_task_artifacts & indices.
 * 2. Idempotent task creation + strict multi-user uid isolation.
 * 3. Strictly monotonic sequence numbers & cursor-based replay across process restart.
 * 4. SHA-256 artifact store + snapshot hydration.
 * 5. Terminal cancellation invariants (cancelled tasks cannot silently revert to RUNNING).
 * 6. Crash/process-kill recovery (in-flight tasks -> PAUSED with canRetry = true).
 * 7. SSE frame round-trip parsing + truthful UNAVAILABLE backend status when unconfigured.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SparkPhaseBTaskSpineTest {

    private lateinit var context: Context
    private lateinit var testDb: SparkDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        SparkTaskSpine.clearMemoryCacheForTest()
        SparkTaskSpineClient.setConfiguredEndpoint(context, null)
        testDb = Room.inMemoryDatabaseBuilder(context, SparkDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        SparkDatabase.setTestInstance(testDb)
    }

    @After
    fun tearDown() {
        SparkTaskSpine.clearMemoryCacheForTest()
        SparkDatabase.setTestInstance(null)
        testDb.close()
    }

    @Test
    fun `MIGRATION_10_11 creates all three Task Spine tables and exact indices cleanly`() {
        val helperConfig = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(null)
            .callback(object : SupportSQLiteOpenHelper.Callback(10) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL("CREATE TABLE `legacy_marker` (`id` TEXT NOT NULL PRIMARY KEY)")
                    db.execSQL("INSERT INTO `legacy_marker` (`id`) VALUES ('keep_me')")
                }
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()

        val openHelper = FrameworkSQLiteOpenHelperFactory().create(helperConfig)
        val sqliteDb = openHelper.writableDatabase
        try {
            SparkDatabase.MIGRATION_10_11.migrate(sqliteDb)

            // Existing v10 data remains untouched
            sqliteDb.query("SELECT id FROM legacy_marker").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("keep_me", c.getString(0))
            }

            fun indexNames(table: String): Set<String> {
                val out = mutableSetOf<String>()
                sqliteDb.query("PRAGMA index_list(`$table`)").use { c ->
                    while (c.moveToNext()) out.add(c.getString(1))
                }
                return out
            }

            val taskIdx = indexNames("spark_tasks")
            assertTrue(taskIdx.contains("index_spark_tasks_uid_updatedAtMs"))
            assertTrue(taskIdx.contains("index_spark_tasks_uid_conversationId_updatedAtMs"))
            assertTrue(taskIdx.contains("index_spark_tasks_uid_idempotencyKey"))
            assertTrue(taskIdx.contains("index_spark_tasks_uid_state"))

            val eventIdx = indexNames("spark_task_events")
            assertTrue(eventIdx.contains("index_spark_task_events_taskId_sequence"))
            assertTrue(eventIdx.contains("index_spark_task_events_uid_taskId_sequence"))

            val artifactIdx = indexNames("spark_task_artifacts")
            assertTrue(artifactIdx.contains("index_spark_task_artifacts_uid_taskId_createdAtMs"))
            assertTrue(artifactIdx.contains("index_spark_task_artifacts_uid_kind"))
        } finally {
            openHelper.close()
        }
    }

    @Test
    fun `idempotency deduplicates double triggers per user while isolating different accounts`() = runBlocking {
        val first = SparkTaskSpine.createOrResumeTask(
            context = context,
            conversationId = "conv_1",
            type = SparkTaskType.VIBE_CODING,
            title = "Build portfolio site",
            idempotencyKey = "idem_portfolio_1",
            uid = "uid_alice"
        )
        val duplicate = SparkTaskSpine.createOrResumeTask(
            context = context,
            conversationId = "conv_1",
            type = SparkTaskType.VIBE_CODING,
            title = "Build portfolio site",
            idempotencyKey = "idem_portfolio_1",
            uid = "uid_alice"
        )
        assertEquals("Same user + idempotencyKey must resume existing task", first.taskId, duplicate.taskId)

        val bobTask = SparkTaskSpine.createOrResumeTask(
            context = context,
            conversationId = "conv_1",
            type = SparkTaskType.VIBE_CODING,
            title = "Build portfolio site",
            idempotencyKey = "idem_portfolio_1",
            uid = "uid_bob"
        )
        assertFalse("Different users must never share task IDs", first.taskId == bobTask.taskId)

        // Multi-user snapshot isolation
        assertNotNull(SparkTaskSpine.loadSnapshot(context, first.taskId, uid = "uid_alice"))
        assertNull(SparkTaskSpine.loadSnapshot(context, first.taskId, uid = "uid_bob"))
    }

    @Test
    fun `events keep strictly monotonic sequence numbers and replay cleanly after restart`() = runBlocking {
        val task = SparkTaskSpine.createOrResumeTask(
            context = context,
            conversationId = "conv_research",
            type = SparkTaskType.WEB_RESEARCH,
            title = "Compare EV battery density 2026",
            uid = "uid_alice"
        )
        SparkTaskSpine.transitionState(
            context = context,
            taskId = task.taskId,
            newState = SparkTaskState.RUNNING,
            activeStageLabel = "Searching primary sources",
            uid = "uid_alice"
        )
        SparkTaskSpine.appendEvent(
            context = context,
            taskId = task.taskId,
            type = SparkTaskEventType.TOOL_CALL,
            stageLabel = "Web Search",
            toolName = "web_search",
            message = "Querying peer-reviewed EV battery benchmarks",
            uid = "uid_alice"
        )
        val artifact = SparkTaskSpine.recordArtifact(
            context = context,
            taskId = task.taskId,
            kind = SparkArtifactKind.SCREENSHOT_IMAGE,
            title = "Benchmark table screenshot",
            pathOrUrl = "/tmp/bench.png",
            mimeType = "image/png",
            rawBytesForHash = byteArrayOf(1, 2, 3, 4),
            uid = "uid_alice"
        )
        assertEquals(64, artifact.sha256Checksum.length)
        assertEquals(4L, artifact.byteSize)

        // Simulate app process restart by wiping in-memory caches completely
        SparkTaskSpine.clearMemoryCacheForTest()

        // Appending after restart must continue strictly after persisted max sequence!
        val postRestartEvent = SparkTaskSpine.appendEvent(
            context = context,
            taskId = task.taskId,
            type = SparkTaskEventType.TOOL_RESULT,
            stageLabel = "Synthesis",
            message = "Resumed after restart",
            uid = "uid_alice"
        )
        assertEquals(5L, postRestartEvent.sequence)

        val replayedAll = SparkTaskSpine.replayEventsAfter(context, task.taskId, afterSequence = 0L, uid = "uid_alice")
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L), replayedAll.map { it.sequence })

        val replayedTail = SparkTaskSpine.replayEventsAfter(context, task.taskId, afterSequence = 3L, uid = "uid_alice")
        assertEquals(listOf(4L, 5L), replayedTail.map { it.sequence })

        val snapshot = SparkTaskSpine.loadSnapshot(context, task.taskId, uid = "uid_alice")
        assertNotNull(snapshot)
        assertEquals(5, snapshot!!.events.size)
        assertEquals(1, snapshot.artifacts.size)
        assertEquals(SparkArtifactKind.SCREENSHOT_IMAGE, snapshot.artifacts.first().kind)
    }

    @Test
    fun `cancellation enforces terminal invariant and startup recovery pauses interrupted tasks`() = runBlocking {
        val cancelTarget = SparkTaskSpine.createOrResumeTask(
            context = context,
            conversationId = "conv_cancel",
            type = SparkTaskType.VIBE_CODING,
            title = "Long build task",
            uid = "uid_alice"
        )
        SparkTaskSpine.transitionState(context, cancelTarget.taskId, SparkTaskState.RUNNING, uid = "uid_alice")

        val cancelled = SparkTaskSpine.cancelTask(context, cancelTarget.taskId, reason = "User tapped Stop", uid = "uid_alice")
        assertEquals(SparkTaskState.CANCELLED, cancelled?.state)
        assertTrue(SparkTaskSpine.isCancelled(cancelTarget.taskId))
        assertTrue(ActivityEventEngine.isTaskCancelled(cancelTarget.taskId))

        // Stale RUNNING update after cancel MUST be ignored
        val attemptedResume = SparkTaskSpine.transitionState(
            context = context,
            taskId = cancelTarget.taskId,
            newState = SparkTaskState.RUNNING,
            activeStageLabel = "Stale worker update",
            uid = "uid_alice"
        )
        assertEquals(SparkTaskState.CANCELLED, attemptedResume?.state)

        // Create an interrupted in-flight task and a completed task, then simulate startup recovery
        val interrupted = SparkTaskSpine.createOrResumeTask(
            context = context,
            conversationId = "conv_crash",
            type = SparkTaskType.WEB_RESEARCH,
            title = "Interrupted research",
            uid = "uid_alice"
        )
        SparkTaskSpine.transitionState(context, interrupted.taskId, SparkTaskState.RUNNING, uid = "uid_alice")

        val completed = SparkTaskSpine.createOrResumeTask(
            context = context,
            conversationId = "conv_done",
            type = SparkTaskType.CHAT,
            title = "Completed chat",
            uid = "uid_alice"
        )
        SparkTaskSpine.transitionState(context, completed.taskId, SparkTaskState.COMPLETED, uid = "uid_alice")

        SparkTaskSpine.clearMemoryCacheForTest()
        val recovered = SparkTaskSpine.recoverInterruptedTasksOnStartup(context, uid = "uid_alice")
        assertEquals(listOf(interrupted.taskId), recovered.map { it.taskId })
        assertEquals(SparkTaskState.PAUSED, recovered.first().state)
        assertTrue(recovered.first().canRetry)

        val completedSnap = SparkTaskSpine.loadSnapshot(context, completed.taskId, uid = "uid_alice")
        assertEquals(SparkTaskState.COMPLETED, completedSnap?.task?.state)
    }

    @Test
    fun `SSE frame codec round-trips cleanly and unconfigured backend reports UNAVAILABLE honestly`() = runBlocking {
        val task = SparkTaskSpine.createOrResumeTask(
            context = context,
            conversationId = "conv_sse",
            type = SparkTaskType.VIBE_CODING,
            title = "SSE codec check",
            uid = "uid_alice"
        )
        val ev2 = SparkTaskSpine.appendEvent(
            context = context,
            taskId = task.taskId,
            type = SparkTaskEventType.STEP_STARTED,
            stageLabel = "Build",
            actor = "cloud_sandbox",
            toolName = "npm_build",
            message = "Running npm run build",
            uid = "uid_alice"
        )

        val rawStream = buildString {
            appendLine(": heartbeat keepalive")
            appendLine()
            append(ev2.toSseFrame())
            appendLine("id: 3")
            appendLine("event: task.completed")
            appendLine("data: {\"taskId\":\"${task.taskId}\",\"sequence\":3,\"type\":\"task.completed\",\"stageLabel\":\"Done\",\"message\":\"Build succeeded\"}")
            appendLine()
            appendLine("data: {malformed-json-ignored")
            appendLine()
        }

        val parsedAll = SparkTaskSpineClient.parseSseLines(
            lines = rawStream.lineSequence(),
            uid = "uid_alice",
            taskId = task.taskId,
            afterSequence = 0L
        )
        assertEquals(2, parsedAll.size)
        assertEquals(2L, parsedAll[0].sequence)
        assertEquals(SparkTaskEventType.STEP_STARTED, parsedAll[0].type)
        assertEquals("Running npm run build", parsedAll[0].message)
        assertEquals(3L, parsedAll[1].sequence)
        assertEquals(SparkTaskEventType.TASK_COMPLETED, parsedAll[1].type)

        val parsedAfter2 = SparkTaskSpineClient.parseSseLines(
            lines = rawStream.lineSequence(),
            uid = "uid_alice",
            taskId = task.taskId,
            afterSequence = 2L
        )
        assertEquals(listOf(3L), parsedAfter2.map { it.sequence })

        // Unconfigured backend MUST report UNAVAILABLE honestly
        assertEquals(SparkBackendAvailability.UNAVAILABLE, SparkTaskSpineClient.availability(context))
        val remoteRes = SparkTaskSpineClient.createRemoteTask(
            context = context,
            request = RemoteTaskCreateRequest(
                taskId = task.taskId,
                conversationId = "conv_sse",
                type = SparkTaskType.VIBE_CODING,
                prompt = "Build React app",
                idempotencyKey = "idem_remote_1"
            )
        )
        assertEquals(SparkBackendAvailability.UNAVAILABLE, remoteRes.availability)
        assertFalse(remoteRes.isSuccess)
    }
}
