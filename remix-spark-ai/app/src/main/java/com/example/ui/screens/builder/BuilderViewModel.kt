package com.example.ui.screens.builder

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.builder.BuildActivityUiState
import com.example.data.builder.BuildStepState
import com.example.data.builder.BuilderConfig
import com.example.data.builder.BuilderFileNode
import com.example.data.builder.BuilderFileOp
import com.example.data.builder.BuilderFileType
import com.example.data.builder.BuilderMode
import com.example.data.builder.BuilderModelTier
import com.example.data.builder.BuilderPreferencesStore
import com.example.data.builder.BuilderProject
import com.example.data.builder.BuilderProjectStatus
import com.example.data.builder.BuilderRepository
import com.example.data.builder.BuilderRepositoryProvider
import com.example.data.builder.BuilderRunKind
import com.example.data.builder.BuilderSlashCommand
import com.example.data.builder.BuilderStack
import com.example.data.builder.BuilderStyleVibe
import com.example.data.builder.BuilderThinkingLevel
import com.example.data.builder.BuilderTopStatus
import com.example.data.builder.BuilderUsageQuota
import com.example.data.builder.DockPositionPref
import com.example.data.builder.FileActivityUiState
import com.example.data.builder.PickedDomElement
import com.example.data.builder.PreviewConsoleEntry
import com.example.data.builder.PreviewHealthReport
import com.example.data.builder.PreviewIssue
import com.example.data.builder.PreviewIssueKind
import com.example.data.builder.PreviewIssueSeverity
import com.example.data.builder.PreviewNetworkEntry
import com.example.data.builder.ProjectAgentConfig
import com.example.data.builder.ProjectEnvVar
import com.example.data.builder.PublishResult
import com.example.data.builder.PublishVisibility
import com.example.data.builder.RunEvent
import com.example.data.builder.RunRequest
import com.example.data.builder.RunTaskUiState
import com.example.data.builder.RunUiState
import com.example.data.builder.isDeviceOnline
import com.example.data.builder.detectPromptLanguage
import com.example.data.builder.DetectedPromptLang
import com.example.data.builder.reduceRunEvent
import com.example.data.builder.replayRunEvents
import com.example.util.SparkHaptics
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject

enum class BuilderPage(val index: Int, val label: String) {
    BUILDER(0, "Builder"),
    PREVIEW(1, "Preview"),
    FILES(2, "Files")
}

enum class PreviewViewport(val label: String, val widthFraction: Float) {
    PHONE("Phone", 1.0f),
    TABLET("Tablet", 0.82f),
    DESKTOP("Desktop", 0.96f)
}

data class TimelineStepItem(
    val label: String,
    val state: BuildStepState
)

data class ChangedFileChip(
    val path: String,
    val isCreated: Boolean
)

sealed interface BuilderThreadItem {
    val id: String

    data class UserBubble(
        override val id: String = UUID.randomUUID().toString(),
        val text: String,
        val imageUris: List<Uri> = emptyList(),
        val contextFilePaths: List<String> = emptyList(),
        val styleLabel: String? = null
    ) : BuilderThreadItem

    data class AgentRunTurn(
        override val id: String,
        val runState: RunUiState
    ) : BuilderThreadItem

    data class SparkBuildTurn(
        override val id: String = UUID.randomUUID().toString(),
        val markdownText: String = "",
        val isStreaming: Boolean = true,
        val steps: List<TimelineStepItem> = emptyList(),
        val changedFiles: List<ChangedFileChip> = emptyList(),
        val isReadyForPreview: Boolean = false,
        val errorLog: String? = null
    ) : BuilderThreadItem
}

sealed interface PreviewUiState {
    data object Empty : PreviewUiState
    data object Building : PreviewUiState
    data class Error(val log: String) : PreviewUiState
    data class Ready(
        val previewUrl: String,
        val bundledHtml: String,
        val reloadToken: Int = 0
    ) : PreviewUiState
}

data class OpenedCodeFile(
    val path: String,
    val name: String,
    val fileType: BuilderFileType,
    val content: String,
    val previousContent: String? = null,
    val op: BuilderFileOp? = null
)

data class BuildSessionHistoryEntry(
    val id: String = UUID.randomUUID().toString(),
    val versionTag: String,
    val label: String = "Build checkpoint",
    val timestampMs: Long,
    val promptTitle: String,
    val summary: String,
    val filesChanged: List<String>,
    val sessionItems: List<BuilderThreadItem> = emptyList(),
    val thumbnailHex: Long = 0xFF3B82F6,
    val bundledPreviewHtml: String = "",
    val filesSnapshot: Map<String, String> = emptyMap()
)

/**
 * PART F: Progress card above the dock while fixing ("Fixing Hero.tsx (1/2)")
 */
data class FixProgressCardState(
    val shortFile: String,
    val attempt: Int,
    val maxAttempts: Int = 2,
    val signature: String,
    val shortMessage: String,
    val steps: List<RunTaskUiState> = emptyList(),
    val isVerifyingAfterReload: Boolean = false
)

/**
 * PART F: Toast with "Undo" button after 2.5s post-fix verification succeeds
 */
data class FixedUndoToastState(
    val id: String = UUID.randomUUID().toString(),
    val shortMessage: String,
    val previousCheckpointId: String?
)

class BuilderViewModel : ViewModel() {

    private var repository: BuilderRepository? = null
    private var appContext: Context? = null

    private val _projects = MutableStateFlow<List<BuilderProject>>(emptyList())
    val projects: StateFlow<List<BuilderProject>> = _projects.asStateFlow()

    private val _currentProject = MutableStateFlow(
        BuilderProject(
            id = "proj_lumina_saas",
            title = "Lumina SaaS",
            mode = BuilderMode.WEB,
            status = BuilderProjectStatus.READY,
            fileCount = 12,
            updatedAt = System.currentTimeMillis(),
            stack = BuilderStack.REACT_VITE_TS,
            hasBuiltOnce = false
        )
    )
    val currentProject: StateFlow<BuilderProject> = _currentProject.asStateFlow()

    private val _topStatus = MutableStateFlow(BuilderTopStatus.IDLE)
    val topStatus: StateFlow<BuilderTopStatus> = _topStatus.asStateFlow()

    private val _prefilledPromptRequest = MutableStateFlow<Pair<Long, String>?>(null)
    val prefilledPromptRequest: StateFlow<Pair<Long, String>?> = _prefilledPromptRequest.asStateFlow()

    // PART A: Keep runs per project in memory, plus event logs for deterministic replay
    private val _runsByProject = mutableMapOf<String, LinkedHashMap<String, RunUiState>>()
    private val _runEventsById = mutableMapOf<String, MutableList<RunEvent>>()
    private val _latestCheckpointByProject = mutableMapOf<String, String>()

    private val _threadByProject = mutableMapOf<String, List<BuilderThreadItem>>()
    private val _threadItems = MutableStateFlow<List<BuilderThreadItem>>(emptyList())
    val threadItems: StateFlow<List<BuilderThreadItem>> = _threadItems.asStateFlow()

    private val _historyByProject = mutableMapOf<String, List<BuildSessionHistoryEntry>>()
    private val _sessionHistory = MutableStateFlow<List<BuildSessionHistoryEntry>>(emptyList())
    val sessionHistory: StateFlow<List<BuildSessionHistoryEntry>> = _sessionHistory.asStateFlow()

    // PART C: Per-project Agent Config (DataStore), Rolling ETA Map, and Usage Quota
    private val _agentConfig = MutableStateFlow(ProjectAgentConfig())
    val agentConfig: StateFlow<ProjectAgentConfig> = _agentConfig.asStateFlow()

    private val _rollingEtaMap = MutableStateFlow<Map<String, Long>>(emptyMap())
    val rollingEtaMap: StateFlow<Map<String, Long>> = _rollingEtaMap.asStateFlow()

    private val _usageQuota = MutableStateFlow(BuilderUsageQuota())
    val usageQuota: StateFlow<BuilderUsageQuota> = _usageQuota.asStateFlow()

    private val _isEnhancingPrompt = MutableStateFlow(false)
    val isEnhancingPrompt: StateFlow<Boolean> = _isEnhancingPrompt.asStateFlow()

    private val _enhancedPromptPreviewState = MutableStateFlow<EnhancedPromptPreviewState?>(null)
    val enhancedPromptPreviewState: StateFlow<EnhancedPromptPreviewState?> = _enhancedPromptPreviewState.asStateFlow()

    private val _hasSeenCoachOverlay = MutableStateFlow(true)
    val hasSeenCoachOverlay: StateFlow<Boolean> = _hasSeenCoachOverlay.asStateFlow()

    private val _attachedImages = MutableStateFlow<List<Uri>>(emptyList())
    val attachedImages: StateFlow<List<Uri>> = _attachedImages.asStateFlow()

    private val _contextFileChips = MutableStateFlow<List<String>>(emptyList())
    val contextFileChips: StateFlow<List<String>> = _contextFileChips.asStateFlow()

    private val _isListeningMic = MutableStateFlow(false)
    val isListeningMic: StateFlow<Boolean> = _isListeningMic.asStateFlow()

    private val _previewState = MutableStateFlow<PreviewUiState>(PreviewUiState.Empty)
    val previewState: StateFlow<PreviewUiState> = _previewState.asStateFlow()

    private val _previewViewport = MutableStateFlow(PreviewViewport.PHONE)
    val previewViewport: StateFlow<PreviewViewport> = _previewViewport.asStateFlow()

    private val _fileTree = MutableStateFlow<List<BuilderFileNode>>(emptyList())
    val fileTree: StateFlow<List<BuilderFileNode>> = _fileTree.asStateFlow()

    private val _flatFilePaths = MutableStateFlow<List<String>>(emptyList())
    val flatFilePaths: StateFlow<List<String>> = _flatFilePaths.asStateFlow()

    private val _expandedFolders = MutableStateFlow<Set<String>>(setOf("src", "src/components", "src/theme", "public"))
    val expandedFolders: StateFlow<Set<String>> = _expandedFolders.asStateFlow()

    private val _filesSearchQuery = MutableStateFlow("")
    val filesSearchQuery: StateFlow<String> = _filesSearchQuery.asStateFlow()

    private val _latestRunFileActivities = MutableStateFlow<Map<String, BuilderFileOp>>(
        mapOf(
            "src/App.tsx" to BuilderFileOp.EDITED,
            "src/components/Hero.tsx" to BuilderFileOp.EDITED,
            "src/components/Pricing.tsx" to BuilderFileOp.CREATED
        )
    )
    val latestRunFileActivities: StateFlow<Map<String, BuilderFileOp>> = _latestRunFileActivities.asStateFlow()

    private val _allFileContents = MutableStateFlow<Map<String, String>>(emptyMap())
    val allFileContents: StateFlow<Map<String, String>> = _allFileContents.asStateFlow()

    private val _previousFileContents = mutableMapOf<String, String>()

    private val _isTimeTravelScrubberOpen = MutableStateFlow(false)
    val isTimeTravelScrubberOpen: StateFlow<Boolean> = _isTimeTravelScrubberOpen.asStateFlow()

    private val _scrubbedVersionIndex = MutableStateFlow(0)
    val scrubbedVersionIndex: StateFlow<Int> = _scrubbedVersionIndex.asStateFlow()

    private val _isViewingHistoricalVersion = MutableStateFlow(false)
    val isViewingHistoricalVersion: StateFlow<Boolean> = _isViewingHistoricalVersion.asStateFlow()

