package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import com.example.data.local.ChatEntity
import com.example.data.local.ProjectEntity
import com.example.data.local.ProjectFileEntity
import com.example.data.local.SparkDatabase
import com.example.data.projects.ProjectsWorkspaceEngine
import com.example.data.projects.SparkProjectSortOrder
import com.example.data.projects.SparkProjectStatus
import com.example.data.projects.SparkProjectValidation
import com.example.ui.screens.projects.SparkHomePinnedProjectsStrip
import com.example.ui.screens.projects.SparkProjectFormScreen
import com.example.ui.screens.projects.SparkProjectSettingsScreen
import com.example.ui.screens.projects.SparkProjectWorkspaceScreen
import com.example.ui.screens.projects.SparkProjectWorkspaceSection
import com.example.ui.screens.projects.SparkProjectsHomeScreen
import com.example.ui.screens.projects.SparkProjectsNavigationController
import com.example.ui.screens.projects.SparkProjectsRootScreen
import com.example.ui.screens.projects.SparkProjectsRoute
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SparkProjectWorkspaceFoundationTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var db: SparkDatabase

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication()
        ProjectsWorkspaceEngine.testUserIdOverride = "test_user_primary"
        db = Room.inMemoryDatabaseBuilder(context, SparkDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        SparkDatabase.setTestInstance(db)
    }

    @After
    fun tearDown() {
        ProjectsWorkspaceEngine.testUserIdOverride = null
        SparkDatabase.setTestInstance(null)
        runCatching { db.close() }
    }

    // =========================================================================
    // 1. DATABASE & REPOSITORY TESTS
    // =========================================================================

    @Test
    fun database_crudValidationArchivePinAndSafeDeletePreservesNormalChats() = runBlocking {
        val context = RuntimeEnvironment.getApplication()

        // Validation guards
        assertTrue(ProjectsWorkspaceEngine.createProject(context, "   ", "desc").isFailure)
        assertTrue(
            ProjectsWorkspaceEngine.createProject(
                context,
                "A".repeat(SparkProjectValidation.MAX_NAME_LENGTH + 1),
                ""
            ).isFailure
        )
        assertTrue(
            ProjectsWorkspaceEngine.createProject(
                context,
                "Valid Name",
                "B".repeat(SparkProjectValidation.MAX_DESCRIPTION_LENGTH + 1)
            ).isFailure
        )

        // Create project
        val created = ProjectsWorkspaceEngine.createProject(
            context = context,
            name = "Launch Plan",
            description = "Q4 Android release checklist",
            iconName = "layers"
        ).getOrThrow()

        assertEquals("test_user_primary", created.userId)
        assertEquals("Launch Plan", created.name)
        assertEquals("layers", created.iconName)
        assertEquals(SparkProjectStatus.ACTIVE.storageKey, created.projectStatus)
        assertFalse(created.isArchived)
        assertFalse(created.isPinnedToHome)

        // Edit details + status
        val edited = ProjectsWorkspaceEngine.updateProjectDetails(
            context = context,
            projectId = created.id,
            name = "Launch Plan v2",
            description = "Updated roadmap",
            iconName = "code",
            status = SparkProjectStatus.ON_HOLD
        ).getOrThrow()
        assertEquals("Launch Plan v2", edited.name)
        assertEquals("code", edited.iconName)
        assertEquals(SparkProjectStatus.ON_HOLD.storageKey, edited.projectStatus)

        // Pin to Home
        val pinned = ProjectsWorkspaceEngine.setProjectPinnedToHome(context, created.id, true).getOrThrow()
        assertTrue(pinned.isPinnedToHome)
        assertEquals(1, ProjectsWorkspaceEngine.getPinnedHomeProjectsOnce(context).size)

        // Link a project chat AND create an unrelated normal Spark chat
        db.chatDao().upsertChat(
            ChatEntity(
                id = "normal_chat_1",
                uid = "test_user_primary",
                title = "Normal Everyday Chat",
                createdAt = 1000L,
                updatedAt = 2000L
            )
        )
        db.chatDao().upsertChat(
            ChatEntity(
                id = "project_chat_1",
                uid = "test_user_primary",
                title = "Project Architecture Chat",
                createdAt = 1000L,
                updatedAt = 2000L
            )
        )
        ProjectsWorkspaceEngine.linkChatToProject(
            context = context,
            projectId = created.id,
            chatId = "project_chat_1",
            titleSnapshot = "Project Architecture Chat",
            lastMessagePreview = "Initial plan"
        )
        db.projectsDao().upsertProjectFile(
            ProjectFileEntity(
                id = "file_1",
                projectId = created.id,
                userId = "test_user_primary",
                fileName = "spec.md",
                storagePath = "",
                mimeType = "text/markdown",
                fileSize = 128L,
                extractedText = "Spec content",
                extractionStatus = "EXTRACTED",
                createdAt = 1000L
            )
        )

        // Archive hides from Active & Pinned Home while keeping project chats/files intact
        assertTrue(ProjectsWorkspaceEngine.setProjectArchived(context, created.id, true))
        assertTrue(ProjectsWorkspaceEngine.getPinnedHomeProjectsOnce(context).isEmpty())
        assertEquals(1, ProjectsWorkspaceEngine.observeArchivedProjects(context).first().size)
        assertEquals(1, ProjectsWorkspaceEngine.observeProjectChats(context, created.id).first().size)
        assertEquals(1, ProjectsWorkspaceEngine.observeProjectFiles(context, created.id).first().size)

        // Restore brings project back with intact chats/files
        assertTrue(ProjectsWorkspaceEngine.setProjectArchived(context, created.id, false))
        assertEquals(1, ProjectsWorkspaceEngine.observeActiveProjects(context).first().size)
        assertEquals(1, ProjectsWorkspaceEngine.getPinnedHomeProjectsOnce(context).size)

        // Unpin removes ONLY Home shortcut; project stays in Active list
        ProjectsWorkspaceEngine.setProjectPinnedToHome(context, created.id, false).getOrThrow()
        assertTrue(ProjectsWorkspaceEngine.getPinnedHomeProjectsOnce(context).isEmpty())
        assertNotNull(ProjectsWorkspaceEngine.getProjectByIdOnce(context, created.id))

        // Delete removes project + project chat + project files while leaving normal chat untouched
        assertTrue(ProjectsWorkspaceEngine.deleteProjectCompletely(context, created.id))
        assertNull(ProjectsWorkspaceEngine.getProjectByIdOnce(context, created.id))
        assertNull(db.chatDao().getChatById("project_chat_1"))
        assertTrue(ProjectsWorkspaceEngine.observeProjectFiles(context, created.id).first().isEmpty())
        assertNotNull("Unrelated normal chat must remain untouched", db.chatDao().getChatById("normal_chat_1"))
    }

    @Test
    fun database_persistsProjectsAndPinnedStateAcrossRestartReopen() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val dbName = "spark_phase31_restart_test_${System.nanoTime()}.db"
        val dbFile = context.getDatabasePath(dbName)
        try {
            val firstDb = Room.databaseBuilder(context, SparkDatabase::class.java, dbName)
                .allowMainThreadQueries()
                .build()
            SparkDatabase.setTestInstance(firstDb)

            val created = ProjectsWorkspaceEngine.createProject(
                context = context,
                name = "Persistent Project",
                description = "Must survive app restart",
                iconName = "book"
            ).getOrThrow()
            ProjectsWorkspaceEngine.setProjectPinnedToHome(context, created.id, true).getOrThrow()
            firstDb.close()

            // Re-open database cleanly to simulate process restart
            val reopenedDb = Room.databaseBuilder(context, SparkDatabase::class.java, dbName)
                .allowMainThreadQueries()
                .build()
            SparkDatabase.setTestInstance(reopenedDb)

            val loaded = ProjectsWorkspaceEngine.getProjectByIdOnce(context, created.id)
            assertNotNull(loaded)
            assertEquals("Persistent Project", loaded!!.name)
            assertEquals("book", loaded.iconName)
            assertTrue(loaded.isPinnedToHome)

            val pinnedAfterRestart = ProjectsWorkspaceEngine.getPinnedHomeProjectsOnce(context)
            assertEquals(1, pinnedAfterRestart.size)
            assertEquals(created.id, pinnedAfterRestart.first().id)

            reopenedDb.close()
        } finally {
            SparkDatabase.setTestInstance(db)
            runCatching { dbFile.delete() }
            runCatching { File("${dbFile.absolutePath}-wal").delete() }
            runCatching { File("${dbFile.absolutePath}-shm").delete() }
        }
    }

    @Test
    fun sourceImportReadsOnlySelectedContentAndProtectsOtherOwners() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val project = ProjectsWorkspaceEngine.createProject(context, "Notes", "").getOrThrow()
        val uri = android.net.Uri.parse("content://test.documents/report.txt")
        val input = "एक असली नोट · September"
        org.robolectric.Shadows.shadowOf(context.contentResolver).registerInputStream(
            uri, input.byteInputStream())
        val result = ProjectsWorkspaceEngine.uploadAndExtractProjectFile(context, project.id, uri)
        assertTrue(result.toString(), result is com.example.data.projects.ProjectFileUploadResult.Success)
        val saved = ProjectsWorkspaceEngine.observeProjectFiles(context, project.id).first().single()
        assertEquals(input, saved.extractedText)
        val copy = java.io.File(saved.storagePath)
        assertTrue(copy.isFile)
        ProjectsWorkspaceEngine.testUserIdOverride = "second_user"
        assertTrue(ProjectsWorkspaceEngine.observeProjectFiles(context, project.id).first().isEmpty())
        assertTrue(ProjectsWorkspaceEngine.uploadAndExtractProjectFile(context, project.id, uri)
            is com.example.data.projects.ProjectFileUploadResult.Error)
        ProjectsWorkspaceEngine.deleteProjectFile(context, project.id, saved.id)
        assertTrue(copy.isFile)
        ProjectsWorkspaceEngine.testUserIdOverride = "test_user_primary"
        ProjectsWorkspaceEngine.deleteProjectFile(context, project.id, saved.id)
        assertFalse(copy.exists())
        assertTrue(ProjectsWorkspaceEngine.observeProjectFiles(context, project.id).first().isEmpty())
    }

    @Test
    fun security_strictMultiUserOwnershipIsolation() = runBlocking {
        val context = RuntimeEnvironment.getApplication()

        // User A creates and pins a project
        ProjectsWorkspaceEngine.testUserIdOverride = "user_alpha"
        val alphaProject = ProjectsWorkspaceEngine.createProject(
            context = context,
            name = "Alpha Private Project",
            description = "Confidential"
        ).getOrThrow()
        ProjectsWorkspaceEngine.setProjectPinnedToHome(context, alphaProject.id, true).getOrThrow()

        // Switch to User B
        ProjectsWorkspaceEngine.testUserIdOverride = "user_beta"
        assertTrue(ProjectsWorkspaceEngine.observeActiveProjects(context).first().isEmpty())
        assertTrue(ProjectsWorkspaceEngine.getPinnedHomeProjectsOnce(context).isEmpty())
        assertNull(ProjectsWorkspaceEngine.getProjectByIdOnce(context, alphaProject.id))
        assertTrue(
            ProjectsWorkspaceEngine.updateProjectDetails(
                context,
                alphaProject.id,
                "Tampered",
                "",
                "folder"
            ).isFailure
        )
        assertTrue(ProjectsWorkspaceEngine.setProjectPinnedToHome(context, alphaProject.id, false).isFailure)
        assertFalse(ProjectsWorkspaceEngine.setProjectArchived(context, alphaProject.id, true))
        assertFalse(ProjectsWorkspaceEngine.deleteProjectCompletely(context, alphaProject.id))

        // Switch back to User A and confirm data is untouched
        ProjectsWorkspaceEngine.testUserIdOverride = "user_alpha"
        val intact = ProjectsWorkspaceEngine.getProjectByIdOnce(context, alphaProject.id)
        assertNotNull(intact)
        assertEquals("Alpha Private Project", intact!!.name)
        assertTrue(intact.isPinnedToHome)
    }

    @Test
    fun searchAndSort_returnsAccurateFilteredAndOrderedResults() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        ProjectsWorkspaceEngine.createProject(context, "Zebra Research", "Biology notes").getOrThrow()
        Thread.sleep(10)
        ProjectsWorkspaceEngine.createProject(context, "Alpha App", "Kotlin mobile build").getOrThrow()

        val byName = ProjectsWorkspaceEngine.observeProjects(
            context = context,
            archived = false,
            sortOrder = SparkProjectSortOrder.NAME_ASC
        ).first()
        assertEquals(listOf("Alpha App", "Zebra Research"), byName.map { it.name })

        val byRecent = ProjectsWorkspaceEngine.observeProjects(
            context = context,
            archived = false,
            sortOrder = SparkProjectSortOrder.RECENTLY_UPDATED
        ).first()
        assertEquals(listOf("Alpha App", "Zebra Research"), byRecent.map { it.name })

        val searchKotlin = ProjectsWorkspaceEngine.searchProjects(
            context = context,
            query = "Kotlin",
            archived = false,
            sortOrder = SparkProjectSortOrder.RECENTLY_UPDATED
        )
        assertEquals(1, searchKotlin.size)
        assertEquals("Alpha App", searchKotlin.first().name)
    }

    // =========================================================================
    // 2. UI TESTS (HOME, FORM, WORKSPACE, SETTINGS, NO DUPLICATES)
    // =========================================================================

    @Test
    fun ui_emptyHomeCreateValidationAndPostPersistenceWorkspaceNavigation() {
        composeRule.setContent {
            SparkProjectsRootScreen(
                onStartNewProjectChat = {},
                onOpenExistingProjectChat = { _, _ -> }
            )
        }

        // Initial Room read must finish before the true empty state appears.
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodesWithTag("projects_empty_state").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("projects_empty_state").assertIsDisplayed()
        composeRule.onNodeWithTag("projects_empty_create_button").performScrollTo().performClick()

        // Full-area Create Project screen
        composeRule.onNodeWithTag("project_create_screen").assertIsDisplayed()

        // Submit empty -> validation error, stays on Create screen
        composeRule.onNodeWithTag("project_form_primary_cta").performScrollTo().performClick()
        composeRule.onNodeWithTag("project_form_error").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("project_create_screen").assertIsDisplayed()

        // Fill valid project name, description, icon -> submit -> navigates to Workspace
        composeRule.onNodeWithTag("project_form_name_input").performScrollTo().performTextInput("Design System")
        composeRule.onNodeWithTag("project_details_toggle").performScrollTo().performClick()
        composeRule.onNodeWithTag("project_form_description_input").performScrollTo().performTextInput("Minimal neutral tokens")
        composeRule.onNodeWithTag("project_icon_option_code").performScrollTo().performClick()
        composeRule.onNodeWithTag("project_form_submit").performClick()

        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodesWithTag("project_workspace_screen").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("project_workspace_title").assertIsDisplayed()
        composeRule.onNodeWithText("Design System").assertIsDisplayed()
        // Honest empty Chats state (zero fabricated history)
        composeRule.onNodeWithTag("workspace_chats_empty_state").assertIsDisplayed()

        // Switch to Knowledge tab -> honest foundation empty state (zero fabricated files)
        composeRule.onNodeWithTag("workspace_tab_knowledge").performClick()
        composeRule.onNodeWithTag("workspace_knowledge_empty_state").assertIsDisplayed()
        composeRule.onNodeWithTag("project_add_source").assertIsDisplayed()

        // Open Overflow -> Project Settings
        composeRule.onNodeWithTag("project_workspace_menu").performClick()
        composeRule.onNodeWithTag("workspace_menu_settings").performClick()
        composeRule.onNodeWithTag("project_settings_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("project_settings_future_modules").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun ui_projectsHomeDoesNotDuplicatePinnedProjectAcrossSections() {
        val pinnedProject = ProjectEntity(
            id = "p_pinned",
            userId = "test_user_primary",
            name = "Pinned Project",
            description = "Pinned shortcut",
            isPinnedToHome = true,
            pinnedAt = 2000L,
            updatedAt = 2000L,
            lastActivityAt = 2000L
        )
        val regularProject = ProjectEntity(
            id = "p_regular",
            userId = "test_user_primary",
            name = "Regular Project",
            description = "Standard workspace",
            isPinnedToHome = false,
            updatedAt = 1000L,
            lastActivityAt = 1000L
        )

        composeRule.setContent {
            SparkProjectsHomeScreen(
                activeProjects = listOf(pinnedProject, regularProject),
                archivedProjects = emptyList(),
                pinnedProjects = listOf(pinnedProject),
                showArchived = false,
                sortOrder = SparkProjectSortOrder.RECENTLY_UPDATED,
                isSearchOpen = false,
                searchQuery = "",
                searchResults = null,
                isSearching = false,
                onCreateProjectClick = {},
                onOpenProject = {},
                onEditProject = {},
                onTogglePinToHome = {},
                onToggleArchive = {},
                onDeleteProject = {},
                onToggleSearch = {},
                onCloseSearch = {},
                onSearchQueryChange = {},
                onSelectArchivedFilter = {},
                onSelectSortOrder = {}
            )
        }

        composeRule.onAllNodesWithTag("project_row_p_pinned").assertCountEquals(1)
        composeRule.onNodeWithTag("projects_list").performScrollToNode(hasTestTag("project_row_p_regular"))
        composeRule.onAllNodesWithTag("project_row_p_regular").assertCountEquals(1)
        composeRule.onNodeWithTag("project_row_p_regular").assertIsDisplayed()
    }

    @Test
    fun ui_editProjectFailurePreservesEnteredFields() {
        val existing = ProjectEntity(
            id = "p_edit",
            userId = "test_user_primary",
            name = "Original Name",
            description = "Original Desc"
        )
        composeRule.setContent {
            SparkProjectFormScreen(
                existingProject = existing,
                isSubmitting = false,
                onBack = {},
                onSubmit = { _, _, _, _, onError ->
                    onError("Simulated storage error")
                }
            )
        }

        composeRule.onNodeWithTag("project_form_name_input").performTextClearance()
        composeRule.onNodeWithTag("project_form_name_input").performTextInput("Unsaved Draft Name")
        composeRule.onNodeWithTag("project_form_submit").performClick()

        composeRule.onNodeWithTag("project_form_error").assertIsDisplayed()
        composeRule.onNodeWithText("Unsaved Draft Name").assertIsDisplayed()
    }

    // =========================================================================
    // 3. HOME INTEGRATION TESTS
    // =========================================================================

    @Test
    fun homeIntegration_pinShortcutOpensProjectAndUnpinRemovesShortcutOnly() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val created = ProjectsWorkspaceEngine.createProject(
            context = context,
            name = "Daily Sprint",
            description = "Core tasks",
            iconName = "briefcase"
        ).getOrThrow()
        ProjectsWorkspaceEngine.setProjectPinnedToHome(context, created.id, true).getOrThrow()

        var openedProjectId by mutableStateOf<String?>(null)
        var pinnedList by mutableStateOf(ProjectsWorkspaceEngine.getPinnedHomeProjectsOnce(context))

        composeRule.setContent {
            SparkHomePinnedProjectsStrip(
                pinnedProjects = pinnedList,
                isDark = false,
                onOpenProject = { openedProjectId = it.id },
                onRemoveFromHome = { project ->
                    runBlocking {
                        ProjectsWorkspaceEngine.setProjectPinnedToHome(context, project.id, false)
                        pinnedList = ProjectsWorkspaceEngine.getPinnedHomeProjectsOnce(context)
                    }
                }
            )
        }

        // Shortcut appears on Home & tapping opens actual project ID
        composeRule.onNodeWithTag("home_pinned_projects_strip").assertIsDisplayed()
        composeRule.onNodeWithTag("home_pinned_project_${created.id}").performClick()
        assertEquals(created.id, openedProjectId)

        // Removing from Home removes shortcut ONLY — project remains intact in Room
        composeRule.onNodeWithTag("home_unpin_project_${created.id}").performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("home_pinned_projects_strip").assertCountEquals(0)

        val stillInDb = ProjectsWorkspaceEngine.getProjectByIdOnce(context, created.id)
        assertNotNull("Unpinning from Home must never delete the project", stillInDb)
        assertFalse(stillInDb!!.isPinnedToHome)
    }

    // =========================================================================
    // 4. RELIABILITY & ROUTE RECOVERY TESTS
    // =========================================================================

    @Test
    fun reliability_invalidDeletedProjectRouteShowsRecoveryWithoutCrashing() {
        composeRule.setContent {
            SparkProjectWorkspaceScreen(
                project = null,
                isProjectLoaded = true,
                selectedSection = SparkProjectWorkspaceSection.CHATS,
                projectChats = emptyList(),
                projectFiles = emptyList(),
                onBack = {},
                onSelectSection = {},
                onStartNewProjectChat = {},
                onOpenExistingProjectChat = { _, _ -> },
                onOpenSettings = {},
                onEditProject = {},
                onTogglePinToHome = {},
                onToggleArchive = {},
                onDeleteProject = {}
            )
        }

        composeRule.onNodeWithTag("project_unavailable_state").assertIsDisplayed()
        composeRule.onNodeWithTag("project_unavailable_back_button").assertIsDisplayed()
    }

    @Test
    fun reliability_routeSerializationAndNavigationBackstackRemainConsistent() {
        val workspaceRoute = SparkProjectsRoute.Workspace(
            projectId = "proj_123",
            section = SparkProjectWorkspaceSection.KNOWLEDGE
        )
        assertEquals(workspaceRoute, SparkProjectsRoute.deserialize(workspaceRoute.serialize()))

        val settingsRoute = SparkProjectsRoute.Settings("proj_123")
        assertEquals(settingsRoute, SparkProjectsRoute.deserialize(settingsRoute.serialize()))

        val editRoute = SparkProjectsRoute.Edit("proj_123", returnToWorkspace = true)
        assertEquals(editRoute, SparkProjectsRoute.deserialize(editRoute.serialize()))

        // Invalid/blank route serialization safely falls back to Home
        assertEquals(SparkProjectsRoute.Home, SparkProjectsRoute.deserialize("workspace||chats"))
        assertEquals(SparkProjectsRoute.Home, SparkProjectsRoute.deserialize(null))

        val controller = SparkProjectsNavigationController(scope = TestScope())
        controller.openWorkspace("proj_123")
        assertTrue(controller.currentRoute.isSubScreen)
        controller.openSettings("proj_123")
        assertTrue(controller.navigateBack())
        assertEquals(SparkProjectsRoute.Workspace("proj_123"), controller.currentRoute)
        assertTrue(controller.navigateBack())
        assertEquals(SparkProjectsRoute.Home, controller.currentRoute)
        assertFalse(controller.navigateBack())
    }

    @Test
    fun ui_settingsScreenRendersDarkModeWithoutCrash() {
        val project = ProjectEntity(
            id = "p_dark",
            userId = "test_user_primary",
            name = "Dark Theme Check",
            description = "Verify dark surface hierarchy",
            isPinnedToHome = true,
            projectStatus = SparkProjectStatus.COMPLETED.storageKey
        )
        composeRule.setContent {
            SparkProjectSettingsScreen(
                project = project,
                isProjectLoaded = true,
                onBack = {},
                onEditDetails = {},
                onUpdateStatus = { _, _ -> },
                onTogglePinToHome = {},
                onToggleArchive = {},
                onDeleteProject = {}
            )
        }
        composeRule.onNodeWithTag("project_settings_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("project_settings_pin_switch").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("project_settings_delete_row").performScrollTo().assertIsDisplayed()
    }
}
