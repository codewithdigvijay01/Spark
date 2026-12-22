package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.SparkDatabase
import com.example.data.local.VibeCheckpointEntity
import com.example.data.repository.OperationType
import com.example.data.repository.handleFirestoreError
import com.example.data.vibe.VibeBuildWorkspaceProject
import com.example.data.vibe.VibeProjectStore
import com.google.firebase.firestore.FirebaseFirestoreException
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SparkStudioStorageTest {
    private lateinit var context: Context
    private lateinit var db: SparkDatabase
    private val id = "studio_" + UUID.randomUUID()
    private val store = VibeProjectStore

    @Before fun init() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, SparkDatabase::class.java).allowMainThreadQueries().build()
        SparkDatabase.setTestInstance(db)
    }

    @After fun close() {
        store.projectDir(context, id).deleteRecursively()
        SparkDatabase.setTestInstance(null)
        db.close()
    }

    @Test fun projectPickerSkipsSnapshotsAndLargeUnicodeCheckpointRestoresPrecisely() = runBlocking {
        val files = mapOf(
            "index.html" to "बनाएँ".repeat(56_000),
            "js/app.js" to "𝟠".repeat(216_000),
            "css/main.css" to "é".repeat(430_000),
            ".gitignore" to "node_modules/\n"
        )
        val initial = VibeBuildWorkspaceProject(id, "Local project", files = files)
        store.saveProjectState(context, initial)
        val checkpoint = store.createCheckpoint(context, id, "Baseline", 1, emptyMap(), files)
        assertEquals(id, store.listProjectRefs(context).single().projectId)
        assertNull(store.checkpointFiles(context, "other", checkpoint.checkpointId))
        val summary = store.loadProject(context, id, metadataOnly = true)!!
        assertTrue(summary.checkpoints.single().filesSnapshot.isEmpty())
        assertEquals(files, summary.files)
        assertEquals(files, store.checkpointFiles(context, id, checkpoint.checkpointId))
        store.saveSingleFileWithVersion(context, id, "index.html", "edited")
        store.deleteSingleFile(context, id, "css/main.css")
        assertFalse("css/main.css" in store.readDiskFiles(context, id))
        val restored = store.restoreCheckpoint(context, id, checkpoint.checkpointId, metadataOnly = true)!!
        assertEquals(files, restored.files)
        assertEquals(files, store.readDiskFiles(context, id))
        assertEquals(files, store.loadProject(context, id)!!.checkpoints.single().filesSnapshot)
    }

    @Test fun invalidCheckpointDoesNotRemoveExistingProjectFiles() = runBlocking {
        val original = mapOf("main.txt" to "Keep this")
        store.saveProjectState(context, VibeBuildWorkspaceProject(id, "Preserve", files = original))
        val dao = db.vibeBuildDao()
        for (bad in listOf("not JSON", """{"valid.txt":"no","../outside":"no"}""", """{"text.txt":5}""")) {
            dao.insertCheckpoint(VibeCheckpointEntity("broken", id, "Invalid", 1, filesSnapshotJson = bad))
            assertTrue(runCatching { store.restoreCheckpoint(context, id, "broken") }.isFailure)
            assertEquals(original, store.readDiskFiles(context, id))
        }
        assertNull(store.restoreCheckpoint(context, id, "missing"))
    }

    @Test fun firestoreDiagnosticKeepsOnlyTheOperationAndTypedErrorCode() {
        val detail = "private@example.invalid users/hidden-user/sessions/hidden-message"
        val cause = FirebaseFirestoreException(detail, FirebaseFirestoreException.Code.PERMISSION_DENIED)
        val message = handleFirestoreError(Exception(detail, cause), OperationType.GET, "users/hidden-user")
        assertTrue(message.contains("PERMISSION_DENIED"))
        assertFalse(message.contains("hidden"))
        assertFalse(message.contains("@"))
        val item = ShadowLog.getLogsForTag("FirestoreError").last()
        assertEquals(message, item.msg)
        assertNull(item.throwable)
    }
}