    private val _historicalPreviewHtml = MutableStateFlow<String?>(null)
    val historicalPreviewHtml: StateFlow<String?> = _historicalPreviewHtml.asStateFlow()

    private val _selectedHistoricalEntry = MutableStateFlow<BuildSessionHistoryEntry?>(null)
    val selectedHistoricalEntry: StateFlow<BuildSessionHistoryEntry?> = _selectedHistoricalEntry.asStateFlow()

    private val _openedCodeFile = MutableStateFlow<OpenedCodeFile?>(null)
    val openedCodeFile: StateFlow<OpenedCodeFile?> = _openedCodeFile.asStateFlow()

    private val _bannerToast = MutableStateFlow<String?>(null)
    val bannerToast: StateFlow<String?> = _bannerToast.asStateFlow()

    // ========================================================================
    // PART A, B, C, E, F, G, H: Full-screen Preview, Spark Dock, Error Center,
    // Auto-Fix loop, Tap-to-Edit, and Publish states
    // ========================================================================
    private val _dockPositionPref = MutableStateFlow(DockPositionPref())
    val dockPositionPref: StateFlow<DockPositionPref> = _dockPositionPref.asStateFlow()

    private val _isDesktopSite = MutableStateFlow(false)
    val isDesktopSite: StateFlow<Boolean> = _isDesktopSite.asStateFlow()

    private val _isImmersiveMode = MutableStateFlow(false)
    val isImmersiveMode: StateFlow<Boolean> = _isImmersiveMode.asStateFlow()

    private val _isRotateUnlocked = MutableStateFlow(false)
    val isRotateUnlocked: StateFlow<Boolean> = _isRotateUnlocked.asStateFlow()

    private val _isTapToEditActive = MutableStateFlow(false)
    val isTapToEditActive: StateFlow<Boolean> = _isTapToEditActive.asStateFlow()

    private val _pickedDomElement = MutableStateFlow<PickedDomElement?>(null)
    val pickedDomElement: StateFlow<PickedDomElement?> = _pickedDomElement.asStateFlow()

    private val _isTypingInEditComposer = MutableStateFlow(false)
    val isTypingInEditComposer: StateFlow<Boolean> = _isTypingInEditComposer.asStateFlow()

    private val _previewIssues = MutableStateFlow<List<PreviewIssue>>(emptyList())
    val previewIssues: StateFlow<List<PreviewIssue>> = _previewIssues.asStateFlow()

    private val _consoleEntries = MutableStateFlow<List<PreviewConsoleEntry>>(emptyList())
    val consoleEntries: StateFlow<List<PreviewConsoleEntry>> = _consoleEntries.asStateFlow()

    private val _networkEntries = MutableStateFlow<List<PreviewNetworkEntry>>(emptyList())
    val networkEntries: StateFlow<List<PreviewNetworkEntry>> = _networkEntries.asStateFlow()

    private val _healthReport = MutableStateFlow(PreviewHealthReport())
    val healthReport: StateFlow<PreviewHealthReport> = _healthReport.asStateFlow()

    private val _isErrorBannerDismissed = MutableStateFlow(false)
    val isErrorBannerDismissed: StateFlow<Boolean> = _isErrorBannerDismissed.asStateFlow()

    private val _sslErrorMessage = MutableStateFlow<String?>(null)
    val sslErrorMessage: StateFlow<String?> = _sslErrorMessage.asStateFlow()

    private val _isFixingInProgress = MutableStateFlow(false)
    val isFixingInProgress: StateFlow<Boolean> = _isFixingInProgress.asStateFlow()

    private val _activeFixProgressState = MutableStateFlow<FixProgressCardState?>(null)
    val activeFixProgressState: StateFlow<FixProgressCardState?> = _activeFixProgressState.asStateFlow()

    private val _unfixableIssueCardState = MutableStateFlow<PreviewIssue?>(null)
    val unfixableIssueCardState: StateFlow<PreviewIssue?> = _unfixableIssueCardState.asStateFlow()

    private val _fixedToastWithUndo = MutableStateFlow<FixedUndoToastState?>(null)
    val fixedToastWithUndo: StateFlow<FixedUndoToastState?> = _fixedToastWithUndo.asStateFlow()

    private val _activeRunState = MutableStateFlow<RunUiState?>(null)
    val activeRunState: StateFlow<RunUiState?> = _activeRunState.asStateFlow()

    private val _publishResult = MutableStateFlow<PublishResult?>(null)
    val publishResult: StateFlow<PublishResult?> = _publishResult.asStateFlow()

    private val _isPublishing = MutableStateFlow(false)
    val isPublishing: StateFlow<Boolean> = _isPublishing.asStateFlow()

    // Rate-limit & Auto-fix session counters (PART E & F)
    private var issueMinuteWindowStartMs = System.currentTimeMillis()
    private var issuesInCurrentMinute = 0
    private val fixAttemptsBySignature = mutableMapOf<String, Int>()
    private var totalFixAttemptsInSession = 0
    private var lastFixCompletedAtMs = 0L
    private var autoFixDebounceJob: Job? = null
    private var postFixVerifyJob: Job? = null
    private var latestWebViewScreenshotProvider: (() -> String?)? = null

    private var activeBuildJob: Job? = null
    private var activeRunId: String? = null
    private var etaObserverStarted = false

    fun initialize(context: Context, initialProjectId: String? = null) {
        val appCtx = context.applicationContext
        appContext = appCtx
        val repo = repository ?: BuilderRepositoryProvider.get(appCtx).also {
            repository = it
        }

        if (!etaObserverStarted) {
            etaObserverStarted = true
            viewModelScope.launch {
                BuilderPreferencesStore.observeRollingEtaMap(appCtx).collect { map ->
                    _rollingEtaMap.value = map
                }
            }
            viewModelScope.launch {
                BuilderPreferencesStore.observeDockPosition(appCtx).collect { pos ->
                    _dockPositionPref.value = pos
                }
            }
        }

        viewModelScope.launch {
            _usageQuota.value = repo.getUsageQuota()
            val list = repo.listProjects()
            _projects.value = list
            list.forEach { proj ->
                if (!_historyByProject.containsKey(proj.id)) {
                    _historyByProject[proj.id] = createInitialSeedHistory(proj)
                }
            }
            val requested = if (!initialProjectId.isNullOrBlank() && initialProjectId != "default") {
                list.firstOrNull { it.id == initialProjectId }
            } else {
                list.firstOrNull { it.id == _currentProject.value.id } ?: list.firstOrNull()
            }
            val target = requested ?: list.firstOrNull() ?: return@launch
            _currentProject.value = target
            _agentConfig.value = BuilderPreferencesStore.getProjectConfig(appCtx, target.id)
            _threadItems.value = _threadByProject[target.id].orEmpty()
            _sessionHistory.value = _historyByProject[target.id].orEmpty()
            _publishResult.value = repo.getPublishResult(target.id)
            _topStatus.value = if (target.hasBuiltOnce) BuilderTopStatus.READY else BuilderTopStatus.IDLE
            refreshFilesAndPreview(target.id)
        }
    }

    fun consumePrefilledPromptRequest() {
        _prefilledPromptRequest.value = null
    }

    fun updateAgentConfig(newConfig: ProjectAgentConfig) {
        _agentConfig.value = newConfig
        val ctx = appContext ?: return
        val projectId = _currentProject.value.id
        viewModelScope.launch {
            BuilderPreferencesStore.saveProjectConfig(ctx, projectId, newConfig)
        }
    }

    fun initCoachOverlay(context: Context) {
        viewModelScope.launch {
            BuilderPreferencesStore.observeHasSeenCoachOverlay(context).collect { seen ->
                _hasSeenCoachOverlay.value = seen
            }
        }
    }

    fun dismissCoachOverlay(context: Context) {
        _hasSeenCoachOverlay.value = true
        viewModelScope.launch {
            BuilderPreferencesStore.markCoachOverlaySeen(context)
        }
    }

    fun requestEnhancePrompt(currentDraft: String) {
        val repo = repository ?: return
        if (_isEnhancingPrompt.value) return
        viewModelScope.launch {
            _isEnhancingPrompt.value = true
            try {
                val enhanced = repo.enhancePrompt(currentDraft, _agentConfig.value.style)
                val lang = detectPromptLanguage(currentDraft)
                _enhancedPromptPreviewState.value = EnhancedPromptPreviewState(
                    original = currentDraft.ifBlank { "Create a modern SaaS web app" },
                    enhanced = enhanced,
                    langLabel = lang.label
                )
            } finally {
                _isEnhancingPrompt.value = false
            }
        }
    }

    fun applyEnhancedPrompt(onApplied: (String) -> Unit) {
        val current = _enhancedPromptPreviewState.value ?: return
        onApplied(current.enhanced)
        _enhancedPromptPreviewState.value = null
        showToast("Enhanced brief applied")
    }

    fun dismissEnhancedPromptPreview() {
        _enhancedPromptPreviewState.value = null
    }

    fun enhanceDraftPrompt(
        currentDraft: String,
        onEnhanced: (String) -> Unit
    ) {
        requestEnhancePrompt(currentDraft)
    }

    /**
     * PART A: Pure replay of a run from its in-memory event log.
     */
    fun replayRun(runId: String): RunUiState? {
        val events = _runEventsById[runId] ?: return null
        return replayRunEvents(RunUiState(runId = runId), events)
    }

    private fun createInitialSeedHistory(project: BuilderProject): List<BuildSessionHistoryEntry> {
        val now = System.currentTimeMillis()
        val v1Prompt = "Scaffold ${project.name} TypeScript workspace with responsive layout & navigation"
        val v1Summary = "Created core Vite + React 18 TypeScript entry, Tailwind tokens, and sticky Navbar component."
        val v1Files = listOf("src/main.tsx", "src/App.tsx", "src/components/Navbar.tsx")

        val v2Prompt = "Add interactive Hero section, KPI metrics grid, and billing tier toggle"
        val v2Summary = "Implemented Hero.tsx with typed props, live counter metrics, and responsive pricing tier state."
        val v2Files = listOf("src/components/Hero.tsx", "src/App.tsx", "src/index.css")

        val seedTasks = listOf(
            RunTaskUiState("task_setup", "Project setup", BuildStepState.COMPLETED, 1800L),
            RunTaskUiState("task_design", "Design system", BuildStepState.COMPLETED, 2100L),
            RunTaskUiState("task_nav_hero", "Navbar and hero", BuildStepState.COMPLETED, 3400L),
            RunTaskUiState("task_features_pricing", "Features and pricing", BuildStepState.COMPLETED, 2900L),
            RunTaskUiState("task_build_verify", "Build and verify", BuildStepState.COMPLETED, 3800L)
        )

        val v2RunState = RunUiState(
            runId = "${project.id}_seed_run_2",
            headerTitle = "Ready",
            topStatus = BuilderTopStatus.READY,
            model = BuilderModelTier.PRO,
            thinking = BuilderThinkingLevel.HIGH,
            modelBadge = "Pro - High",
            elapsedMs = 14_000L,
            tokensPerSec = 52.4f,
            filesCount = 3,
            thinkingText = "Designed typed Hero props and responsive Tailwind grid for ${project.name}.",
            tasks = seedTasks,
            fileActivities = v2Files.map {
                FileActivityUiState(
                    path = it,
                    op = BuilderFileOp.EDITED,
                    taskId = "task_nav_hero",
                    isStreaming = false,
                    addedLines = 64,
                    removedLines = 8,
                    sizeBytes = 2480
                )
            },
            buildActivity = BuildActivityUiState(
                taskId = "task_build_verify",
                isBuilding = false,
                isSucceeded = true,
                durationMs = 3800L,
                logLines = listOf("✓ 64 modules transformed.", "✓ built in 3.80s")
            ),
            summaryMarkdown = "### What I built\n- **Sections**: Interactive Hero, KPI Grid, Billing Toggle\n- **Files**: 3 files updated",
            suggestions = listOf("Add dark mode", "Add contact form"),
            previewUrl = "https://preview.sparkbuilder.local/project/${project.id}/index.html",
            checkpointId = "ckpt_seed_${project.id}",
            checkpointLabel = "Checkpoint · v1.2",
            isRunning = false,
            isCompleted = true
        )

        return listOf(
            BuildSessionHistoryEntry(
                id = "${project.id}_hist_v2",
                versionTag = "v1.2",
                timestampMs = now - 2_400_000L,
                promptTitle = v2Prompt,
                summary = v2Summary,
                filesChanged = v2Files,
                sessionItems = listOf(
                    BuilderThreadItem.UserBubble(text = v2Prompt),
                    BuilderThreadItem.AgentRunTurn(id = v2RunState.runId, runState = v2RunState)
                )
            ),
            BuildSessionHistoryEntry(
                id = "${project.id}_hist_v1",
                versionTag = "v1.1",
                timestampMs = now - 7_200_000L,
                promptTitle = v1Prompt,
                summary = v1Summary,
                filesChanged = v1Files,
                sessionItems = listOf(
                    BuilderThreadItem.UserBubble(text = v1Prompt),
                    BuilderThreadItem.AgentRunTurn(
                        id = "${project.id}_seed_run_1",
                        runState = v2RunState.copy(
                            runId = "${project.id}_seed_run_1",
                            checkpointLabel = "Checkpoint · v1.1"
                        )
                    )
                )
            )
        )
    }

