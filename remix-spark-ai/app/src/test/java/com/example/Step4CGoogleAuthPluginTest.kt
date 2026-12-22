package com.example

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.IntegrationConnectionEntity
import com.example.data.local.SparkDatabase
import com.example.data.plugins.AutonomousWorkspaceStore
import com.example.data.plugins.GoogleAuthLaunchOutcome
import com.example.data.plugins.GooglePluginAuthManager
import com.example.data.plugins.GooglePluginConnectionUiStatus
import com.example.data.plugins.GoogleWorkspaceBackendClient
import com.example.data.plugins.PluginAgentBridge
import com.example.data.plugins.PluginRegistry
import com.example.data.schedule.IntegrationConnectionStatus
import com.example.data.schedule.IntegrationRegistry
import com.example.data.schedule.RecurrenceSpec
import com.example.data.schedule.ScheduleRepository
import com.example.data.schedule.ScheduleType
import com.example.data.schedule.ScheduledTaskItem
import com.example.data.schedule.TaskActionPlan
import com.example.data.schedule.TaskExecutionEngine
import com.example.data.schedule.TaskExecutionStatus
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Status
import java.io.IOException
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import org.junit.After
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
class Step4CGoogleAuthPluginTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        GooglePluginAuthManager.resetForTesting()
        GoogleWorkspaceBackendClient.httpTransportOverride = null
        GoogleWorkspaceBackendClient.networkOnlineOverride = true
        AutonomousWorkspaceStore.clearSessionCaches()
    }

    @After
    fun tearDown() {
        GooglePluginAuthManager.resetForTesting()
        GoogleWorkspaceBackendClient.httpTransportOverride = null
        GoogleWorkspaceBackendClient.networkOnlineOverride = null
        AutonomousWorkspaceStore.clearSessionCaches()
    }

    @Test
    fun signingReadout_and_errorMapping_produceCleanMessagesWithoutRawJsonOrTokens() {
        val readout = GooglePluginAuthManager.getSigningSignatureReadout(context)
        assertTrue(readout.packageName.isNotBlank())
        assertEquals("com.aistudio.applet.eshvtv", readout.applicationId)

        // Status 10 / DEVELOPER_ERROR
        val devErr = GooglePluginAuthManager.mapAuthException(
            context = context,
            pluginId = PluginRegistry.ID_GMAIL_PLUGIN,
            error = ApiException(Status(10, "DEVELOPER_ERROR {\"token\":\"ya29.secret_tok_123\"}"))
        )
        assertEquals("App signature isn't registered with Google", devErr.first)
        assertFalse(devErr.first.contains("{"))
        assertFalse(devErr.second.contains("ya29.secret_tok_123"))

        // Status 12500 -> test user error
        val testUserErr = GooglePluginAuthManager.mapAuthException(
            context = context,
            pluginId = PluginRegistry.ID_GMAIL_PLUGIN,
            error = ApiException(Status(12500, "access_denied"))
        )
        assertEquals("Account isn't added as a test user", testUserErr.first)

        // Status 12501 / cancelled
        val cancelErr = GooglePluginAuthManager.mapAuthException(
            context = context,
            pluginId = PluginRegistry.ID_GMAIL_PLUGIN,
            error = ApiException(Status(12501, "cancelled"))
        )
        assertEquals("Sign-in was cancelled", cancelErr.first)

        // Network IOException
        val ioErr = GooglePluginAuthManager.mapAuthException(
            context = context,
            pluginId = PluginRegistry.ID_GMAIL_PLUGIN,
            error = IOException("timeout talking to ya29.abc123")
        )
        assertEquals("Network error. Please check your internet connection and try again.", ioErr.first)
        assertFalse(ioErr.second.contains("ya29.abc123"))
    }

    @Test
    fun ramOnlyTokenCache_sevenDayTestingExpiry_andDisconnectRevoke(): Unit = runBlocking {
        var nowMs = 1_700_000_000_000L
        GooglePluginAuthManager.clockProvider = { nowMs }

        GooglePluginAuthManager.seedStateForTesting(
            pluginId = PluginRegistry.ID_GMAIL_PLUGIN,
            status = GooglePluginConnectionUiStatus.CONNECTED,
            accountEmail = "alex@example.com",
            grantedScopes = setOf(
                GooglePluginAuthManager.SCOPE_GMAIL_READONLY,
                GooglePluginAuthManager.SCOPE_GMAIL_COMPOSE
            ),
            connectedAt = nowMs,
            inMemoryAccessToken = "ya29.ram_only_token_xyz"
        )

        assertTrue(GooglePluginAuthManager.isConnectedAndFresh(PluginRegistry.ID_GMAIL_PLUGIN))
        assertTrue(GooglePluginAuthManager.hasInMemoryTokenForTesting(PluginRegistry.ID_GMAIL_PLUGIN))

        // Advance clock past 7 days -> marks RECONNECT_NEEDED and removes RAM token
        nowMs += GooglePluginAuthManager.TESTING_GRANT_EXPIRY_MS + 60_000L
        assertFalse(GooglePluginAuthManager.isConnectedAndFresh(PluginRegistry.ID_GMAIL_PLUGIN))
        val expiredState = GooglePluginAuthManager.uiStates.value[PluginRegistry.ID_GMAIL_PLUGIN]
        assertEquals(GooglePluginConnectionUiStatus.RECONNECT_NEEDED, expiredState?.status)
        assertFalse(GooglePluginAuthManager.hasInMemoryTokenForTesting(PluginRegistry.ID_GMAIL_PLUGIN))

        // Re-seed valid RAM token and verify disconnect calls OAuth revoke endpoint & clears RAM
        nowMs = 1_700_000_000_000L
        val revokeCalled = AtomicInteger(0)
        GoogleWorkspaceBackendClient.httpTransportOverride = object : GoogleWorkspaceBackendClient.HttpTransport {
            override fun execute(
                method: String,
                url: String,
                bearerToken: String?,
                jsonBody: String?,
                contentType: String
            ): GoogleWorkspaceBackendClient.RawHttpResponse {
                if (method == "POST" && url.startsWith("https://oauth2.googleapis.com/revoke")) {
                    assertTrue(url.contains("token=ya29.to_revoke"))
                    revokeCalled.incrementAndGet()
                    return GoogleWorkspaceBackendClient.RawHttpResponse(200, "{}")
                }
                return GoogleWorkspaceBackendClient.RawHttpResponse(404, "{}")
            }
        }

        GooglePluginAuthManager.seedStateForTesting(
            pluginId = PluginRegistry.ID_GMAIL_PLUGIN,
            status = GooglePluginConnectionUiStatus.CONNECTED,
            accountEmail = "alex@example.com",
            grantedScopes = setOf(GooglePluginAuthManager.SCOPE_GMAIL_READONLY),
            connectedAt = nowMs,
            inMemoryAccessToken = "ya29.to_revoke"
        )

        val disconnectRes = GooglePluginAuthManager.disconnectPlugin(
            context = context,
            ownerId = ScheduleRepository.GUEST_OWNER_ID,
            pluginOrIntegrationId = PluginRegistry.ID_GMAIL_PLUGIN
        )
        assertTrue(disconnectRes.isSuccess)
        assertEquals(1, revokeCalled.get())
        assertFalse(GooglePluginAuthManager.hasInMemoryTokenForTesting(PluginRegistry.ID_GMAIL_PLUGIN))
        assertEquals(
            GooglePluginConnectionUiStatus.DISCONNECTED,
            GooglePluginAuthManager.uiStates.value[PluginRegistry.ID_GMAIL_PLUGIN]?.status
        )
    }

    @Test
    fun partialGrantedScopesInspection_andIncrementalGrantUpgrade(): Unit = runBlocking {
        GoogleWorkspaceBackendClient.httpTransportOverride = object : GoogleWorkspaceBackendClient.HttpTransport {
            override fun execute(
                method: String,
                url: String,
                bearerToken: String?,
                jsonBody: String?,
                contentType: String
            ): GoogleWorkspaceBackendClient.RawHttpResponse {
                return if (url.endsWith("/profile")) {
                    GoogleWorkspaceBackendClient.RawHttpResponse(200, """{"emailAddress":"creator@gmail.com"}""")
                } else {
                    GoogleWorkspaceBackendClient.RawHttpResponse(200, "{}")
                }
            }
        }

        // Initial consent grants ONLY gmail.readonly + gmail.compose (user left gmail.send unticked)
        GooglePluginAuthManager.testSilentAuthorizeOverride = { _, _ ->
            AuthorizationResult(
                null,
                "ya29.initial_partial_token",
                null,
                listOf(
                    GooglePluginAuthManager.SCOPE_GMAIL_READONLY,
                    GooglePluginAuthManager.SCOPE_GMAIL_COMPOSE
                ),
                null,
                null
            )
        }

        val initialOutcome = GooglePluginAuthManager.beginAuthorization(
            context = context,
            ownerId = ScheduleRepository.GUEST_OWNER_ID,
            pluginIdOrIntegrationId = PluginRegistry.ID_GMAIL_PLUGIN,
            requestedScopes = listOf(
                GooglePluginAuthManager.SCOPE_GMAIL_READONLY,
                GooglePluginAuthManager.SCOPE_GMAIL_COMPOSE,
                GooglePluginAuthManager.SCOPE_GMAIL_SEND
            ),
            isIncrementalGrant = false
        )
        assertTrue(initialOutcome is GoogleAuthLaunchOutcome.VerifiedImmediate)
        val capsAfterInitial = GooglePluginAuthManager.capabilityDefinitionsForPlugin(PluginRegistry.ID_GMAIL_PLUGIN)
        assertTrue(capsAfterInitial.first { it.id == "gmail_read" }.isGranted)
        assertTrue(capsAfterInitial.first { it.id == "gmail_drafts" }.isGranted)
        assertFalse(capsAfterInitial.first { it.id == "gmail_send" }.isGranted)
        assertEquals("creator@gmail.com", GooglePluginAuthManager.uiStates.value[PluginRegistry.ID_GMAIL_PLUGIN]?.accountEmail)

        // Incremental grant adds gmail.send
        GooglePluginAuthManager.testSilentAuthorizeOverride = { _, requested ->
            assertTrue(requested.contains(GooglePluginAuthManager.SCOPE_GMAIL_SEND))
            AuthorizationResult(
                null,
                "ya29.upgraded_token",
                null,
                listOf(
                    GooglePluginAuthManager.SCOPE_GMAIL_READONLY,
                    GooglePluginAuthManager.SCOPE_GMAIL_COMPOSE,
                    GooglePluginAuthManager.SCOPE_GMAIL_SEND
                ),
                null,
                null
            )
        }

        val upgradeOutcome = GooglePluginAuthManager.beginAuthorization(
            context = context,
            ownerId = ScheduleRepository.GUEST_OWNER_ID,
            pluginIdOrIntegrationId = PluginRegistry.ID_GMAIL_PLUGIN,
            requestedScopes = listOf(GooglePluginAuthManager.SCOPE_GMAIL_SEND),
            isIncrementalGrant = true
        )
        assertTrue(upgradeOutcome is GoogleAuthLaunchOutcome.VerifiedImmediate)
        assertTrue(
            GooglePluginAuthManager.hasGrantedScope(
                PluginRegistry.ID_GMAIL_PLUGIN,
                GooglePluginAuthManager.SCOPE_GMAIL_SEND
            )
        )
    }

    @Test
    fun directHttpsRest_gmailDraft_401RetryOnce_429Backoff_andDriveSearch(): Unit = runBlocking {
        GooglePluginAuthManager.seedStateForTesting(
            pluginId = PluginRegistry.ID_GMAIL_PLUGIN,
            status = GooglePluginConnectionUiStatus.CONNECTED,
            accountEmail = "pro@gmail.com",
            grantedScopes = setOf(
                GooglePluginAuthManager.SCOPE_GMAIL_READONLY,
                GooglePluginAuthManager.SCOPE_GMAIL_COMPOSE
            ),
            inMemoryAccessToken = "ya29.stale_token"
        )
        GooglePluginAuthManager.seedStateForTesting(
            pluginId = PluginRegistry.ID_GOOGLE_DRIVE_PLUGIN,
            status = GooglePluginConnectionUiStatus.CONNECTED,
            accountEmail = "pro@gmail.com",
            grantedScopes = setOf(GooglePluginAuthManager.SCOPE_DRIVE_READONLY),
            inMemoryAccessToken = "ya29.drive_token"
        )

        var silentRefreshCalls = 0
        GooglePluginAuthManager.testSilentAuthorizeOverride = { pluginId, _ ->
            silentRefreshCalls++
            AuthorizationResult(
                null,
                "ya29.fresh_refreshed_token",
                null,
                if (pluginId == PluginRegistry.ID_GOOGLE_DRIVE_PLUGIN) {
                    listOf(GooglePluginAuthManager.SCOPE_DRIVE_READONLY)
                } else {
                    listOf(
                        GooglePluginAuthManager.SCOPE_GMAIL_READONLY,
                        GooglePluginAuthManager.SCOPE_GMAIL_COMPOSE
                    )
                },
                null,
                null
            )
        }

        var postDraftAttempts = 0
        var getDraftAttempts = 0
        GoogleWorkspaceBackendClient.httpTransportOverride = object : GoogleWorkspaceBackendClient.HttpTransport {
            override fun execute(
                method: String,
                url: String,
                bearerToken: String?,
                jsonBody: String?,
                contentType: String
            ): GoogleWorkspaceBackendClient.RawHttpResponse {
                if (method == "POST" && url.endsWith("/drafts")) {
                    postDraftAttempts++
                    // 1st attempt returns 401 -> triggers silent refresh & retry
                    if (postDraftAttempts == 1) {
                        assertEquals("ya29.stale_token", bearerToken)
                        return GoogleWorkspaceBackendClient.RawHttpResponse(401, """{"error":{"message":"Invalid Credentials"}}""")
                    }
                    assertEquals("ya29.fresh_refreshed_token", bearerToken)
                    return GoogleWorkspaceBackendClient.RawHttpResponse(200, """{"id":"r_draft_987","message":{"id":"m_987"}}""")
                }
                if (method == "GET" && url.contains("/drafts/r_draft_987")) {
                    getDraftAttempts++
                    // 1st attempt returns 429 -> triggers backoff & retry
                    if (getDraftAttempts == 1) {
                        return GoogleWorkspaceBackendClient.RawHttpResponse(429, """{"error":{"message":"Rate Limit Exceeded"}}""")
                    }
                    return GoogleWorkspaceBackendClient.RawHttpResponse(
                        200,
                        """
                        {
                          "id": "r_draft_987",
                          "message": {
                            "id": "m_987",
                            "snippet": "Hello team",
                            "payload": {
                              "headers": [
                                {"name": "To", "value": "boss@company.com"},
                                {"name": "Subject", "value": "Q4 Launch Plan"}
                              ]
                            }
                          }
                        }
                        """.trimIndent()
                    )
                }
                if (method == "GET" && url.startsWith("https://www.googleapis.com/drive/v3/files")) {
                    return GoogleWorkspaceBackendClient.RawHttpResponse(
                        200,
                        """
                        {
                          "files": [
                            {
                              "id": "file_42",
                              "name": "Q4 Roadmap.pdf",
                              "mimeType": "application/pdf",
                              "modifiedTime": "2026-11-16T10:00:00Z",
                              "webViewLink": "https://drive.google.com/file/d/file_42/view",
                              "size": "4096"
                            }
                          ]
                        }
                        """.trimIndent()
                    )
                }
                return GoogleWorkspaceBackendClient.RawHttpResponse(404, "{}")
            }
        }

        val draft = GoogleWorkspaceBackendClient.createDraft(
            context = context,
            ownerId = ScheduleRepository.GUEST_OWNER_ID,
            recipient = "boss@company.com",
            subject = "Q4 Launch Plan",
            body = "Ready for review."
        )
        assertEquals("r_draft_987", draft.draftId)
        assertEquals("boss@company.com", draft.recipient)
        assertEquals("Q4 Launch Plan", draft.subject)
        assertTrue(draft.gmailWebUrl.contains("mail.google.com"))
        assertEquals(1, silentRefreshCalls)
        assertEquals(2, postDraftAttempts)
        assertEquals(2, getDraftAttempts)

        val (driveEmail, files) = GoogleWorkspaceBackendClient.searchDriveFiles(context, "Roadmap")
        assertEquals("pro@gmail.com", driveEmail)
        assertEquals(1, files.size)
        assertEquals("Q4 Roadmap.pdf", files.first().name)
        assertEquals(4096L, files.first().sizeBytes)
    }

    @Test
    fun preflightMissingScope_refusesBeforeCallingGoogleApi_andExposesGrantButtonMetadata(): Unit = runBlocking {
        // Connect Gmail with ONLY gmail.readonly (no gmail.compose)
        GooglePluginAuthManager.seedStateForTesting(
            pluginId = PluginRegistry.ID_GMAIL_PLUGIN,
            status = GooglePluginConnectionUiStatus.CONNECTED,
            accountEmail = "partial@gmail.com",
            grantedScopes = setOf(GooglePluginAuthManager.SCOPE_GMAIL_READONLY),
            inMemoryAccessToken = "ya29.readonly_only"
        )

        val httpCalls = AtomicInteger(0)
        GoogleWorkspaceBackendClient.httpTransportOverride = object : GoogleWorkspaceBackendClient.HttpTransport {
            override fun execute(
                method: String,
                url: String,
                bearerToken: String?,
                jsonBody: String?,
                contentType: String
            ): GoogleWorkspaceBackendClient.RawHttpResponse {
                httpCalls.incrementAndGet()
                return GoogleWorkspaceBackendClient.RawHttpResponse(200, "{}")
            }
        }

        val gmailSpec = PluginRegistry.getPluginById(PluginRegistry.ID_GMAIL_PLUGIN)!!
        val draftTool = gmailSpec.tools.first { it.id == "plugin_workspace_email_draft" }

        val outcome = PluginAgentBridge.executeAuthorizedPluginTool(
            context = context,
            ownerId = ScheduleRepository.GUEST_OWNER_ID,
            plugin = gmailSpec,
            tool = draftTool,
            rawQuery = "Draft an email to sam@example.com saying Hi",
            wasConfirmedByUser = true
        )

        assertEquals("AUTHENTICATION_REQUIRED", outcome.status)
        assertEquals(0, httpCalls.get())
        val activity = outcome.executionCardState?.primaryActivity
        assertNotNull(activity)
        assertEquals(GooglePluginAuthManager.SCOPE_GMAIL_COMPOSE, activity?.missingScope)
        assertEquals("Create drafts", activity?.missingCapabilityLabel)
    }

    @Test
    fun backgroundScheduledTask_expiredGoogleAuth_marksAwaitingPermission(): Unit = runBlocking {
        val ownerId = "bg_test_owner"
        val dao = SparkDatabase.getInstance(context).scheduleDao()
        dao.getTasksForOwnerOnce(ownerId).forEach { dao.deleteTaskById(it.taskId) }

        val pastConnectedAt = System.currentTimeMillis() - (GooglePluginAuthManager.TESTING_GRANT_EXPIRY_MS + 10_000L)
        GooglePluginAuthManager.seedStateForTesting(
            pluginId = PluginRegistry.ID_GMAIL_PLUGIN,
            status = GooglePluginConnectionUiStatus.CONNECTED,
            accountEmail = "bg@gmail.com",
            grantedScopes = setOf(GooglePluginAuthManager.SCOPE_GMAIL_READONLY),
            connectedAt = pastConnectedAt,
            inMemoryAccessToken = null
        )

        dao.upsertIntegration(
            IntegrationConnectionEntity(
                id = "${ownerId}_${IntegrationRegistry.ID_GMAIL}",
                integrationId = IntegrationRegistry.ID_GMAIL,
                ownerId = ownerId,
                serviceName = "Gmail",
                category = "workspace",
                connectionStatus = IntegrationConnectionStatus.CONNECTED.name,
                grantedScopesJson = """["${GooglePluginAuthManager.SCOPE_GMAIL_READONLY}"]""",
                accountLabel = "bg@gmail.com",
                credentialReferenceId = "opaque_ref",
                connectedAt = pastConnectedAt,
                expiresAt = pastConnectedAt + GooglePluginAuthManager.TESTING_GRANT_EXPIRY_MS,
                updatedAt = System.currentTimeMillis()
            )
        )

        val task = ScheduledTaskItem(
            taskId = "task_${UUID.randomUUID()}",
            ownerId = ownerId,
            title = "Morning Inbox Summary",
            description = "Summarize unread emails",
            actionPlan = TaskActionPlan(objective = "Summarize unread emails"),
            scheduleType = ScheduleType.ONE_TIME,
            scheduledAt = System.currentTimeMillis() + 60_000L,
            timezone = "UTC",
            recurrence = RecurrenceSpec(),
            executionStatus = TaskExecutionStatus.SCHEDULED,
            nextExecutionAt = System.currentTimeMillis() + 60_000L,
            requiredIntegrations = listOf(IntegrationRegistry.ID_GMAIL)
        )
        dao.upsertTask(task.toEntity())

        val outcome = TaskExecutionEngine.executeTask(
            context = context,
            task = task,
            forceManualRun = true
        )

        assertEquals(TaskExecutionStatus.AWAITING_PERMISSION, outcome.updatedTask.executionStatus)
        assertEquals(
            GooglePluginConnectionUiStatus.RECONNECT_NEEDED,
            GooglePluginAuthManager.uiStates.value[PluginRegistry.ID_GMAIL_PLUGIN]?.status
        )

        dao.deleteTaskById(task.taskId)
    }

    @Test
    fun resolutionCancel_restoresPreviousConnectedStateForIncrementalUpgrade(): Unit = runBlocking {
        GooglePluginAuthManager.seedStateForTesting(
            pluginId = PluginRegistry.ID_GMAIL_PLUGIN,
            status = GooglePluginConnectionUiStatus.CONNECTED,
            accountEmail = "keep@gmail.com",
            grantedScopes = setOf(GooglePluginAuthManager.SCOPE_GMAIL_READONLY),
            inMemoryAccessToken = "ya29.existing"
        )

        val pending = com.example.data.plugins.PendingGoogleAuthRequest(
            pluginId = PluginRegistry.ID_GMAIL_PLUGIN,
            requestedScopes = listOf(GooglePluginAuthManager.SCOPE_GMAIL_SEND),
            isIncrementalGrant = true
        )

        val outcome = GooglePluginAuthManager.handleResolutionActivityResult(
            context = context,
            ownerId = ScheduleRepository.GUEST_OWNER_ID,
            pendingRequest = pending,
            resultCode = Activity.RESULT_CANCELED,
            data = Intent()
        )
        assertTrue(outcome is GoogleAuthLaunchOutcome.Failed)
        assertEquals(
            GooglePluginConnectionUiStatus.CONNECTED,
            GooglePluginAuthManager.uiStates.value[PluginRegistry.ID_GMAIL_PLUGIN]?.status
        )
    }
}
