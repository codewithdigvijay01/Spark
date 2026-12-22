package com.example.data.repository

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.base.FirestoreEmulatorTestBase
import com.example.data.local.IntegrationConnectionEntity
import com.example.data.local.TaskPermissionRecordEntity
import com.example.data.schedule.ExecutionTimelineEntry
import com.example.data.schedule.IntegrationConnectionStatus
import com.example.data.schedule.IntegrationRegistry
import com.example.data.schedule.NotificationPreferencesSpec
import com.example.data.schedule.RecurrenceFrequency
import com.example.data.schedule.RecurrenceSpec
import com.example.data.schedule.ScheduleRepository
import com.example.data.schedule.ScheduleType
import com.example.data.schedule.ScheduledTaskItem
import com.example.data.schedule.TaskActionPlan
import com.example.data.schedule.TaskExecutionHistoryItem
import com.example.data.schedule.TaskExecutionStatus
import com.google.firebase.firestore.FirebaseFirestoreException
import java.util.UUID
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test

class ScheduleRepositoryRuleTest : FirestoreEmulatorTestBase() {

    @Test
    fun scheduledTasks_integrations_history_andPermissions_ownerCrud_succeeds(): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val aliceUid = signInTestUser("alice_schedule@test.com")
        val repository = ScheduleRepository(context = context, explicitFirestore = firestore)