    private suspend fun refreshFilesAndPreview(projectId: String) {
        val repo = repository ?: return
        val nodes = repo.listFiles(projectId)
        _fileTree.value = nodes
        val flatPaths = flattenFileNodes(nodes)
        _flatFilePaths.value = flatPaths

        // Cache all file contents for quick filename & content search (PART A)
        val contents = mutableMapOf<String, String>()
        for (path in flatPaths) {
            val fileContent = repo.readFile(projectId, path)
            contents[path] = fileContent
        }
        _allFileContents.value = contents

        val url = repo.previewUrl(projectId)
        if (url != null) {
            val html = repo.getBundledPreviewHtml(projectId)
            _previewState.value = PreviewUiState.Ready(
                previewUrl = url,
                bundledHtml = html
            )
        } else {
            _previewState.value = PreviewUiState.Empty
        }
    }

    private fun flattenFileNodes(nodes: List<BuilderFileNode>): List<String> {
        val out = mutableListOf<String>()
        fun walk(list: List<BuilderFileNode>) {
            for (node in list) {
                if (node.isDirectory) {
                    walk(node.children)
                } else {
                    out.add(node.path)
                }
            }
        }
        walk(nodes)
        return out
    }

    fun selectProject(projectId: String) {
        val target = _projects.value.firstOrNull { it.id == projectId } ?: return
        stopBuild()
        _currentProject.value = target
        _threadItems.value = _threadByProject[projectId].orEmpty()
        _sessionHistory.value = _historyByProject[projectId].orEmpty()
        _openedCodeFile.value = null
        _topStatus.value = if (target.hasBuiltOnce) BuilderTopStatus.READY else BuilderTopStatus.IDLE
        viewModelScope.launch {
            appContext?.let { ctx ->
                _agentConfig.value = BuilderPreferencesStore.getProjectConfig(ctx, projectId)
            }
            refreshFilesAndPreview(projectId)
        }
    }

    fun createNewProject(
        name: String,
        stack: BuilderStack = BuilderStack.REACT_VITE_TS,
        mode: BuilderMode = BuilderMode.WEB,
        onCreated: ((BuilderProject) -> Unit)? = null
    ) {
        val repo = repository ?: return
        stopBuild()
        viewModelScope.launch {
            val created = repo.createProject(name, stack, mode)
            _projects.value = repo.listProjects()
            _currentProject.value = created
            _threadItems.value = emptyList()
            val seed = createInitialSeedHistory(created)
            _historyByProject[created.id] = seed
            _sessionHistory.value = seed
            _openedCodeFile.value = null
            _topStatus.value = BuilderTopStatus.IDLE
            appContext?.let { ctx ->
                _agentConfig.value = BuilderPreferencesStore.getProjectConfig(ctx, created.id)
            }
            refreshFilesAndPreview(created.id)
            onCreated?.invoke(created)
        }
    }

    fun createNewBuildWithTemplate(
        context: Context,
        templateName: String,
        prompt: String,
        onCreated: ((String) -> Unit)? = null
    ) {
        val appCtx = context.applicationContext
        appContext = appCtx
        val repo = repository ?: BuilderRepositoryProvider.get(appCtx).also {
            repository = it
        }
        stopBuild()
        viewModelScope.launch {
            val created = repo.createProject(
                name = templateName,
                stack = BuilderStack.REACT_VITE_TS,
                mode = BuilderMode.WEB
            )
            _projects.value = repo.listProjects()
            _currentProject.value = created
            _threadItems.value = emptyList()
            val seed = createInitialSeedHistory(created)
            _historyByProject[created.id] = seed
            _sessionHistory.value = seed
            _openedCodeFile.value = null
            _topStatus.value = BuilderTopStatus.IDLE
            _agentConfig.value = BuilderPreferencesStore.getProjectConfig(appCtx, created.id)
            refreshFilesAndPreview(created.id)
            _prefilledPromptRequest.value = System.currentTimeMillis() to prompt
            onCreated?.invoke(created.id)
        }
    }

    /**
     * PART I: Screenshot to Site — attaches the screenshot image and prefills the prompt
     * "Recreate this design as a responsive React site" in Spark Builder.
     */
    fun openWithScreenshotToBuild(
        context: Context,
        imageUri: Uri,
        prompt: String = "Recreate this design as a responsive React site",
        onReady: ((String) -> Unit)? = null
    ) {
        val appCtx = context.applicationContext
        appContext = appCtx
        val repo = repository ?: BuilderRepositoryProvider.get(appCtx).also {
            repository = it
        }
        viewModelScope.launch {
            val list = repo.listProjects()
            _projects.value = list
            val target = list.firstOrNull { it.id == _currentProject.value.id } ?: list.firstOrNull()
            val projectId = target?.id ?: "proj_lumina_saas"
            if (target != null) {
                _currentProject.value = target
            }
            _attachedImages.value = listOf(imageUri)
            _prefilledPromptRequest.value = System.currentTimeMillis() to prompt
            onReady?.invoke(projectId)
        }
    }

    fun renameCurrentProject(newName: String) {
        renameProjectById(_currentProject.value.id, newName)
    }

    fun renameProjectById(projectId: String, newName: String) {
        val repo = repository ?: return
        viewModelScope.launch {
            val updated = repo.renameProject(projectId, newName)
            _projects.value = repo.listProjects()
            if (_currentProject.value.id == projectId) {
                _currentProject.value = updated
            }
            showToast("Renamed to \"${updated.title}\"")
        }
    }

    fun duplicateProjectById(projectId: String, onDuplicated: ((String) -> Unit)? = null) {
        val repo = repository ?: return
        viewModelScope.launch {
            val duplicated = repo.duplicateProject(projectId)
            _projects.value = repo.listProjects()
            _currentProject.value = duplicated
            _threadByProject[duplicated.id] = _threadByProject[projectId].orEmpty()
            _threadItems.value = _threadByProject[duplicated.id].orEmpty()
            val seed = _historyByProject[projectId] ?: createInitialSeedHistory(duplicated)
            _historyByProject[duplicated.id] = seed
            _sessionHistory.value = seed
            refreshFilesAndPreview(duplicated.id)
            showToast("Duplicated \"${duplicated.title}\"")
            onDuplicated?.invoke(duplicated.id)
        }
    }

    fun deleteProjectById(projectId: String) {
        val repo = repository ?: return
        viewModelScope.launch {
            repo.deleteProject(projectId)
            _threadByProject.remove(projectId)
            _historyByProject.remove(projectId)
            _runsByProject.remove(projectId)
            val remaining = repo.listProjects()
            _projects.value = remaining
            if (_currentProject.value.id == projectId) {
                val next = remaining.firstOrNull() ?: return@launch
                _currentProject.value = next
                _threadItems.value = _threadByProject[next.id].orEmpty()
                _sessionHistory.value = _historyByProject[next.id].orEmpty()
                refreshFilesAndPreview(next.id)
            }
            showToast("Build deleted")
        }
    }

    fun selectMode(mode: BuilderMode) {
        if (!mode.isEnabled) {
            showToast("${mode.label} mode is coming soon")
            return
        }
        val repo = repository ?: return
        val currentId = _currentProject.value.id
        viewModelScope.launch {
            val updated = repo.updateProjectMode(currentId, mode)
            _projects.value = repo.listProjects()
            _currentProject.value = updated
        }
    }

    fun selectStack(stack: BuilderStack) {
        val repo = repository ?: return
        val currentId = _currentProject.value.id
        viewModelScope.launch {
            val updated = repo.updateProjectStack(currentId, stack)
            _projects.value = repo.listProjects()
            _currentProject.value = updated
        }
    }

    fun selectProjectPrimaryColor(primaryColorHex: Long) {
        val repo = repository ?: return
        val currentId = _currentProject.value.id
        viewModelScope.launch {
            val updated = repo.updateProjectPrimaryColor(currentId, primaryColorHex)
            _projects.value = repo.listProjects()
            _currentProject.value = updated
        }
    }

    fun loadHistorySessionIntoThread(sessionId: String) {
        val projectId = _currentProject.value.id
        val entry = _sessionHistory.value.firstOrNull { it.id == sessionId } ?: return
        if (entry.sessionItems.isNotEmpty()) {
            val existingIds = _threadItems.value.map { it.id }.toSet()
            val toPrepend = entry.sessionItems.filterNot { existingIds.contains(it.id) }
            if (toPrepend.isNotEmpty()) {
                _threadItems.update { toPrepend + it }
                _threadByProject[projectId] = _threadItems.value
            }
            showToast("Loaded session ${entry.versionTag} into thread")
        }
    }

    fun addImageAttachment(uri: Uri) {
        _attachedImages.update { (it + uri).distinct().take(4) }
    }

    fun removeImageAttachment(uri: Uri) {
        _attachedImages.update { it.filterNot { item -> item == uri } }
    }

    fun addContextFileChip(path: String) {
        _contextFileChips.update { (it + path).distinct() }
    }

    fun removeContextFileChip(path: String) {
        _contextFileChips.update { it.filterNot { item -> item == path } }
    }

    fun setListeningMic(listening: Boolean) {
        _isListeningMic.value = listening
    }

    fun setPreviewViewport(viewport: PreviewViewport) {
        _previewViewport.value = viewport
    }

    fun reloadPreview() {
        val current = _previewState.value
        if (current is PreviewUiState.Ready) {
            _previewState.value = current.copy(reloadToken = current.reloadToken + 1)
        }
    }

    fun toggleFolderExpanded(folderPath: String) {
        _expandedFolders.update { current ->
            if (current.contains(folderPath)) current - folderPath else current + folderPath
        }
    }

    fun setFilesSearchQuery(query: String) {
        _filesSearchQuery.value = query
    }

    fun openFileInViewer(path: String) {
        val repo = repository ?: return
        val projectId = _currentProject.value.id
        viewModelScope.launch {
            val content = repo.readFile(projectId, path)
            val fileName = path.substringAfterLast('/')
            val op = _latestRunFileActivities.value[path]
            val prev = _previousFileContents[path] ?: if (op == BuilderFileOp.EDITED) {
                synthesizePreviousVersion(content)
            } else null

            _openedCodeFile.value = OpenedCodeFile(
                path = path,
                name = fileName,
                fileType = BuilderFileType.fromPath(fileName),
                content = content,
                previousContent = prev,
                op = op
            )
        }
    }

    private fun synthesizePreviousVersion(content: String): String {
        val lines = content.lines()
        if (lines.size <= 8) return content
        val keepCount = (lines.size * 0.75).toInt().coerceAtLeast(5)
        return lines.take(keepCount).joinToString("\n") + "\n}"
    }

    fun closeFileViewer() {
        _openedCodeFile.value = null
    }

    fun saveEditedFile(path: String, newContent: String) {
        val repo = repository ?: return
        val projectId = _currentProject.value.id
        val fileName = path.substringAfterLast('/')

        // Record previous content before saving
        _openedCodeFile.value?.content?.let { old ->
            _previousFileContents[path] = old
        }

        viewModelScope.launch {
            // 1. Save file in repository
            repo.saveFile(projectId, path, newContent)

            // 2. Update opened file state
            _openedCodeFile.value = _openedCodeFile.value?.copy(
                content = newContent,
                previousContent = _previousFileContents[path],
                op = BuilderFileOp.EDITED
            )

            // 3. Mark file as EDITED in latest activities
            _latestRunFileActivities.update { current ->
                current + (path to BuilderFileOp.EDITED)
            }

            // 4. Trigger simulated rebuild with top status pill progression (PART B)
            _topStatus.value = BuilderTopStatus.WRITING
            delay(350L)
            _topStatus.value = BuilderTopStatus.BUILDING
            delay(500L)
            _topStatus.value = BuilderTopStatus.READY

            // 5. Create checkpoint "Manual edit: <filename>" (PART B & C)
            val ckptLabel = "Manual edit: $fileName"
            val versionTag = "v1.${_sessionHistory.value.size + 1}"
            val newEntry = BuildSessionHistoryEntry(
                versionTag = versionTag,
                label = ckptLabel,
                timestampMs = System.currentTimeMillis(),
                promptTitle = "Manual edit: $fileName",
                summary = "Saved manual code edits to $fileName and rebuilt project.",
                filesChanged = listOf(path),
                filesSnapshot = _allFileContents.value + (path to newContent)
            )
            _sessionHistory.update { listOf(newEntry) + it }
            _historyByProject[projectId] = _sessionHistory.value

            // 6. Refresh file tree & preview
            refreshFilesAndPreview(projectId)
            showToast("Saved & rebuilt $fileName")
        }
    }

    fun renameFile(oldPath: String, newPath: String) {
        val repo = repository ?: return
        val projectId = _currentProject.value.id
        viewModelScope.launch {
            val renamed = repo.renameFile(projectId, oldPath, newPath)
            if (renamed) {
                _previousFileContents[oldPath]?.let {
                    _previousFileContents[newPath] = it
                    _previousFileContents.remove(oldPath)
                }
                if (_openedCodeFile.value?.path == oldPath) {
                    val fileName = newPath.substringAfterLast('/')
                    _openedCodeFile.value = _openedCodeFile.value?.copy(
                        path = newPath,
                        name = fileName,
                        fileType = BuilderFileType.fromPath(fileName)
                    )
                }
                refreshFilesAndPreview(projectId)
                showToast("Renamed to ${newPath.substringAfterLast('/')}")
            }
        }
    }

    fun deleteFileInTree(path: String) {
        val repo = repository ?: return
        val projectId = _currentProject.value.id
        viewModelScope.launch {
            val deleted = repo.deleteFile(projectId, path)
            if (deleted) {
                val nodes = repo.listFiles(projectId)
                _fileTree.value = nodes
                _flatFilePaths.value = flattenFileNodes(nodes)
                if (_openedCodeFile.value?.path == path) {
                    _openedCodeFile.value = null
                }
                showToast("Removed ${path.substringAfterLast('/')}")
            }
        }
    }

    // ========================================================================
    // PART C: VERSIONS (TIME TRAVEL) SCRUBBER & RESTORE
    // ========================================================================
    fun openTimeTravelScrubber() {
        _isTimeTravelScrubberOpen.value = true
        _scrubbedVersionIndex.value = 0
        _isViewingHistoricalVersion.value = false
        _historicalPreviewHtml.value = null
        _selectedHistoricalEntry.value = _sessionHistory.value.firstOrNull()
    }

    fun closeTimeTravelScrubber() {
        _isTimeTravelScrubberOpen.value = false
        _isViewingHistoricalVersion.value = false
        _historicalPreviewHtml.value = null
        _selectedHistoricalEntry.value = null
    }

    fun scrubToVersion(index: Int) {
        val entries = _sessionHistory.value
        if (index in entries.indices) {
            _scrubbedVersionIndex.value = index
            val entry = entries[index]
            _selectedHistoricalEntry.value = entry
            if (index == 0) {
                // Latest version (not historical)
                _isViewingHistoricalVersion.value = false
                _historicalPreviewHtml.value = null
            } else {
                // Historical version (read-only mode)
                _isViewingHistoricalVersion.value = true
                _historicalPreviewHtml.value = entry.bundledPreviewHtml.ifBlank {
                    generateHistoricalPreviewHtml(entry)
                }
            }
        }
    }

    private fun generateHistoricalPreviewHtml(entry: BuildSessionHistoryEntry): String {
        val proj = _currentProject.value
        val primaryHexStr = "#${proj.primaryColorHex.toString(16).takeLast(6).padStart(6, '0').uppercase()}"
        return """
            <!DOCTYPE html>
            <html lang="en">
            <head>
              <meta charset="UTF-8">
              <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0">
              <title>${proj.title} - ${entry.versionTag}</title>
              <script src="https://cdn.tailwindcss.com"></script>
              <style>
                body { background: #0B0F19; color: #F8FAFC; font-family: system-ui, -apple-system, sans-serif; }
                .glow { box-shadow: 0 0 30px rgba(59, 130, 246, 0.25); }
              </style>
            </head>
            <body class="p-6 min-h-screen flex flex-col justify-between">
              <div>
                <div class="inline-flex items-center gap-2 px-3 py-1.5 rounded-full bg-blue-500/10 border border-blue-500/20 text-blue-400 text-xs font-semibold uppercase tracking-wider mb-4">
                  <span>⏱ ${entry.versionTag}</span>
                  <span>•</span>
                  <span>${entry.label}</span>
                </div>
                <h1 class="text-3xl font-extrabold tracking-tight text-white mb-3">${proj.title}</h1>
                <p class="text-slate-400 text-sm leading-relaxed mb-6">${entry.summary}</p>
                <div class="p-4 rounded-2xl bg-slate-900/80 border border-slate-800 space-y-2">
                  <div class="text-xs font-mono text-slate-400">Files changed in this version:</div>
                  <div class="flex flex-wrap gap-1.5">
                    ${entry.filesChanged.joinToString("") { """<span class="px-2 py-0.5 rounded-md bg-blue-500/10 text-blue-300 font-mono text-xs border border-blue-500/20">$it</span>""" }}
                  </div>
                </div>
              </div>
              <div class="mt-8 pt-4 border-t border-slate-800/80 flex items-center justify-between text-xs text-slate-500">
                <span>Read-only snapshot</span>
                <span>Spark Time Travel</span>
              </div>
            </body>
            </html>
        """.trimIndent()
    }

    fun restoreVersion(sessionId: String) {
        val entry = _sessionHistory.value.firstOrNull { it.id == sessionId } ?: return
        val projectId = _currentProject.value.id
        viewModelScope.launch {
            // Non-destructive restore: creates a new checkpoint
            val restoredCount = _sessionHistory.value.size + 1
            val restoredVersionTag = "v1.$restoredCount"
            val restoredEntry = BuildSessionHistoryEntry(
                versionTag = restoredVersionTag,
                label = "Restored ${entry.versionTag}: ${entry.label}",
                timestampMs = System.currentTimeMillis(),
                promptTitle = "Restored version ${entry.versionTag}",
                summary = "Restored snapshot from ${entry.versionTag} (${entry.label}).",
                filesChanged = entry.filesChanged,
                filesSnapshot = entry.filesSnapshot
            )
            _sessionHistory.update { listOf(restoredEntry) + it }
            _historyByProject[projectId] = _sessionHistory.value
            closeTimeTravelScrubber()
            refreshFilesAndPreview(projectId)
            showToast("Restored ${entry.versionTag} (${entry.label})")
        }
    }

    // ========================================================================
    // PART D: PROJECT SETTINGS (Rename, Description, Env Vars, Delete)
    // ========================================================================
    fun updateProjectName(newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        val repo = repository ?: return
        val projectId = _currentProject.value.id
        viewModelScope.launch {
            val updated = repo.renameProject(projectId, trimmed)
            _currentProject.value = updated
            _projects.update { list -> list.map { if (it.id == projectId) updated else it } }
            showToast("Project renamed to $trimmed")
        }
    }

    fun updateProjectDescription(description: String) {
        val repo = repository ?: return
        val projectId = _currentProject.value.id
        viewModelScope.launch {
            val updated = repo.updateProjectDescription(projectId, description)
            _currentProject.value = updated
            _projects.update { list -> list.map { if (it.id == projectId) updated else it } }
        }
    }

    fun loadProjectEnvVars(onLoaded: (List<ProjectEnvVar>) -> Unit) {
        val repo = repository ?: return
        val projectId = _currentProject.value.id
        viewModelScope.launch {
            val vars = repo.getProjectEnvVars(projectId)
            onLoaded(vars)
        }
    }

    fun saveProjectEnvVars(envVars: List<ProjectEnvVar>) {
        val repo = repository ?: return
        val projectId = _currentProject.value.id
        viewModelScope.launch {
            repo.saveProjectEnvVars(projectId, envVars)
            _currentProject.update { it.copy(envVars = envVars) }
            showToast("Saved ${envVars.size} environment variables")
        }
    }

    fun deleteCurrentProject(onDeleted: () -> Unit) {
        val repo = repository ?: return
        val projectId = _currentProject.value.id
        viewModelScope.launch {
            repo.deleteProject(projectId)
            _projects.update { list -> list.filterNot { it.id == projectId } }
            val next = _projects.value.firstOrNull()
            if (next != null) {
                selectProject(next.id)
            }
            onDeleted()
        }
    }

    fun downloadProjectZip(context: Context) {
        val repo = repository ?: BuilderRepositoryProvider.get(context.applicationContext)
        val projectId = _currentProject.value.id
        viewModelScope.launch {
            val res = repo.downloadZip(projectId)
            res.onSuccess {
                showToast("Saved project .zip to Downloads/SparkAI")
            }.onFailure { e ->
                showToast("Download failed: ${e.localizedMessage ?: "error"}")
            }
        }
    }

    fun showToast(message: String?) {
        _bannerToast.value = message
    }