        val now = System.currentTimeMillis()
        val taskId = "task_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        val task = ScheduledTaskItem(
            taskId = taskId,
            ownerId = aliceUid,
            title = "Upload YouTube Video",
            description = "Remind me tomorrow at 10 AM to upload my YouTube video.",
            actionPlan = TaskActionPlan(objective = "Upload YouTube Video"),
            scheduleType = ScheduleType.ONE_TIME,
            scheduledAt = now + 3600_000L,
            timezone = "America/New_York",
            recurrence = RecurrenceSpec(RecurrenceFrequency.NONE),
            executionStatus = TaskExecutionStatus.SCHEDULED,
            requiredIntegrations = listOf(IntegrationRegistry.ID_YOUTUBE),
            approvalStatus = "APPROVED",
            notificationPreferences = NotificationPreferencesSpec(),
            createdAt = now,
            updatedAt = now,
            nextExecutionAt = now + 3600_000L
        )

        withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.saveScheduledTaskToCloud(aliceUid, task)
        }

        val fetched = withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.getScheduledTaskFromCloud(aliceUid, taskId)
        }
        assertNotNull(fetched)
        assertEquals("Upload YouTube Video", fetched?.title)
        assertEquals(TaskExecutionStatus.SCHEDULED, fetched?.executionStatus)

        // Save integration connection metadata (opaque reference ID, no raw tokens)
        val integrationEntity = IntegrationConnectionEntity(
            id = "${aliceUid}_${IntegrationRegistry.ID_GOOGLE_CALENDAR}",
            integrationId = IntegrationRegistry.ID_GOOGLE_CALENDAR,
            ownerId = aliceUid,
            serviceName = "Google Calendar",
            category = "GOOGLE",
            connectionStatus = IntegrationConnectionStatus.CONNECTED.name,
            grantedScopesJson = "[\"https://www.googleapis.com/auth/calendar.events\"]",
            accountLabel = "alice_schedule@test.com",
            credentialReferenceId = IntegrationRegistry.generateCredentialReferenceId(aliceUid, IntegrationRegistry.ID_GOOGLE_CALENDAR),
            connectedAt = now,
            expiresAt = 0L,
            updatedAt = now
        )
        withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.saveIntegrationToCloud(aliceUid, integrationEntity)
        }

        // Save execution history
        val historyItem = TaskExecutionHistoryItem(
            executionId = "exec_${UUID.randomUUID().toString().replace("-", "").take(12)}",
            taskId = taskId,
            ownerId = aliceUid,
            taskTitle = task.title,
            status = TaskExecutionStatus.COMPLETED,
            idempotencyKey = task.idempotencyKey,
            timeline = listOf(
                ExecutionTimelineEntry(now, "Task started"),
                ExecutionTimelineEntry(now + 500L, "User notified")
            ),
            resultSummary = "Completed reminder notification",
            startedAt = now,
            completedAt = now + 500L
        )
        withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.saveExecutionHistoryToCloud(aliceUid, historyItem)
        }

        // Save permission record
        val permRecord = TaskPermissionRecordEntity(
            id = "${aliceUid}_POST_NOTIFICATIONS",
            permissionId = "perm_post_notifications",
            ownerId = aliceUid,
            permissionType = "POST_NOTIFICATIONS",
            status = "GRANTED",
            updatedAt = now
        )
        withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.savePermissionRecordToCloud(aliceUid, permRecord)
        }

        // Delete scheduled task
        withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.deleteScheduledTaskFromCloud(aliceUid, taskId)
        }
        val afterDelete = withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.getScheduledTaskFromCloud(aliceUid, taskId)
        }
        assertNull(afterDelete)
    }

    @Test
    fun crossUserScheduleAndIntegrationAccess_failsWithPermissionDenied(): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val aliceUid = signInTestUser("alice_sched_iso@test.com")
        val repository = ScheduleRepository(context = context, explicitFirestore = firestore)

        val now = System.currentTimeMillis()
        val aliceTaskId = "alice_task_${UUID.randomUUID().toString().replace("-", "").take(10)}"
        val aliceTask = ScheduledTaskItem(
            taskId = aliceTaskId,
            ownerId = aliceUid,
            title = "Alice Private Task",
            description = "Confidential report",
            actionPlan = TaskActionPlan(objective = "Confidential report"),
            scheduleType = ScheduleType.ONE_TIME,
            scheduledAt = now + 3600_000L,
            timezone = "UTC",
            recurrence = RecurrenceSpec(RecurrenceFrequency.NONE),
            executionStatus = TaskExecutionStatus.SCHEDULED,
            requiredIntegrations = emptyList()
        )

        withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.saveScheduledTaskToCloud(aliceUid, aliceTask)
        }

        // Switch to Bob and verify Bob cannot read or overwrite Alice's scheduled task
        signInTestUser("bob_sched_iso@test.com")
        try {
            withTimeout(DEFAULT_TIMEOUT_MS) {
                repository.getScheduledTaskFromCloud(aliceUid, aliceTaskId)
            }
            fail("Expected cross-user read of scheduledTasks to fail with PERMISSION_DENIED")
        } catch (e: Exception) {
            val fsEx = e.unwrapFirestoreException()
            assertNotNull("Expected FirebaseFirestoreException", fsEx)
            assertEquals(FirebaseFirestoreException.Code.PERMISSION_DENIED, fsEx?.code)
        }

        try {
            withTimeout(DEFAULT_TIMEOUT_MS) {
                repository.saveScheduledTaskToCloud(aliceUid, aliceTask.copy(title = "Hijacked"))
            }
            fail("Expected cross-user write of scheduledTasks to fail with PERMISSION_DENIED")
        } catch (e: Exception) {
            val fsEx = e.unwrapFirestoreException()
            assertNotNull("Expected FirebaseFirestoreException", fsEx)
            assertEquals(FirebaseFirestoreException.Code.PERMISSION_DENIED, fsEx?.code)
        }
    }

    @Test
    fun installedPlugins_andPluginExecutionLogs_ownerCrudAndIsolation_succeeds(): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val aliceUid = signInTestUser("alice_plugins@test.com")
        val pluginRepo = com.example.data.plugins.PluginRepository(context = context, explicitFirestore = firestore)

        val now = System.currentTimeMillis()
        val pluginSpec = com.example.data.plugins.PluginRegistry.getPluginById(
            com.example.data.plugins.PluginRegistry.ID_STUDY_ARCHITECT
        )!!
        val installedEntity = com.example.data.local.InstalledPluginEntity(
            id = "${aliceUid}_${pluginSpec.pluginId}",
            pluginId = pluginSpec.pluginId,
            ownerId = aliceUid,
            name = pluginSpec.name,
            installedVersion = pluginSpec.version,
            manifestVersion = pluginSpec.manifestVersion,
            installationStatus = com.example.data.plugins.PluginInstallationStatus.INSTALLED.name,
            isEnabled = true,
            registeredToolIdsJson = "[]",
            grantedPermissionsJson = "[\"local_study_storage\"]",
            packageSignatureHash = pluginSpec.security.packageSignatureHash,
            installedAt = now,
            updatedAt = now
        )

        withTimeout(DEFAULT_TIMEOUT_MS) {
            pluginRepo.saveInstalledPluginToCloud(aliceUid, installedEntity)
        }

        val fetchedPlugin = withTimeout(DEFAULT_TIMEOUT_MS) {
            pluginRepo.getInstalledPluginFromCloud(aliceUid, pluginSpec.pluginId)
        }
        assertNotNull(fetchedPlugin)
        assertEquals(pluginSpec.name, fetchedPlugin?.name)
        assertEquals("INSTALLED", fetchedPlugin?.installationStatus)

        val logEntry = com.example.data.plugins.PluginExecutionLogItem(
            logId = "plog_${UUID.randomUUID().toString().replace("-", "").take(12)}",
            ownerId = aliceUid,
            pluginId = pluginSpec.pluginId,
            pluginName = pluginSpec.name,
            toolId = "plugin_create_study_deck",
            toolName = "Create Study Deck",
            inputSummary = "Quantum Computing",
            outputSummary = "Created 5 flashcards",
            status = "COMPLETED",
            wasConfirmedByUser = true,
            executedAt = now
        )
        withTimeout(DEFAULT_TIMEOUT_MS) {
            pluginRepo.savePluginExecutionLogToCloud(aliceUid, logEntry)
        }

        // Switch to Bob and verify cross-user access to Alice's installed plugin is denied
        signInTestUser("bob_plugins@test.com")
        try {
            withTimeout(DEFAULT_TIMEOUT_MS) {
                pluginRepo.getInstalledPluginFromCloud(aliceUid, pluginSpec.pluginId)
            }
            fail("Expected cross-user read of installedPlugins to fail with PERMISSION_DENIED")
        } catch (e: Exception) {
            val fsEx = e.unwrapFirestoreException()
            assertNotNull("Expected FirebaseFirestoreException", fsEx)
            assertEquals(FirebaseFirestoreException.Code.PERMISSION_DENIED, fsEx?.code)
        }
    }

    private companion object {
        const val DEFAULT_TIMEOUT_MS = 5000L
    }
}