    /**
     * PART B: Stop button cancels the run (POST cancel) and keeps the files created so far.
     */
    fun stopBuild() {
        val projectId = _currentProject.value.id
        val runningId = activeRunId
        activeBuildJob?.cancel()
        activeBuildJob = null
        activeRunId = null

        viewModelScope.launch {
            val repo = repository ?: return@launch
            if (runningId != null) {
                repo.cancelRun(projectId, runningId)
                val nodes = repo.listFiles(projectId)
                _fileTree.value = nodes
                _flatFilePaths.value = flattenFileNodes(nodes)
            }
        }

        _topStatus.value = BuilderTopStatus.READY
        _threadItems.update { list ->
            list.map { item ->
                when (item) {
                    is BuilderThreadItem.AgentRunTurn -> {
                        if (item.runState.isRunning) {
                            val stoppedState = item.runState.copy(
                                isRunning = false,
                                isCancelled = true,
                                headerTitle = "Stopped",
                                topStatus = BuilderTopStatus.READY,
                                elapsedMs = if (item.runState.startedAtMs > 0L) {
                                    System.currentTimeMillis() - item.runState.startedAtMs
                                } else {
                                    item.runState.elapsedMs
                                }
                            )
                            _runsByProject.getOrPut(projectId) { linkedMapOf() }[stoppedState.runId] = stoppedState
                            item.copy(runState = stoppedState)
                        } else {
                            item
                        }
                    }
                    is BuilderThreadItem.SparkBuildTurn -> {
                        if (item.isStreaming) {
                            item.copy(isStreaming = false)
                        } else {
                            item
                        }
                    }
                    else -> item
                }
            }
        }
        _threadByProject[projectId] = _threadItems.value
    }

    /**
     * Handles "/undo" slash command by restoring the previous checkpoint's files.
     */
    fun undoToLastCheckpoint(context: Context) {
        val repo = repository ?: BuilderRepositoryProvider.get(context.applicationContext)
        val projectId = _currentProject.value.id
        val ckptId = _latestCheckpointByProject[projectId] ?: "ckpt_prev_$projectId"
        viewModelScope.launch {
            val restored = repo.restoreCheckpoint(projectId, ckptId)
            refreshFilesAndPreview(projectId)
            if (restored) {
                SparkHaptics.soft(context)
                showToast("Restored files to previous checkpoint")
            } else {
                showToast("No earlier checkpoint available to undo")
            }
        }
    }

    fun retryRun(runId: String, context: Context) {
        val projectId = _currentProject.value.id
        val prevState = _runsByProject[projectId]?.get(runId)
        val req = prevState?.request
        if (req != null) {
            // Clear one-shot simulate error flag on retry so it succeeds cleanly
            if ( _agentConfig.value.simulateBuildErrorOnce) {
                updateAgentConfig(_agentConfig.value.copy(simulateBuildErrorOnce = false))
            }
            submitPrompt(
                prompt = req.prompt,
                context = context,
                overrideSimulateErrorOnce = false
            )
        } else {
            submitPrompt(
                prompt = "Rebuild and verify all TypeScript components",
                context = context,
                overrideSimulateErrorOnce = false
            )
        }
    }

    /**
     * PART A, B, C, D: Starts an Agent Run with RunRequest, streams all 24 RunEvents through
     * the pure reduceRunEvent(RunUiState, RunEvent) reducer, reconnects with Last-Event-ID on
     * transient connection drop, and triggers haptics on TaskCompleted and Ready.
     */
    fun submitPrompt(
        prompt: String,
        context: Context,
        overrideSimulateErrorOnce: Boolean? = null
    ) {
        val appCtx = context.applicationContext
        appContext = appCtx
        val repo = repository ?: BuilderRepositoryProvider.get(appCtx).also { repository = it }
        val trimmed = prompt.trim()
        val images = _attachedImages.value
        val contextFiles = _contextFileChips.value
        if (trimmed.isEmpty() && images.isEmpty() && contextFiles.isEmpty()) return

        // Handle /undo command directly without starting a build run
        if (trimmed.equals("/undo", ignoreCase = true)) {
            undoToLastCheckpoint(context)
            return
        }

        // Offline check
        if (!isDeviceOnline(context)) {
            _topStatus.value = BuilderTopStatus.ERROR
            showToast("You're offline. Reconnect to the internet and try again.")
            return
        }

        val projectId = _currentProject.value.id
        val currentProj = _currentProject.value
        val cfg = _agentConfig.value
        _attachedImages.value = emptyList()
        _contextFileChips.value = emptyList()

        val simulateFail = overrideSimulateErrorOnce ?: cfg.simulateBuildErrorOnce
        if (cfg.simulateBuildErrorOnce && overrideSimulateErrorOnce == null) {
            // Reset debug switch after consuming it once ("make a build fail once to demo Auto-fix")
            updateAgentConfig(cfg.copy(simulateBuildErrorOnce = false))
        }

        val effectivePrompt = buildString {
            if (contextFiles.isNotEmpty()) {
                append("Update ")
                append(contextFiles.joinToString(", ") { "`@$it`" })
                append(": ")
            }
            append(trimmed.ifEmpty { "Enhance the selected components with polished TypeScript state." })
        }

        val request = RunRequest(
            prompt = effectivePrompt,
            attachments = images,
            mode = currentProj.mode,
            stack = currentProj.stack,
            model = cfg.model,
            thinking = cfg.thinking,
            planFirst = cfg.planFirst,
            parallel = cfg.parallel,
            autoFix = cfg.autoFix,
            style = cfg.style,
            contextFiles = contextFiles,
            parentCheckpoint = _latestCheckpointByProject[projectId],
            simulateBuildErrorOnce = simulateFail
        )

        val userBubble = BuilderThreadItem.UserBubble(
            text = trimmed.ifEmpty { "Update ${contextFiles.joinToString(", ")}" },
            imageUris = images,
            contextFilePaths = contextFiles,
            styleLabel = cfg.style.label
        )

        val runId = "run_${UUID.randomUUID().toString().take(8)}"
        val startTimestamp = System.currentTimeMillis()
        val initialRunState = RunUiState(
            runId = runId,
            request = request,
            headerTitle = "Planning",
            topStatus = BuilderTopStatus.PLANNING,
            model = cfg.model,
            thinking = cfg.thinking,
            modelBadge = cfg.badgeText,
            startedAtMs = startTimestamp,
            isRunning = true
        )

        _runsByProject.getOrPut(projectId) { linkedMapOf() }[runId] = initialRunState
        _runEventsById[runId] = mutableListOf()

        val agentTurn = BuilderThreadItem.AgentRunTurn(
            id = runId,
            runState = initialRunState
        )

        _threadItems.update { it + userBubble + agentTurn }
        _threadByProject[projectId] = _threadItems.value

        activeBuildJob?.cancel()
        activeRunId = runId
        activeBuildJob = viewModelScope.launch {
            _topStatus.value = BuilderTopStatus.PLANNING
            _previewState.value = PreviewUiState.Building
            repo.updateProjectStatus(projectId, BuilderProjectStatus.BUILDING)
            _projects.value = repo.listProjects()
            _projects.value.firstOrNull { it.id == projectId }?.let { _currentProject.value = it }

            var currentState = initialRunState
            var reconnectAttempts = 0
            val maxReconnectAttempts = 2

            while (true) {
                try {
                    repo.streamRun(
                        projectId = projectId,
                        runId = runId,
                        request = request,
                        lastEventId = currentState.lastEventId
                    ).collect { event ->
                        // Record in event log for pure replay
                        _runEventsById.getOrPut(runId) { mutableListOf() }.add(event)

                        // Pure reducer transition: reducer(RunUiState, RunEvent) -> RunUiState
                        val nextState = reduceRunEvent(currentState, event).let { reduced ->
                            val nowElapsed = (System.currentTimeMillis() - startTimestamp).coerceAtLeast(100L)
                            reduced.copy(elapsedMs = nowElapsed)
                        }
                        currentState = nextState
                        _activeRunState.value = nextState
                        _topStatus.value = nextState.topStatus
                        updateAgentTurnState(projectId, runId, nextState)

                        // Handle side effects & haptics per event
                        when (event) {
                            is RunEvent.TaskCompleted -> {
                                // QUALITY: Soft haptics on a task done
                                SparkHaptics.soft(appCtx)
                            }

                            is RunEvent.FileCompleted -> {
                                // Keep file tree live as files finish streaming
                                val nodes = repo.listFiles(projectId)
                                _fileTree.value = nodes
                                _flatFilePaths.value = flattenFileNodes(nodes)
                            }

                            is RunEvent.CheckpointCreated -> {
                                _latestCheckpointByProject[projectId] = event.checkpointId
                            }

                            is RunEvent.BuildSucceeded -> {
                                repo.updateProjectStatus(projectId, BuilderProjectStatus.READY)
                                val nodes = repo.listFiles(projectId)
                                _fileTree.value = nodes
                                _flatFilePaths.value = flattenFileNodes(nodes)
                                _projects.value = repo.listProjects()
                                _projects.value.firstOrNull { it.id == projectId }?.let {
                                    _currentProject.value = it
                                }
                                val html = repo.getBundledPreviewHtml(projectId)
                                _previewIssues.value = emptyList()
                                _sslErrorMessage.value = null
                                _previewState.value = PreviewUiState.Ready(
                                    previewUrl = event.previewUrl,
                                    bundledHtml = html,
                                    reloadToken = ((_previewState.value as? PreviewUiState.Ready)?.reloadToken ?: 0) + 1
                                )
                            }

                            is RunEvent.BuildFailed -> {
                                // Record build errors into PreviewIssue list as well
                                event.errors.forEach { errLine ->
                                    val loc = parseFileAndLineFromText(errLine)
                                    recordPreviewIssue(
                                        kind = PreviewIssueKind.BUILD,
                                        severity = PreviewIssueSeverity.ERROR,
                                        message = errLine,
                                        file = loc.first.ifBlank { "src/App.tsx" },
                                        line = loc.second.takeIf { it > 0 } ?: 42,
                                        stack = event.errors.joinToString("\n"),
                                        isOwnCode = true
                                    )
                                }
                                if (!request.autoFix) {
                                    repo.updateProjectStatus(projectId, BuilderProjectStatus.ERROR)
                                    _projects.value = repo.listProjects()
                                    _previewState.value = PreviewUiState.Error(
                                        log = event.errors.joinToString("\n")
                                    )
                                }
                            }

                            is RunEvent.RunCompleted -> {
                                // QUALITY: Success haptic on Ready
                                SparkHaptics.success(appCtx)
                                _usageQuota.value = repo.getUsageQuota()
                                val totalDuration = (System.currentTimeMillis() - startTimestamp).coerceAtLeast(2000L)
                                BuilderPreferencesStore.recordCompletedRunDuration(
                                    context = appCtx,
                                    model = nextState.model,
                                    thinking = nextState.thinking,
                                    durationMs = totalDuration
                                )
                                val currentHist = _historyByProject[projectId].orEmpty()
                                val nextMinor = currentHist.size + 1
                                val newEntry = BuildSessionHistoryEntry(
                                    versionTag = "v1.$nextMinor",
                                    timestampMs = System.currentTimeMillis(),
                                    promptTitle = trimmed.ifEmpty { "Component update" }.take(68),
                                    summary = "Built ${nextState.filesCount} TypeScript files with ${nextState.modelBadge}.",
                                    filesChanged = nextState.fileActivities.map { it.path },
                                    sessionItems = listOf(
                                        userBubble,
                                        BuilderThreadItem.AgentRunTurn(id = runId, runState = nextState)
                                    )
                                )
                                val updatedHistory = listOf(newEntry) + currentHist
                                _historyByProject[projectId] = updatedHistory
                                _sessionHistory.value = updatedHistory
                            }

                            is RunEvent.RunFailed -> {
                                SparkHaptics.warning(appCtx)
                                _usageQuota.value = repo.getUsageQuota()
                            }

                            else -> Unit
                        }
                    }
                    break
                } catch (ce: CancellationException) {
                    throw ce
                } catch (ioe: IOException) {
                    // PART A: On connection loss reconnect with Last-Event-ID and show "Reconnecting..." in header
                    if (reconnectAttempts < maxReconnectAttempts) {
                        reconnectAttempts += 1
                        currentState = currentState.copy(
                            isReconnecting = true,
                            headerTitle = "Reconnecting..."
                        )
                        updateAgentTurnState(projectId, runId, currentState)
                        delay(1100L)
                        continue
                    } else {
                        val failEvent = RunEvent.RunFailed(
                            code = "NETWORK_LOST",
                            message = ioe.localizedMessage ?: "Connection lost while streaming build."
                        )
                        currentState = reduceRunEvent(currentState, failEvent)
                        _topStatus.value = BuilderTopStatus.ERROR
                        updateAgentTurnState(projectId, runId, currentState)
                        break
                    }
                } catch (e: Exception) {
                    val failEvent = RunEvent.RunFailed(
                        code = "BUILD_EXCEPTION",
                        message = e.localizedMessage ?: "Unexpected agent error"
                    )
                    currentState = reduceRunEvent(currentState, failEvent)
                    _topStatus.value = BuilderTopStatus.ERROR
                    updateAgentTurnState(projectId, runId, currentState)
                    break
                }
            }
            if (activeRunId == runId) {
                activeRunId = null
            }
        }
    }

    private fun updateAgentTurnState(
        projectId: String,
        runId: String,
        newState: RunUiState
    ) {
        _runsByProject.getOrPut(projectId) { linkedMapOf() }[runId] = newState
        _threadItems.update { list ->
            list.map { item ->
                if (item is BuilderThreadItem.AgentRunTurn && item.id == runId) {
                    item.copy(runState = newState)
                } else {
                    item
                }
            }
        }
        _threadByProject[projectId] = _threadItems.value
    }

    // ========================================================================
    // PART A, B, D, E, F, G, H: Preview & Spark Dock Actions
    // ========================================================================

    fun saveDockPosition(position: DockPositionPref) {
        _dockPositionPref.value = position
        val ctx = appContext ?: return
        viewModelScope.launch {
            BuilderPreferencesStore.saveDockPosition(ctx, position)
        }
    }

    fun toggleDesktopSite() {
        _isDesktopSite.update { !it }
    }

    fun toggleImmersiveMode() {
        _isImmersiveMode.update { !it }
    }

    fun toggleRotateUnlocked() {
        _isRotateUnlocked.update { !it }
    }

    fun setTapToEditActive(active: Boolean) {
        _isTapToEditActive.value = active
        if (!active) {
            _pickedDomElement.value = null
            _isTypingInEditComposer.value = false
        }
    }

    fun clearPickedDomElement() {
        _pickedDomElement.value = null
        _isTypingInEditComposer.value = false
    }

    fun setTypingInEditComposer(isTyping: Boolean) {
        _isTypingInEditComposer.value = isTyping
    }

    fun registerWebViewScreenshotProvider(provider: (() -> String?)?) {
        latestWebViewScreenshotProvider = provider
    }

    fun dismissErrorBanner() {
        _isErrorBannerDismissed.value = true
    }

    fun dismissUnfixableCard() {
        _unfixableIssueCardState.value = null
    }

    fun dismissFixedUndoToast() {
        _fixedToastWithUndo.value = null
    }

    fun clearConsoleEntries() {
        _consoleEntries.value = emptyList()
    }

    fun clearNetworkEntries() {
        _networkEntries.value = emptyList()
    }

    fun clearAllIssues() {
        _previewIssues.value = emptyList()
        recomputeHealthReport()
    }

    /**
     * PART D: Parses stack lines like /src/components/Hero.tsx:42:13 into file and line.
     */
    fun parseFileAndLineFromText(raw: String): Pair<String, Int> {
        val regex = Regex("""((?:/?src/|[a-zA-Z0-9_.\-/]+\.(?:tsx|ts|jsx|js|html|css))):(\d+)(?::(\d+))?""", RegexOption.IGNORE_CASE)
        val match = regex.find(raw)
        if (match != null) {
            val rawPath = match.groupValues[1]
                .replace(Regex("^https?://[^/]+/"), "")
                .trimStart('/')
            val line = match.groupValues[2].toIntOrNull() ?: 1
            return rawPath to line
        }
        return "src/components/Hero.tsx" to 42
    }

    /**
     * PART E: Classifies whether an issue is own-code (file under src/ or project origin URL)
     * vs external (extensions, other hosts). External issues and warnings never trigger auto-fix.
     */
    private fun classifyIsOwnCode(fileOrUrl: String, message: String): Boolean {
        val normalized = fileOrUrl.trim()
        if (normalized.contains("chrome-extension://", ignoreCase = true) ||
            normalized.contains("moz-extension://", ignoreCase = true) ||
            message.contains("extension", ignoreCase = true) && normalized.isBlank()
        ) {
            return false
        }
        if (normalized.startsWith("http://", ignoreCase = true) ||
            normalized.startsWith("https://", ignoreCase = true)
        ) {
            return normalized.contains(BuilderConfig.PREVIEW_HOST, ignoreCase = true)
        }
        return normalized.isEmpty() ||
            normalized.startsWith("src/") ||
            normalized.startsWith("/src/") ||
            normalized.endsWith(".tsx") ||
            normalized.endsWith(".ts") ||
            normalized.endsWith(".css") ||
            normalized.endsWith(".html")
    }

    /**
     * PART D & E: Receives JSON messages `{t, ...}` from `assets/preview-agent.js` via
     * `WebViewCompat.addWebMessageListener` ("__sparkBridge").
     */
    fun onBridgeMessageReceived(
        rawJson: String,
        onScrollDelta: ((dy: Int, scrollY: Int) -> Unit)? = null
    ) {
        val obj = runCatching { JSONObject(rawJson) }.getOrNull() ?: return
        when (obj.optString("t")) {
            "console" -> {
                val level = obj.optString("level", "log").lowercase()
                val argsText = obj.optString("args", "").take(500)
                val parsedLoc = parseFileAndLineFromText(argsText)
                val file = obj.optString("file").ifBlank { parsedLoc.first }
                val line = obj.optInt("line", parsedLoc.second)
                val entry = PreviewConsoleEntry(
                    level = level,
                    message = argsText,
                    file = file,
                    line = line,
                    timestampMs = obj.optLong("ts", System.currentTimeMillis())
                )
                _consoleEntries.update { (it + entry).takeLast(200) }
                if (level == "warn") {
                    recordPreviewIssue(
                        kind = PreviewIssueKind.RUNTIME,
                        severity = PreviewIssueSeverity.WARNING,
                        message = argsText,
                        file = file.ifBlank { "src/App.tsx" },
                        line = if (line > 0) line else 1,
                        stack = argsText,
                        isOwnCode = classifyIsOwnCode(file, argsText)
                    )
                }
            }

            "error" -> {
                val rawKind = obj.optString("kind", "runtime")
                val kind = when (rawKind) {
                    "promise" -> PreviewIssueKind.PROMISE
                    "resource" -> PreviewIssueKind.RESOURCE
                    else -> PreviewIssueKind.RUNTIME
                }
                val msg = obj.optString("message", "Uncaught runtime error")
                val stack = obj.optString("stack", msg)
                val parsed = parseFileAndLineFromText("$stack\n$msg")
                val file = obj.optString("file").trimStart('/').ifBlank { parsed.first }
                val line = obj.optInt("line", parsed.second).takeIf { it > 0 } ?: 42
                val ownCode = classifyIsOwnCode(file, msg)
                recordPreviewIssue(
                    kind = kind,
                    severity = PreviewIssueSeverity.ERROR,
                    message = msg,
                    file = file,
                    line = line,
                    stack = stack,
                    isOwnCode = ownCode
                )
            }

            "net" -> {
                val url = obj.optString("url", "")
                val method = obj.optString("method", "GET")
                val status = obj.optInt("status", 0)
                val ms = obj.optLong("ms", 0L)
                val ok = obj.optBoolean("ok", status in 200..399)
                val netEntry = PreviewNetworkEntry(
                    method = method,
                    url = url,
                    status = status,
                    durationMs = ms,
                    ok = ok
                )
                _networkEntries.update { (it + netEntry).takeLast(200) }

                if (!ok) {
                    val ownHost = classifyIsOwnCode(url, "")
                    val loc = parseFileAndLineFromText(url)
                    recordPreviewIssue(
                        kind = PreviewIssueKind.NETWORK,
                        severity = if (ownHost) PreviewIssueSeverity.ERROR else PreviewIssueSeverity.WARNING,
                        message = "$method ${url.substringAfter(BuilderConfig.PREVIEW_HOST).ifBlank { url }} failed (${if (status > 0) "HTTP $status" else "Network error"})",
                        file = if (ownHost) "src/components/PricingGrid.tsx" else loc.first,
                        line = if (ownHost) 74 else loc.second,
                        stack = "$method $url -> status $status (${ms}ms)",
                        isOwnCode = ownHost
                    )
                } else {
                    recomputeHealthReport()
                }
            }

            "blank" -> {
                val msg = obj.optString("message", "Blank page: no visible text, image, canvas, or SVG 2.5s after load")
                val file = obj.optString("file", "src/App.tsx").trimStart('/')
                val line = obj.optInt("line", 18)
                recordPreviewIssue(
                    kind = PreviewIssueKind.BLANK_PAGE,
                    severity = PreviewIssueSeverity.ERROR,
                    message = msg,
                    file = file,
                    line = line,
                    stack = msg,
                    isOwnCode = true
                )
            }

            "overflow" -> {
                val px = obj.optInt("overflowPx", 0)
                val selector = obj.optString("selector", "body")
                val file = obj.optString("file", "src/components/Hero.tsx").trimStart('/')
                val line = obj.optInt("line", 48)
                val msg = obj.optString("message", "Sideways scroll overflow by ${px}px on $selector")
                if (px > 2) {
                    recordPreviewIssue(
                        kind = PreviewIssueKind.OVERFLOW,
                        severity = PreviewIssueSeverity.WARNING,
                        message = msg,
                        file = file,
                        line = line,
                        stack = msg,
                        isOwnCode = true
                    )
                }
            }

            "health" -> {
                val textLen = obj.optInt("textLength", 0)
                val brokenImgs = obj.optInt("brokenImagesCount", 0)
                val overflowPx = obj.optInt("overflowPx", 0)
                val overflowSelector = obj.optString("overflowSelector", "")
                val hasVisible = obj.optBoolean("hasVisibleContent", textLen > 0)
                updateHealthFromAgent(
                    hasVisibleContent = hasVisible,
                    textLength = textLen,
                    brokenImagesCount = brokenImgs,
                    overflowPx = overflowPx,
                    overflowSelector = overflowSelector
                )
            }

            "scroll" -> {
                val dy = obj.optInt("dy", 0)
                val scrollY = obj.optInt("scrollY", 0)
                onScrollDelta?.invoke(dy, scrollY)
            }

            "pick" -> {
                val tag = obj.optString("tag", "div")
                val text = obj.optString("text", "")
                val rectObj = obj.optJSONObject("rect")
                val source = obj.optString("source", "src/components/Hero.tsx:34")
                val picked = PickedDomElement(
                    tag = tag,
                    text = text,
                    rectX = rectObj?.optInt("x", 0) ?: 0,
                    rectY = rectObj?.optInt("y", 0) ?: 0,
                    rectW = rectObj?.optInt("w", 0) ?: 0,
                    rectH = rectObj?.optInt("h", 0) ?: 0,
                    source = source
                )
                _pickedDomElement.value = picked
                appContext?.let { SparkHaptics.tick(it) }
            }
        }
    }

    fun onWebViewResourceError(url: String, errorCode: Int, description: String) {
        val ownCode = classifyIsOwnCode(url, description)
        recordPreviewIssue(
            kind = PreviewIssueKind.RESOURCE,
            severity = if (ownCode) PreviewIssueSeverity.ERROR else PreviewIssueSeverity.WARNING,
            message = "WebView error ($errorCode): $description",
            file = if (ownCode) "src/App.tsx" else url,
            line = 1,
            stack = "$url -> $description ($errorCode)",
            isOwnCode = ownCode
        )
    }

    fun onWebViewHttpError(url: String, statusCode: Int, reasonPhrase: String) {
        val ownCode = classifyIsOwnCode(url, reasonPhrase)
        recordPreviewIssue(
            kind = PreviewIssueKind.HTTP,
            severity = if (ownCode && statusCode >= 500) PreviewIssueSeverity.ERROR else PreviewIssueSeverity.WARNING,
            message = "HTTP $statusCode ${reasonPhrase.ifBlank { "Error" }} on ${url.substringAfter(BuilderConfig.PREVIEW_HOST).ifBlank { url }}",
            file = if (ownCode) "src/components/PricingGrid.tsx" else url,
            line = if (ownCode) 74 else 1,
            stack = "HTTP $statusCode $url",
            isOwnCode = ownCode
        )
    }

    fun onWebViewSslError(primaryError: String, url: String) {
        val msg = "SSL Certificate Error ($primaryError) for $url — load cancelled for security."
        _sslErrorMessage.value = msg
        recordPreviewIssue(
            kind = PreviewIssueKind.SSL,
            severity = PreviewIssueSeverity.ERROR,
            message = msg,
            file = "index.html",
            line = 1,
            stack = msg,
            isOwnCode = true
        )
    }

    /**
     * PART E: Normalizes into PreviewIssue, deduplicates by signature, keeps count,
     * caps at 20 issues per minute, and schedules Auto-Fix if enabled and own-code ERROR.
     */
    fun recordPreviewIssue(
        kind: PreviewIssueKind,
        severity: PreviewIssueSeverity,
        message: String,
        file: String,
        line: Int,
        stack: String = "",
        isOwnCode: Boolean = true
    ) {
        val now = System.currentTimeMillis()
        if (now - issueMinuteWindowStartMs >= 60_000L) {
            issueMinuteWindowStartMs = now
            issuesInCurrentMinute = 0
        }

        val normalizedFile = file.trimStart('/').ifBlank { "src/components/Hero.tsx" }
        val normalizedMsg = message.trim().ifBlank { "Unexpected issue in $normalizedFile" }
        val signature = "${kind.name}:$normalizedFile:$line:${normalizedMsg.take(80)}"

        var isNewError = false
        _previewIssues.update { existing ->
            val idx = existing.indexOfFirst { it.signature == signature }
            if (idx >= 0) {
                val prev = existing[idx]
                existing.toMutableList().apply {
                    set(idx, prev.copy(count = prev.count + 1))
                }
            } else {
                // Cap at 20 new issues per minute
                if (issuesInCurrentMinute >= 20) {
                    return@update existing
                }
                issuesInCurrentMinute += 1
                isNewError = severity == PreviewIssueSeverity.ERROR
                existing + PreviewIssue(
                    kind = kind,
                    severity = severity,
                    message = normalizedMsg,
                    file = normalizedFile,
                    line = line,
                    count = 1,
                    firstSeen = now,
                    signature = signature,
                    isOwnCode = isOwnCode,
                    stack = stack
                )
            }
        }

        if (isNewError) {
            _isErrorBannerDismissed.value = false
        }

        recomputeHealthReport()

        // PART F: With Auto-fix on, wait 1.5s after the first own-code error (to collect related ones),
        // then start a fix run. External issues and warnings never trigger auto-fix.
        if (severity == PreviewIssueSeverity.ERROR && isOwnCode && _agentConfig.value.autoFix) {
            scheduleAutoFixAfterCollectWindow()
        }
    }

    private fun updateHealthFromAgent(
        hasVisibleContent: Boolean,
        textLength: Int,
        brokenImagesCount: Int,
        overflowPx: Int,
        overflowSelector: String
    ) {
        val issues = _previewIssues.value
        val hasRuntimeOrBuildErrors = issues.any {
            it.severity == PreviewIssueSeverity.ERROR &&
                (it.kind == PreviewIssueKind.RUNTIME ||
                    it.kind == PreviewIssueKind.PROMISE ||
                    it.kind == PreviewIssueKind.BUILD ||
                    it.kind == PreviewIssueKind.BLANK_PAGE)
        }
        val hasFailedPreviewRequests = _networkEntries.value.any {
            !it.ok && it.url.contains(BuilderConfig.PREVIEW_HOST, ignoreCase = true)
        } || issues.any {
            it.isOwnCode && (it.kind == PreviewIssueKind.NETWORK || it.kind == PreviewIssueKind.HTTP)
        }

        _healthReport.value = PreviewHealthReport(
            pageLoaded = true,
            bodyNotEmpty = hasVisibleContent && textLength > 0,
            noRuntimeOrBuildErrors = !hasRuntimeOrBuildErrors,
            noFailedPreviewHostRequests = !hasFailedPreviewRequests,
            noSidewaysOverflow = overflowPx <= 2,
            noBrokenImages = brokenImagesCount == 0,
            overflowPx = overflowPx,
            overflowSelector = overflowSelector,
            brokenImagesCount = brokenImagesCount,
            textLength = textLength,
            evaluatedAtMs = System.currentTimeMillis()
        )
    }

    private fun recomputeHealthReport() {
        val prev = _healthReport.value
        val issues = _previewIssues.value
        val hasBlank = issues.any { it.kind == PreviewIssueKind.BLANK_PAGE }
        val hasRuntimeOrBuildErrors = issues.any {
            it.severity == PreviewIssueSeverity.ERROR &&
                (it.kind == PreviewIssueKind.RUNTIME ||
                    it.kind == PreviewIssueKind.PROMISE ||
                    it.kind == PreviewIssueKind.BUILD ||
                    it.kind == PreviewIssueKind.BLANK_PAGE)
        }
        val hasFailedPreviewRequests = _networkEntries.value.any {
            !it.ok && it.url.contains(BuilderConfig.PREVIEW_HOST, ignoreCase = true)
        } || issues.any {
            it.isOwnCode && (it.kind == PreviewIssueKind.NETWORK || it.kind == PreviewIssueKind.HTTP)
        }
        val hasOverflow = issues.any { it.kind == PreviewIssueKind.OVERFLOW }

        _healthReport.value = prev.copy(
            pageLoaded = _previewState.value is PreviewUiState.Ready,
            bodyNotEmpty = if (hasBlank) false else prev.bodyNotEmpty || (_previewState.value is PreviewUiState.Ready),
            noRuntimeOrBuildErrors = !hasRuntimeOrBuildErrors,
            noFailedPreviewHostRequests = !hasFailedPreviewRequests,
            noSidewaysOverflow = !hasOverflow && prev.overflowPx <= 2,
            evaluatedAtMs = System.currentTimeMillis()
        )
    }

    /**
     * PART F: Waits 1.5s after the first own-code error (to collect related ones),
     * respects:
     * - paused while the user types in the Tap-to-Edit composer
     * - at most 2 attempts per signature
     * - at most 4 attempts per session
     * - 20s cooldown between auto-fix runs
     */
    private fun scheduleAutoFixAfterCollectWindow() {
        if (_isFixingInProgress.value) return
        if (autoFixDebounceJob?.isActive == true) return

        autoFixDebounceJob = viewModelScope.launch {
            delay(1500L)

            // Pause while user types in the edit composer
            while (_isTypingInEditComposer.value) {
                delay(500L)
            }

            if (!_agentConfig.value.autoFix || _isFixingInProgress.value) return@launch

            val ownCodeErrors = _previewIssues.value.filter {
                it.isOwnCode && it.severity == PreviewIssueSeverity.ERROR
            }
            val targetIssue = ownCodeErrors.firstOrNull() ?: return@launch

            // Session limit: max 4 auto-fix attempts per session
            if (totalFixAttemptsInSession >= 4) {
                return@launch
            }

            // Per-signature limit: max 2 attempts per signature
            val prevAttemptsForSig = fixAttemptsBySignature[targetIssue.signature] ?: 0
            if (prevAttemptsForSig >= 2) {
                _unfixableIssueCardState.value = targetIssue
                return@launch
            }

            // 20s cooldown between auto-fix runs (only after at least one completed fix)
            val now = System.currentTimeMillis()
            val elapsedSinceLastFix = now - lastFixCompletedAtMs
            if (lastFixCompletedAtMs > 0L && elapsedSinceLastFix < 20_000L && prevAttemptsForSig == 0) {
                delay(20_000L - elapsedSinceLastFix)
            }

            val ctx = appContext ?: return@launch
            startFixFlow(
                issuesToFix = ownCodeErrors,
                context = ctx,
                isManualTrigger = false
            )
        }
    }

    /**
     * PART F: Starts a `fix` run (either automatically after the 1.5s collect window or when
     * the user taps "Fix" / "Fix this" / "Fix all").
     */
    fun triggerManualFixAll(context: Context, specificIssue: PreviewIssue? = null) {
        autoFixDebounceJob?.cancel()
        val issues = if (specificIssue != null) {
            listOf(specificIssue)
        } else {
            _previewIssues.value.filter { it.isOwnCode }.ifEmpty { _previewIssues.value }
        }
        if (issues.isEmpty()) return
        startFixFlow(issuesToFix = issues, context = context, isManualTrigger = true)
    }

    private fun startFixFlow(
        issuesToFix: List<PreviewIssue>,
        context: Context,
        isManualTrigger: Boolean,
        forcedAttemptNumber: Int? = null
    ) {
        val appCtx = context.applicationContext
        appContext = appCtx
        val repo = repository ?: BuilderRepositoryProvider.get(appCtx).also { repository = it }
        if (_isFixingInProgress.value) return

        val primaryIssue = issuesToFix.firstOrNull() ?: return
        val sig = primaryIssue.signature
        val prevAttempts = fixAttemptsBySignature[sig] ?: 0
        val nextAttempt = forcedAttemptNumber ?: (prevAttempts + 1).coerceAtMost(2)

        if (!isManualTrigger && prevAttempts >= 2) {
            _unfixableIssueCardState.value = primaryIssue
            return
        }

        fixAttemptsBySignature[sig] = nextAttempt
        totalFixAttemptsInSession += 1

        val projectId = _currentProject.value.id
        val currentProj = _currentProject.value
        val cfg = _agentConfig.value
        val preFixCheckpointId = _latestCheckpointByProject[projectId] ?: "ckpt_prev_$projectId"

        val needsScreenshot = issuesToFix.any {
            it.kind == PreviewIssueKind.BLANK_PAGE || it.kind == PreviewIssueKind.OVERFLOW
        }
        val screenshotB64 = if (needsScreenshot) {
            runCatching { latestWebViewScreenshotProvider?.invoke() }.getOrNull()
        } else {
            null
        }

        val consoleTail30 = _consoleEntries.value
            .takeLast(30)
            .map { "[${it.level.uppercase()}] ${it.message}" }

        val shortFile = primaryIssue.file.substringAfterLast('/').ifBlank { "Hero.tsx" }
        val promptText = "Fix ${primaryIssue.shortLocation}: ${primaryIssue.shortMessage}"

        val request = RunRequest(
            prompt = promptText,
            mode = currentProj.mode,
            stack = currentProj.stack,
            model = cfg.model,
            thinking = cfg.thinking,
            planFirst = cfg.planFirst,
            parallel = cfg.parallel,
            autoFix = cfg.autoFix,
            style = cfg.style,
            contextFiles = issuesToFix.map { it.file }.distinct(),
            parentCheckpoint = preFixCheckpointId,
            kind = BuilderRunKind.FIX,
            errors = issuesToFix,
            consoleTail = consoleTail30,
            screenshotBase64 = screenshotB64,
            attempt = nextAttempt
        )

        val runId = "run_fix_${UUID.randomUUID().toString().take(8)}"
        val startTimestamp = System.currentTimeMillis()
        val initialRunState = RunUiState(
            runId = runId,
            request = request,
            headerTitle = "Fixing $shortFile ($nextAttempt/2)",
            topStatus = BuilderTopStatus.WRITING,
            model = cfg.model,
            thinking = cfg.thinking,
            modelBadge = cfg.badgeText,
            startedAtMs = startTimestamp,
            isRunning = true
        )

        _runsByProject.getOrPut(projectId) { linkedMapOf() }[runId] = initialRunState
        _runEventsById[runId] = mutableListOf()

        // Also add to Builder thread so the same live steps appear in the Agent Card in Builder!
        val agentTurn = BuilderThreadItem.AgentRunTurn(
            id = runId,
            runState = initialRunState
        )
        _threadItems.update { it + agentTurn }
        _threadByProject[projectId] = _threadItems.value

        _isFixingInProgress.value = true
        _unfixableIssueCardState.value = null
        _activeFixProgressState.value = FixProgressCardState(
            shortFile = shortFile,
            attempt = nextAttempt,
            maxAttempts = 2,
            signature = sig,
            shortMessage = primaryIssue.shortMessage,
            steps = emptyList(),
            isVerifyingAfterReload = false
        )

        activeBuildJob?.cancel()
        activeRunId = runId
        activeBuildJob = viewModelScope.launch {
            _topStatus.value = BuilderTopStatus.WRITING
            var currentState = initialRunState

            try {
                repo.streamRun(
                    projectId = projectId,
                    runId = runId,
                    request = request,
                    lastEventId = null
                ).collect { event ->
                    _runEventsById.getOrPut(runId) { mutableListOf() }.add(event)
                    val nextState = reduceRunEvent(currentState, event).let { reduced ->
                        val nowElapsed = (System.currentTimeMillis() - startTimestamp).coerceAtLeast(100L)
                        reduced.copy(
                            headerTitle = if (reduced.isCompleted) "Ready" else "Fixing $shortFile ($nextAttempt/2)",
                            elapsedMs = nowElapsed
                        )
                    }
                    currentState = nextState
                    _activeRunState.value = nextState
                    _topStatus.value = nextState.topStatus
                    updateAgentTurnState(projectId, runId, nextState)

                    _activeFixProgressState.update { card ->
                        card?.copy(steps = nextState.tasks)
                    }

                    when (event) {
                        is RunEvent.CheckpointCreated -> {
                            _latestCheckpointByProject[projectId] = event.checkpointId
                        }

                        is RunEvent.BuildSucceeded -> {
                            val nodes = repo.listFiles(projectId)
                            _fileTree.value = nodes
                            _flatFilePaths.value = flattenFileNodes(nodes)

                            val healedHtml = repo.getBundledPreviewHtml(projectId)
                            // Clear existing issues before reloading the WebView so we can verify over 2.5s
                            _previewIssues.value = emptyList()
                            _sslErrorMessage.value = null
                            val prevReload = (_previewState.value as? PreviewUiState.Ready)?.reloadToken ?: 0
                            _previewState.value = PreviewUiState.Ready(
                                previewUrl = event.previewUrl,
                                bundledHtml = healedHtml,
                                reloadToken = prevReload + 1
                            )
                        }

                        else -> Unit
                    }
                }

                // PART F: Verification loop — after the fix build succeeds, reload the WebView,
                // wait 2.5s, and check again.
                _activeFixProgressState.update { card ->
                    card?.copy(isVerifyingAfterReload = true)
                }
                delay(2500L)

                val signatureStillPresent = _previewIssues.value.any { it.signature == sig }
                lastFixCompletedAtMs = System.currentTimeMillis()
                _isFixingInProgress.value = false
                _activeFixProgressState.value = null
                recomputeHealthReport()

                if (!signatureStillPresent) {
                    // If the error signature is gone: toast "Fixed: <short message>" with an "Undo" action
                    SparkHaptics.success(appCtx)
                    _fixedToastWithUndo.value = FixedUndoToastState(
                        shortMessage = primaryIssue.shortMessage,
                        previousCheckpointId = preFixCheckpointId
                    )
                } else {
                    // If the signature is still present: run attempt 2; after attempt 2 show "Couldn't fix automatically"
                    if (nextAttempt < 2) {
                        startFixFlow(
                            issuesToFix = issuesToFix,
                            context = appCtx,
                            isManualTrigger = isManualTrigger,
                            forcedAttemptNumber = 2
                        )
                    } else {
                        SparkHaptics.warning(appCtx)
                        _unfixableIssueCardState.value = primaryIssue
                    }
                }
            } catch (ce: CancellationException) {
                _isFixingInProgress.value = false
                _activeFixProgressState.value = null
                throw ce
            } catch (_: Exception) {
                _isFixingInProgress.value = false
                _activeFixProgressState.value = null
            } finally {
                if (activeRunId == runId) {
                    activeRunId = null
                }
            }
        }
    }

    /**
     * PART F: Undo button on the "Fixed: <short message>" toast restores the previous checkpoint.
     */
    fun undoLastFix(context: Context) {
        val undoState = _fixedToastWithUndo.value
        _fixedToastWithUndo.value = null
        val repo = repository ?: BuilderRepositoryProvider.get(context.applicationContext)
        val projectId = _currentProject.value.id
        val ckptId = undoState?.previousCheckpointId ?: "ckpt_prev_$projectId"
        viewModelScope.launch {
            repo.restoreCheckpoint(projectId, ckptId)
            refreshFilesAndPreview(projectId)
            SparkHaptics.soft(context)
            showToast("Restored checkpoint before fix")
        }
    }

    /**
     * PART G: Tap-to-Edit composer send — starts an `edit` run with `contextFiles` and the picked element.
     */
    fun submitTapToEditPrompt(changePrompt: String, context: Context) {
        val picked = _pickedDomElement.value ?: return
        val clean = changePrompt.trim()
        if (clean.isEmpty()) return

        val appCtx = context.applicationContext
        appContext = appCtx
        val repo = repository ?: BuilderRepositoryProvider.get(appCtx).also { repository = it }

        _pickedDomElement.value = null
        _isTypingInEditComposer.value = false
        _isTapToEditActive.value = false

        val projectId = _currentProject.value.id
        val currentProj = _currentProject.value
        val cfg = _agentConfig.value

        val request = RunRequest(
            prompt = clean,
            mode = currentProj.mode,
            stack = currentProj.stack,
            model = cfg.model,
            thinking = cfg.thinking,
            planFirst = false,
            parallel = cfg.parallel,
            autoFix = cfg.autoFix,
            style = cfg.style,
            contextFiles = listOf(picked.filePath),
            parentCheckpoint = _latestCheckpointByProject[projectId],
            kind = BuilderRunKind.EDIT,
            pickedElement = picked
        )

        val userBubble = BuilderThreadItem.UserBubble(
            text = "Edit ${picked.chipLabel}: $clean",
            contextFilePaths = listOf(picked.filePath),
            styleLabel = cfg.style.label
        )
        val runId = "run_edit_${UUID.randomUUID().toString().take(8)}"
        val startTimestamp = System.currentTimeMillis()
        val initialRunState = RunUiState(
            runId = runId,
            request = request,
            headerTitle = "Editing ${picked.shortFileAndLine}",
            topStatus = BuilderTopStatus.WRITING,
            model = cfg.model,
            thinking = cfg.thinking,
            modelBadge = cfg.badgeText,
            startedAtMs = startTimestamp,
            isRunning = true
        )

        _runsByProject.getOrPut(projectId) { linkedMapOf() }[runId] = initialRunState
        _runEventsById[runId] = mutableListOf()

        val agentTurn = BuilderThreadItem.AgentRunTurn(id = runId, runState = initialRunState)
        _threadItems.update { it + userBubble + agentTurn }
        _threadByProject[projectId] = _threadItems.value

        activeBuildJob?.cancel()
        activeRunId = runId
        activeBuildJob = viewModelScope.launch {
            _topStatus.value = BuilderTopStatus.WRITING
            var currentState = initialRunState
            try {
                repo.streamRun(
                    projectId = projectId,
                    runId = runId,
                    request = request,
                    lastEventId = null
                ).collect { event ->
                    _runEventsById.getOrPut(runId) { mutableListOf() }.add(event)
                    val nextState = reduceRunEvent(currentState, event).copy(
                        elapsedMs = (System.currentTimeMillis() - startTimestamp).coerceAtLeast(100L)
                    )
                    currentState = nextState
                    _activeRunState.value = nextState
                    _topStatus.value = nextState.topStatus
                    updateAgentTurnState(projectId, runId, nextState)

                    if (event is RunEvent.BuildSucceeded) {
                        val nodes = repo.listFiles(projectId)
                        _fileTree.value = nodes
                        _flatFilePaths.value = flattenFileNodes(nodes)
                        val html = repo.getBundledPreviewHtml(projectId)
                        val prevReload = (_previewState.value as? PreviewUiState.Ready)?.reloadToken ?: 0
                        _previewState.value = PreviewUiState.Ready(
                            previewUrl = event.previewUrl,
                            bundledHtml = html,
                            reloadToken = prevReload + 1
                        )
                        SparkHaptics.success(appCtx)
                    }
                }
            } finally {
                if (activeRunId == runId) {
                    activeRunId = null
                }
            }
        }
    }

    /**
     * PART H: Publish / Update live site
     */
    fun publishSite(visibility: PublishVisibility, context: Context) {
        val repo = repository ?: BuilderRepositoryProvider.get(context.applicationContext)
        val projectId = _currentProject.value.id
        if (_isPublishing.value) return
        viewModelScope.launch {
            _isPublishing.value = true
            try {
                val res = repo.publish(projectId, visibility)
                _publishResult.value = res
                SparkHaptics.success(context)
                showToast("Published live at ${res.url}")
            } finally {
                _isPublishing.value = false
            }
        }
    }
}

data class EnhancedPromptPreviewState(
    val original: String,
    val enhanced: String,
    val langLabel: String
)
