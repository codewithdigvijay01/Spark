package com.example.data.builder

import android.content.ContentValues
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * Supported TypeScript stacks for Spark Builder (PART B).
 * Plain HTML/CSS/JS is NOT an option.
 */
enum class BuilderStack(
    val id: String,
    val chipLabel: String,
    val title: String,
    val subtitle: String
) {
    REACT_VITE_TS(
        id = "react_vite_ts",
        chipLabel = "React + TypeScript + Tailwind",
        title = "React + Vite (TypeScript)",
        subtitle = "Fast HMR, React 18, TypeScript 5 & Tailwind CSS"
    ),
    NEXTJS_TS(
        id = "nextjs_ts",
        chipLabel = "Next.js + TypeScript + Tailwind",
        title = "Next.js App Router (TypeScript)",
        subtitle = "Full-stack React 18, App Router, TypeScript & Tailwind CSS"
    )
}

enum class BuilderMode(
    val id: String,
    val label: String,
    val subtitle: String,
    val isEnabled: Boolean
) {
    WEB(
        id = "web",
        label = "Web",
        subtitle = "React + TypeScript",
        isEnabled = true
    ),
    APP(
        id = "app",
        label = "App",
        subtitle = "Android & iOS",
        isEnabled = false
    ),
    TOOL(
        id = "tool",
        label = "Tool",
        subtitle = "CLI & Automation",
        isEnabled = false
    )
}

enum class BuilderProjectStatus(val label: String) {
    READY("Ready"),
    BUILDING("Building..."),
    ERROR("Error")
}

enum class BuildStepState {
    PENDING,
    IN_PROGRESS,
    COMPLETED,
    FAILED
}

data class BuilderProject(
    val id: String,
    val title: String,
    val mode: BuilderMode = BuilderMode.WEB,
    val status: BuilderProjectStatus = BuilderProjectStatus.READY,
    val fileCount: Int = 12,
    val updatedAt: Long = System.currentTimeMillis(),
    val stack: BuilderStack = BuilderStack.REACT_VITE_TS,
    val hasBuiltOnce: Boolean = false,
    val primaryColorHex: Long = 0xFF3B82F6,
    val description: String = "Modern web application crafted with TypeScript, React, and Tailwind CSS.",
    val envVars: List<ProjectEnvVar> = emptyList()
) {
    val name: String
        get() = title

    val updatedAtMs: Long
        get() = updatedAt
}

enum class BuilderFileType(val ext: String) {
    TSX("tsx"),
    TS("ts"),
    CSS("css"),
    JSON("json"),
    MD("md"),
    PNG("png"),
    HTML("html"),
    OTHER("txt");

    companion object {
        fun fromPath(path: String): BuilderFileType {
            val ext = path.substringAfterLast('.', "").lowercase()
            return entries.firstOrNull { it.ext == ext } ?: OTHER
        }
    }
}

data class BuilderFileNode(
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val sizeBytes: Int = 0,
    val fileType: BuilderFileType = BuilderFileType.fromPath(path),
    val children: List<BuilderFileNode> = emptyList()
)

/**
 * PART E: Sealed BuildEvent emitted during a project build stream.
 */
sealed interface BuildEvent {
    data class Message(val textDelta: String) : BuildEvent
    data class Step(val label: String, val state: BuildStepState) : BuildEvent
    data class FileCreated(val path: String) : BuildEvent
    data class FileUpdated(val path: String) : BuildEvent
    data object BuildStarted : BuildEvent
    data class BuildSucceeded(val previewUrl: String) : BuildEvent
    data class BuildFailed(val log: String) : BuildEvent
}

/**
 * PART E: BuilderRepository interface (backend plugs in later).
 */
interface BuilderRepository {
    suspend fun listProjects(): List<BuilderProject>
    suspend fun createProject(
        name: String,
        stack: BuilderStack = BuilderStack.REACT_VITE_TS,
        mode: BuilderMode = BuilderMode.WEB
    ): BuilderProject
    suspend fun renameProject(projectId: String, newName: String): BuilderProject
    suspend fun duplicateProject(projectId: String): BuilderProject
    suspend fun deleteProject(projectId: String): Boolean
    suspend fun updateProjectMode(projectId: String, mode: BuilderMode): BuilderProject
    suspend fun updateProjectStatus(projectId: String, status: BuilderProjectStatus): BuilderProject
    suspend fun updateProjectStack(projectId: String, stack: BuilderStack): BuilderProject
    suspend fun updateProjectPrimaryColor(projectId: String, primaryColorHex: Long): BuilderProject
    fun streamBuild(
        projectId: String,
        prompt: String,
        attachments: List<Uri>
    ): Flow<BuildEvent>
    fun streamRun(
        projectId: String,
        runId: String,
        request: RunRequest,
        lastEventId: String? = null
    ): Flow<RunEvent>
    suspend fun cancelRun(projectId: String, runId: String): Boolean
    suspend fun restoreCheckpoint(projectId: String, checkpointId: String): Boolean
    suspend fun getUsageQuota(): BuilderUsageQuota
    suspend fun enhancePrompt(prompt: String, style: BuilderStyleVibe): String
    suspend fun listFiles(projectId: String): List<BuilderFileNode>
    suspend fun readFile(projectId: String, path: String): String
    suspend fun saveFile(projectId: String, path: String, content: String): Boolean
    suspend fun renameFile(projectId: String, oldPath: String, newPath: String): Boolean
    suspend fun deleteFile(projectId: String, path: String): Boolean
    suspend fun updateProjectDescription(projectId: String, description: String): BuilderProject
    suspend fun getProjectEnvVars(projectId: String): List<ProjectEnvVar>
    suspend fun saveProjectEnvVars(projectId: String, envVars: List<ProjectEnvVar>): Boolean
    suspend fun previewUrl(projectId: String): String?
    suspend fun getBundledPreviewHtml(projectId: String): String
    suspend fun publish(projectId: String, visibility: PublishVisibility): PublishResult
    suspend fun getPublishResult(projectId: String): PublishResult?
    suspend fun downloadZip(projectId: String): Result<Uri>
}

object BuilderConfig {
    const val PREVIEW_HOST = "preview.sparkbuilder.local"
    const val PREVIEW_SCHEME = "https"
}

/**
 * One-line switch provider between FakeBuilderRepository and RemoteBuilderRepository.
 */
object BuilderRepositoryProvider {
    private const val USE_REMOTE_BACKEND = false

    @Volatile
    private var instance: BuilderRepository? = null

    fun get(context: Context): BuilderRepository {
        return instance ?: synchronized(this) {
            instance ?: (if (USE_REMOTE_BACKEND) {
                RemoteBuilderRepository(context.applicationContext)
            } else {
                FakeBuilderRepository(context.applicationContext)
            }).also { instance = it }
        }
    }
}

/**
 * PART E: FakeBuilderRepository — simulates build events with short delays,
 * provides a sample React TypeScript project tree, and serves a bundled preview page.
 */
class FakeBuilderRepository(
    private val context: Context
) : BuilderRepository {

    private val projects = mutableListOf(
        BuilderProject(
            id = "proj_lumina_saas",
            title = "Lumina SaaS",
            mode = BuilderMode.WEB,
            status = BuilderProjectStatus.READY,
            fileCount = 12,
            updatedAt = System.currentTimeMillis() - 2_400_000L, // 40m ago (Today)
            stack = BuilderStack.REACT_VITE_TS,
            hasBuiltOnce = true,
            primaryColorHex = 0xFF3B82F6
        ),
        BuilderProject(
            id = "proj_studio_portfolio",
            title = "Studio Portfolio",
            mode = BuilderMode.WEB,
            status = BuilderProjectStatus.READY,
            fileCount = 12,
            updatedAt = System.currentTimeMillis() - 90_000_000L, // Yesterday
            stack = BuilderStack.NEXTJS_TS,
            hasBuiltOnce = true,
            primaryColorHex = 0xFF8B5CF6
        ),
        BuilderProject(
            id = "proj_pulse_analytics",
            title = "Pulse Analytics",
            mode = BuilderMode.WEB,
            status = BuilderProjectStatus.READY,
            fileCount = 12,
            updatedAt = System.currentTimeMillis() - 3 * 86_400_000L, // Previous 7 days
            stack = BuilderStack.REACT_VITE_TS,
            hasBuiltOnce = true,
            primaryColorHex = 0xFF10B981
        )
    )

    private val projectFilesMap = mutableMapOf<String, LinkedHashMap<String, String>>()
    private val projectPreviewTitleMap = mutableMapOf<String, String>()
    private val projectHeroHeadingMap = mutableMapOf<String, String>()
    private val projectHeroSubMap = mutableMapOf<String, String>()
    private val projectFixedBannerMap = mutableMapOf<String, String>()
    private val projectPublishMap = mutableMapOf<String, PublishResult>()
    private val builtProjectIds = mutableSetOf("proj_lumina_saas", "proj_studio_portfolio", "proj_pulse_analytics")
    private val cancelledRunIds = mutableSetOf<String>()
    private val checkpointSnapshots = mutableMapOf<String, LinkedHashMap<String, String>>()
    private var proRemainingToday: Int = 3

    init {
        projects.forEach { proj ->
            val defaultFiles = createDefaultTypeScriptFiles(proj.title, proj.stack)
            projectFilesMap[proj.id] = defaultFiles
            projectPreviewTitleMap[proj.id] = proj.title
            checkpointSnapshots["ckpt_seed_${proj.id}"] = LinkedHashMap(defaultFiles)
        }
    }

    override suspend fun listProjects(): List<BuilderProject> {
        return projects.sortedByDescending { it.updatedAt }
    }

    override suspend fun createProject(
        name: String,
        stack: BuilderStack,
        mode: BuilderMode
    ): BuilderProject {
        val cleanName = name.trim().ifEmpty { "Untitled Build" }
        val defaultFiles = createDefaultTypeScriptFiles(cleanName, stack)
        val newProj = BuilderProject(
            id = "proj_${UUID.randomUUID().toString().take(8)}",
            title = cleanName,
            mode = mode,
            status = BuilderProjectStatus.READY,
            fileCount = 12.coerceAtLeast(defaultFiles.size),
            updatedAt = System.currentTimeMillis(),
            stack = stack,
            hasBuiltOnce = false
        )
        projects.add(0, newProj)
        projectFilesMap[newProj.id] = defaultFiles
        projectPreviewTitleMap[newProj.id] = cleanName
        return newProj
    }

    override suspend fun renameProject(projectId: String, newName: String): BuilderProject {
        val clean = newName.trim().ifEmpty { "Untitled Build" }
        val idx = projects.indexOfFirst { it.id == projectId }
        if (idx >= 0) {
            val updated = projects[idx].copy(
                title = clean,
                updatedAt = System.currentTimeMillis()
            )
            projects[idx] = updated
            projectPreviewTitleMap[projectId] = clean
            return updated
        }
        return projects.first()
    }

    override suspend fun duplicateProject(projectId: String): BuilderProject {
        val source = projects.firstOrNull { it.id == projectId } ?: projects.first()
        val copyTitle = "${source.title} Copy"
        val newId = "proj_${UUID.randomUUID().toString().take(8)}"
        val existingFiles = projectFilesMap[source.id]?.let { LinkedHashMap(it) }
            ?: createDefaultTypeScriptFiles(copyTitle, source.stack)
        val duplicated = source.copy(
            id = newId,
            title = copyTitle,
            updatedAt = System.currentTimeMillis()
        )
        projects.add(0, duplicated)
        projectFilesMap[newId] = existingFiles
        projectPreviewTitleMap[newId] = copyTitle
        if (builtProjectIds.contains(source.id)) {
            builtProjectIds.add(newId)
        }
        return duplicated
    }

    override suspend fun deleteProject(projectId: String): Boolean {
        val removed = projects.removeAll { it.id == projectId }
        projectFilesMap.remove(projectId)
        projectPreviewTitleMap.remove(projectId)
        builtProjectIds.remove(projectId)
        if (projects.isEmpty()) {
            createProject("Untitled Build", BuilderStack.REACT_VITE_TS, BuilderMode.WEB)
        }
        return removed
    }

    override suspend fun updateProjectMode(projectId: String, mode: BuilderMode): BuilderProject {
        val idx = projects.indexOfFirst { it.id == projectId }
        if (idx >= 0) {
            val updated = projects[idx].copy(
                mode = mode,
                updatedAt = System.currentTimeMillis()
            )
            projects[idx] = updated
            return updated
        }
        return projects.first()
    }

    override suspend fun updateProjectStatus(
        projectId: String,
        status: BuilderProjectStatus
    ): BuilderProject {
        val idx = projects.indexOfFirst { it.id == projectId }
        if (idx >= 0) {
            val updated = projects[idx].copy(
                status = status,
                updatedAt = System.currentTimeMillis()
            )
            projects[idx] = updated
            return updated
        }
        return projects.first()
    }

    override suspend fun updateProjectStack(projectId: String, stack: BuilderStack): BuilderProject {
        val idx = projects.indexOfFirst { it.id == projectId }
        if (idx >= 0) {
            val updated = projects[idx].copy(
                stack = stack,
                updatedAt = System.currentTimeMillis()
            )
            projects[idx] = updated
            return updated
        }
        return projects.first()
    }

    override suspend fun updateProjectPrimaryColor(
        projectId: String,
        primaryColorHex: Long
    ): BuilderProject {
        val idx = projects.indexOfFirst { it.id == projectId }
        if (idx >= 0) {
            val updated = projects[idx].copy(
                primaryColorHex = primaryColorHex,
                updatedAt = System.currentTimeMillis()
            )
            projects[idx] = updated
            return updated
        }
        return projects.first()
    }

    override fun streamBuild(
        projectId: String,
        prompt: String,
        attachments: List<Uri>
    ): Flow<BuildEvent> = flow {
        emit(BuildEvent.BuildStarted)

        val steps = listOf(
            "Planning",
            "Creating src/App.tsx",
            "Installing packages",
            "Building",
            "Ready"
        )

        // Check if device is offline or if user requested a simulated build error
        val wantsSimulatedError = prompt.lowercase().let {
            it.contains("simulate error") || it.contains("trigger error") || it.contains("#error")
        }

        // 1. Planning
        emit(BuildEvent.Step("Planning", BuildStepState.IN_PROGRESS))
        val introChunks = listOf(
            "I'll build a modern **",
            extractTopicTitle(prompt),
            "** application using **TypeScript** and **Tailwind CSS**.\n\n",
            "Here's the architecture plan:\n",
            "- Responsive navigation bar in `src/components/Navbar.tsx`\n",
            "- Interactive hero and feature showcase in `src/components/Hero.tsx`\n",
            "- Typed state management and layout inside `src/App.tsx`\n\n"
        )
        for (chunk in introChunks) {
            delay(85L)
            emit(BuildEvent.Message(chunk))
        }
        delay(220L)
        emit(BuildEvent.Step("Planning", BuildStepState.COMPLETED))

        // 2. Creating src/App.tsx & components
        emit(BuildEvent.Step("Creating src/App.tsx", BuildStepState.IN_PROGRESS))
        delay(260L)

        val files = projectFilesMap.getOrPut(projectId) {
            createDefaultTypeScriptFiles("Spark App", BuilderStack.REACT_VITE_TS)
        }
        val topicTitle = extractTopicTitle(prompt)
        projectPreviewTitleMap[projectId] = topicTitle
        files["src/components/Navbar.tsx"] = generateNavbarTsx(topicTitle)
        emit(BuildEvent.FileCreated("src/components/Navbar.tsx"))
        delay(190L)

        files["src/components/Hero.tsx"] = generateHeroTsx(topicTitle, prompt)
        emit(BuildEvent.FileCreated("src/components/Hero.tsx"))
        delay(210L)

        files["src/App.tsx"] = generateAppTsx(topicTitle, prompt)
        emit(BuildEvent.FileUpdated("src/App.tsx"))
        delay(180L)

        files["src/index.css"] = generateIndexCss()
        emit(BuildEvent.FileUpdated("src/index.css"))
        emit(BuildEvent.Step("Creating src/App.tsx", BuildStepState.COMPLETED))

        // 3. Installing packages
        emit(BuildEvent.Step("Installing packages", BuildStepState.IN_PROGRESS))
        delay(320L)
        emit(BuildEvent.Step("Installing packages", BuildStepState.COMPLETED))

        // 4. Building
        emit(BuildEvent.Step("Building", BuildStepState.IN_PROGRESS))
        delay(360L)

        if (wantsSimulatedError) {
            emit(BuildEvent.Step("Building", BuildStepState.FAILED))
            val errIdx = projects.indexOfFirst { it.id == projectId }
            if (errIdx >= 0) {
                projects[errIdx] = projects[errIdx].copy(
                    status = BuilderProjectStatus.ERROR,
                    updatedAt = System.currentTimeMillis()
                )
            }
            val errorLog = """
                ERROR in src/App.tsx:42:15
                TS2322: Type '{ title: string; count: string; }' is not assignable to type 'HeroProps'.
                  Types of property 'count' are incompatible.
                    Type 'string' is not assignable to type 'number'.
                at viteBuild (node_modules/vite/dist/node/chunks/dep-cNe07EU9.js:65412:19)
            """.trimIndent()
            emit(
                BuildEvent.Message(
                    "\nThe TypeScript compiler reported a type mismatch during the build step. Tap **Fix with Spark** in Preview to resolve it automatically."
                )
            )
            emit(BuildEvent.BuildFailed(errorLog))
            return@flow
        }

        emit(BuildEvent.Step("Building", BuildStepState.COMPLETED))

        // 5. Ready
        emit(BuildEvent.Step("Ready", BuildStepState.COMPLETED))
        builtProjectIds.add(projectId)
        val pIdx = projects.indexOfFirst { it.id == projectId }
        if (pIdx >= 0) {
            projects[pIdx] = projects[pIdx].copy(
                status = BuilderProjectStatus.READY,
                fileCount = 12.coerceAtLeast(files.size),
                hasBuiltOnce = true,
                updatedAt = System.currentTimeMillis()
            )
        }

        val summaryChunks = listOf(
            "Your **",
            topicTitle,
            "** application is compiled and ready! ",
            "You can inspect the TypeScript components in **Files** or interact with the live site in **Preview**."
        )
        for (chunk in summaryChunks) {
            delay(75L)
            emit(BuildEvent.Message(chunk))
        }

        val url = "${BuilderConfig.PREVIEW_SCHEME}://${BuilderConfig.PREVIEW_HOST}/project/$projectId/index.html?t=${System.currentTimeMillis()}"
        emit(BuildEvent.BuildSucceeded(url))
    }

    override fun streamRun(
        projectId: String,
        runId: String,
        request: RunRequest,
        lastEventId: String?
    ): Flow<RunEvent> = flow {
        val projectTitle = projects.firstOrNull { it.id == projectId }?.title ?: "Spark Project"
        val currentFiles = projectFilesMap.getOrPut(projectId) {
            createDefaultTypeScriptFiles(projectTitle, request.stack)
        }
        if (lastEventId == null) {
            checkpointSnapshots["ckpt_prev_$projectId"] = LinkedHashMap(currentFiles)
        }
        emit(
            RunEvent.RunFailed(
                code = "CLOUD_BUILDER_UNAVAILABLE",
                message = "Cloud build sandbox is not connected yet. Simulated build runs have been disabled to prevent fake outputs."
            )
        )
    }

    override suspend fun cancelRun(projectId: String, runId: String): Boolean {
        cancelledRunIds.add(runId)
        val pIdx = projects.indexOfFirst { it.id == projectId }
        if (pIdx >= 0) {
            projects[pIdx] = projects[pIdx].copy(
                status = BuilderProjectStatus.READY,
                updatedAt = System.currentTimeMillis()
            )
        }
        return true
    }

    override suspend fun restoreCheckpoint(projectId: String, checkpointId: String): Boolean {
        val snapshot = checkpointSnapshots[checkpointId]
            ?: checkpointSnapshots["ckpt_prev_$projectId"]
            ?: checkpointSnapshots["ckpt_seed_$projectId"]
            ?: return false
        projectFilesMap[projectId] = LinkedHashMap(snapshot)
        projectFixedBannerMap.remove(projectId)
        val pIdx = projects.indexOfFirst { it.id == projectId }
        if (pIdx >= 0) {
            projects[pIdx] = projects[pIdx].copy(
                status = BuilderProjectStatus.READY,
                fileCount = 12.coerceAtLeast(snapshot.size),
                updatedAt = System.currentTimeMillis()
            )
        }
        return true
    }

    override suspend fun getUsageQuota(): BuilderUsageQuota {
        return BuilderUsageQuota(
            proRemainingToday = proRemainingToday,
            proDailyLimit = 5,
            balancedRemainingToday = 25,
            fastUnlimited = true
        )
    }

    override suspend fun enhancePrompt(prompt: String, style: BuilderStyleVibe): String {
        delay(220L)
        val base = prompt.trim()
        val lang = detectPromptLanguage(base)

        return when (lang) {
            DetectedPromptLang.HINDI -> {
                if (base.isEmpty()) {
                    "एक आधुनिक और सुंदर वेब एप्लिकेशन बनाएं जिसमें ${style.label} डिज़ाइन हो, मुख्य पृष्ठ पर लाइव मेट्रिक्स, 3-स्तरीय मूल्य निर्धारण तालिका और संपर्क फ़ॉर्म शामिल हो।"
                } else {
                    """
                    $base
                    
                    विस्तृत तकनीकी विनिर्देश:
                    • आर्किटेक्चर: React 18 + Vite + TypeScript 5
                    • स्टाइल और थीम: ${style.label} थीम (${style.tagline})
                    • मुख्य घटक:
                      - शीर्ष नेविगेशन बार (Header Navbar) ब्रांड लोगो और नेविगेशन लिंक के साथ
                      - आकर्षक हीरो अनुभाग (Hero Section) लाइव काउंटर और मुख्य बटन के साथ
                      - 3-स्तरीय मूल्य निर्धारण तालिका (Pricing Grid) वार्षिक/मासिक छूट टॉगल के साथ
                      - मान्य संपर्क फ़ॉर्म (Validated Contact Form) त्वरित संदेश पुष्टि के साथ
                    • डिज़ाइन आवश्यकताएँ: पूर्ण मोबाइल और डेस्कटॉप उत्तरदायी (responsive), सुगम कंट्रास्ट और सहज एनिमेशन।
                    """.trimIndent()
                }
            }
            DetectedPromptLang.HINGLISH -> {
                if (base.isEmpty()) {
                    "Ek modern aur responsive web application banao React + TypeScript mein ${style.label} design system ke saath, jisme interactive Hero, Pricing table aur Contact form ho."
                } else {
                    """
                    $base
                    
                    Detailed Brief & Requirements:
                    • Tech Stack: React 18 + Vite + TypeScript + Tailwind CSS
                    • Design Theme: ${style.label} aesthetic (${style.tagline})
                    • Key Sections:
                      - Sticky Header Navbar with responsive mobile menu
                      - Engaging Hero Section with live counter metric and dynamic CTA
                      - 3-Tier Pricing Grid with Annual/Monthly billing toggle (20% bachat)
                      - Validated Contact Form with instant success toast
                    • Polish: Strict TypeScript interfaces, smooth Framer Motion transitions, zero layout shift on mobile screens.
                    """.trimIndent()
                }
            }
            DetectedPromptLang.ENGLISH -> {
                if (base.isEmpty()) {
                    "Build a responsive SaaS web application in React + TypeScript with a ${style.label} design system, sticky navigation bar, interactive KPI hero, 3-tier pricing toggle, and validated contact form."
                } else {
                    """
                    $base
                    
                    Detailed Technical Brief:
                    • Stack: React 18 + Vite + TypeScript + Tailwind CSS
                    • Visual Style: ${style.label} design system (${style.tagline})
                    • Core Components:
                      - Sticky brand Header with desktop navigation and mobile drawer
                      - Dynamic Hero Section featuring real-time KPI counters and primary CTA
                      - 3-Tier Feature & Pricing Grid with Annual (20% off) / Monthly toggle
                      - Validated Contact Form with typed state and submission feedback
                    • UX & Quality: Fully accessible touch targets (48dp+), smooth micro-interactions, responsive fluid typography, and zero horizontal scroll on mobile.
                    """.trimIndent()
                }
            }
        }
    }

    override suspend fun listFiles(projectId: String): List<BuilderFileNode> {
        val map = projectFilesMap[projectId] ?: createDefaultTypeScriptFiles("Spark App", BuilderStack.REACT_VITE_TS)
        return buildFileTree(map)
    }

    override suspend fun readFile(projectId: String, path: String): String {
        val map = projectFilesMap[projectId] ?: return "// File not found: $path"
        return map[path] ?: "// File not found: $path"
    }

    override suspend fun saveFile(projectId: String, path: String, content: String): Boolean {
        val map = projectFilesMap.getOrPut(projectId) {
            LinkedHashMap(createDefaultTypeScriptFiles("Spark App", BuilderStack.REACT_VITE_TS))
        }
        map[path] = content
        return true
    }

    override suspend fun renameFile(projectId: String, oldPath: String, newPath: String): Boolean {
        val map = projectFilesMap[projectId] ?: return false
        val content = map.remove(oldPath) ?: return false
        map[newPath] = content
        return true
    }

    override suspend fun deleteFile(projectId: String, path: String): Boolean {
        val map = projectFilesMap[projectId] ?: return false
        return map.remove(path) != null
    }

    private val projectEnvVarsMap = mutableMapOf<String, MutableList<ProjectEnvVar>>()
    private val projectDescriptionsMap = mutableMapOf<String, String>()

    override suspend fun updateProjectDescription(projectId: String, description: String): BuilderProject {
        projectDescriptionsMap[projectId] = description
        val proj = projects.firstOrNull { it.id == projectId } ?: projects.first()
        val updated = proj.copy(description = description)
        val idx = projects.indexOfFirst { it.id == projectId }
        if (idx >= 0) projects[idx] = updated
        return updated
    }

    override suspend fun getProjectEnvVars(projectId: String): List<ProjectEnvVar> {
        return projectEnvVarsMap.getOrPut(projectId) {
            mutableListOf(
                ProjectEnvVar(key = "VITE_API_BASE_URL", value = "https://api.sparkbuilder.io/v1", isMasked = true),
                ProjectEnvVar(key = "VITE_GEMINI_API_KEY", value = "", isMasked = true)
            )
        }
    }

    override suspend fun saveProjectEnvVars(projectId: String, envVars: List<ProjectEnvVar>): Boolean {
        projectEnvVarsMap[projectId] = envVars.toMutableList()
        return true
    }

    override suspend fun previewUrl(projectId: String): String? {
        return if (builtProjectIds.contains(projectId)) {
            "${BuilderConfig.PREVIEW_SCHEME}://${BuilderConfig.PREVIEW_HOST}/project/$projectId/index.html"
        } else {
            null
        }
    }

    override suspend fun getBundledPreviewHtml(projectId: String): String {
        val proj = projects.firstOrNull { it.id == projectId }
        val title = projectPreviewTitleMap[projectId] ?: proj?.title ?: "Lumina SaaS"
        val heading = projectHeroHeadingMap[projectId] ?: title
        val subtitle = projectHeroSubMap[projectId]
            ?: "Full-screen mobile & desktop preview powered by Spark Builder with automatic error detection, Tap-to-Edit DOM selection, and instant hot updates."
        val fixedMsg = projectFixedBannerMap[projectId]
        val isHealed = fixedMsg != null
        val primaryColor = proj?.primaryColorHex ?: 0xFF3B82F6
        val primaryHexStr = "#${primaryColor.toString(16).takeLast(6).padStart(6, '0').uppercase()}"
        val secondaryHexStr = "#8B5CF6"

        val assetTemplate = runCatching {
            context.assets.open("sample-preview.html").bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.getOrNull()

        if (!assetTemplate.isNullOrBlank()) {
            return assetTemplate
                .replace("{{PROJECT_TITLE}}", title)
                .replace("{{HERO_HEADING}}", heading)
                .replace("{{HERO_SUBTITLE}}", subtitle)
                .replace(
                    "{{HERO_BADGE}}",
                    if (isHealed) "Healed by Spark · 0 Errors" else "React 18 + TypeScript 5 + Tailwind"
                )
                .replace("{{PRIMARY_HEX}}", primaryHexStr)
                .replace("{{SECONDARY_HEX}}", secondaryHexStr)
                .replace(
                    "{{DIAG_STATUS_TEXT}}",
                    if (isHealed) "✓ Fixed: ${fixedMsg.orEmpty().take(28)}" else "Monitoring Live"
                )
                .replace("{{DIAG_BADGE_BG}}", if (isHealed) "#DCFCE7" else "#EFF6FF")
                .replace("{{DIAG_BADGE_FG}}", if (isHealed) "#15803D" else "#2563EB")
                .replace("{{IS_HEALED_BUILD}}", if (isHealed) "true" else "false")
        }
        return generateBundledPreviewHtml(title)
    }

    override suspend fun publish(
        projectId: String,
        visibility: PublishVisibility
    ): PublishResult {
        delay(360L)
        val proj = projects.firstOrNull { it.id == projectId }
        val slug = (proj?.title ?: "lumina-saas")
            .lowercase()
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .ifEmpty { "spark-site" }
        val shortHash = projectId.takeLast(4).lowercase()
        val liveUrl = if (visibility == PublishVisibility.PUBLIC) {
            "https://$slug.spark.site"
        } else {
            "https://$slug-$shortHash.spark.site"
        }
        val result = PublishResult(
            projectId = projectId,
            url = liveUrl,
            visibility = visibility,
            publishedAtMs = System.currentTimeMillis()
        )
        projectPublishMap[projectId] = result
        return result
    }

    override suspend fun getPublishResult(projectId: String): PublishResult? {
        return projectPublishMap[projectId]
    }

    override suspend fun downloadZip(projectId: String): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            val proj = projects.firstOrNull { it.id == projectId }
            val safeName = (proj?.name ?: "spark_project")
                .lowercase()
                .replace(Regex("[^a-z0-9]+"), "_")
                .trim('_')
                .ifEmpty { "spark_project" }
            val zipFileName = "${safeName}_typescript.zip"
            val files = projectFilesMap[projectId]
                ?: createDefaultTypeScriptFiles(proj?.name ?: "Spark App", BuilderStack.REACT_VITE_TS)

            val zipBytes = ByteArrayOutputStream().use { bos ->
                ZipOutputStream(bos).use { zos ->
                    for ((path, content) in files) {
                        val entry = ZipEntry(path)
                        zos.putNextEntry(entry)
                        val bytes = content.toByteArray(Charsets.UTF_8)
                        zos.write(bytes)
                        zos.closeEntry()
                    }
                }
                bos.toByteArray()
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = context.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, zipFileName)
                    put(MediaStore.Downloads.MIME_TYPE, "application/zip")
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/SparkAI")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("Could not create zip in MediaStore")
                resolver.openOutputStream(uri)?.use { out ->
                    out.write(zipBytes)
                }
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                uri
            } else {
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    "SparkAI"
                ).apply { mkdirs() }
                val file = File(dir, zipFileName)
                FileOutputStream(file).use { it.write(zipBytes) }
                Uri.fromFile(file)
            }
        }
    }

    private fun extractTopicTitle(prompt: String): String {
        val cleaned = prompt.trim()
        return when {
            cleaned.contains("landing", ignoreCase = true) -> "Lumina SaaS Landing"
            cleaned.contains("portfolio", ignoreCase = true) -> "Mono Studio Portfolio"
            cleaned.contains("dashboard", ignoreCase = true) -> "Pulse Analytics Dashboard"
            cleaned.contains("store", ignoreCase = true) || cleaned.contains("shop", ignoreCase = true) -> "Atelier Online Store"
            cleaned.contains("booking", ignoreCase = true) -> "Aura Booking Platform"
            cleaned.contains("blog", ignoreCase = true) -> "Chronicle Editorial Blog"
            cleaned.length in 1..32 -> cleaned.replaceFirstChar { it.uppercase() }
            cleaned.isNotEmpty() -> cleaned.split(" ").take(3).joinToString(" ").replaceFirstChar { it.uppercase() }
            else -> "Lumina Workspace"
        }
    }

    private fun buildFileTree(flatFiles: Map<String, String>): List<BuilderFileNode> {
        data class MutableFolder(
            val name: String,
            val path: String,
            val subfolders: LinkedHashMap<String, MutableFolder> = linkedMapOf(),
            val files: MutableList<BuilderFileNode> = mutableListOf()
        )

        val root = MutableFolder(name = "", path = "")

        for ((rawPath, content) in flatFiles) {
            val parts = rawPath.trim('/').split('/').filter { it.isNotEmpty() }
            if (parts.isEmpty()) continue
            var current = root
            var currentPath = ""
            for (i in 0 until parts.lastIndex) {
                val folderName = parts[i]
                currentPath = if (currentPath.isEmpty()) folderName else "$currentPath/$folderName"
                current = current.subfolders.getOrPut(folderName) {
                    MutableFolder(name = folderName, path = currentPath)
                }
            }
            val fileName = parts.last()
            val filePath = if (currentPath.isEmpty()) fileName else "$currentPath/$fileName"
            current.files.add(
                BuilderFileNode(
                    name = fileName,
                    path = filePath,
                    isDirectory = false,
                    sizeBytes = content.toByteArray(Charsets.UTF_8).size,
                    fileType = BuilderFileType.fromPath(fileName)
                )
            )
        }

        fun toNodes(folder: MutableFolder): List<BuilderFileNode> {
            val folderNodes = folder.subfolders.values
                .sortedBy { it.name.lowercase() }
                .map { sub ->
                    val children = toNodes(sub)
                    BuilderFileNode(
                        name = sub.name,
                        path = sub.path,
                        isDirectory = true,
                        sizeBytes = children.sumOf { it.sizeBytes },
                        fileType = BuilderFileType.OTHER,
                        children = children
                    )
                }
            val fileNodes = folder.files.sortedBy { it.name.lowercase() }
            return folderNodes + fileNodes
        }

        return toNodes(root)
    }

    private fun createDefaultTypeScriptFiles(
        projectName: String,
        stack: BuilderStack
    ): LinkedHashMap<String, String> {
        val slug = projectName.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { "spark-app" }
        return linkedMapOf(
            "package.json" to """
{
  "name": "$slug",
  "private": true,
  "version": "0.1.0",
  "type": "module",
  "scripts": {
    "dev": "vite",
    "build": "tsc && vite build",
    "preview": "vite preview"
  },
  "dependencies": {
    "lucide-react": "^0.454.0",
    "react": "^18.3.1",
    "react-dom": "^18.3.1"
  },
  "devDependencies": {
    "@types/react": "^18.3.12",
    "@types/react-dom": "^18.3.1",
    "@vitejs/plugin-react": "^4.3.3",
    "autoprefixer": "^10.4.20",
    "postcss": "^8.4.47",
    "tailwindcss": "^3.4.14",
    "typescript": "^5.6.3",
    "vite": "^5.4.10"
  }
}
            """.trimIndent(),
            "vite.config.ts" to """
import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    strictPort: true,
  },
});
            """.trimIndent(),
            "index.html" to """
<!doctype html>
<html lang="en">
  <head>
    <meta charset="UTF-8" />
    <meta name="viewport" content="width=device-width, initial-scale=1.0" />
    <title>$projectName — Built with Spark</title>
  </head>
  <body class="bg-white text-slate-900 antialiased">
    <div id="root"></div>
    <script type="module" src="/src/main.tsx"></script>
  </body>
</html>
            """.trimIndent(),
            "src/main.tsx" to """
import React from 'react';
import ReactDOM from 'react-dom/client';
import App from './App';
import './index.css';

ReactDOM.createRoot(document.getElementById('root')!).render(
  <React.StrictMode>
    <App />
  </React.StrictMode>,
);
            """.trimIndent(),
            "src/App.tsx" to generateAppTsx(projectName, "Interactive React + TypeScript workspace"),
            "src/index.css" to generateIndexCss(),
            "src/components/Hero.tsx" to generateHeroTsx(projectName, "Modern product experience"),
            "src/components/Navbar.tsx" to generateNavbarTsx(projectName),
            "README.md" to """
# $projectName

Generated by **Spark Builder** using **${stack.title}**.

## Development

```bash
npm install
npm run dev
```
            """.trimIndent(),
            "public/brand-badge.png" to "PNG_BINARY_PLACEHOLDER_89504E47"
        )
    }

    private fun generateIndexCss(): String = """
@tailwind base;
@tailwind components;
@tailwind utilities;

:root {
  --font-sans: 'Plus Jakarta Sans', -apple-system, BlinkMacSystemFont, sans-serif;
  --accent-blue: #3B82F6;
  --accent-violet: #8B5CF6;
}

body {
  font-family: var(--font-sans);
  background-color: #FFFFFF;
  color: #0B0B0F;
}
    """.trimIndent()

    private fun generateNavbarTsx(brandName: String): String = """
import React, { useState } from 'react';

export interface NavbarProps {
  brand: string;
  activeTab: string;
  onSelectTab: (tab: string) => void;
}

export const Navbar: React.FC<NavbarProps> = ({
  brand = "$brandName",
  activeTab,
  onSelectTab,
}) => {
  const [mobileMenuOpen, setMobileMenuOpen] = useState<boolean>(false);
  const navItems: string[] = ['Overview', 'Features', 'Pricing', 'Docs'];

  return (
    <header className="sticky top-0 z-30 backdrop-blur-xl bg-white/85 border-b border-slate-200/80">
      <div className="max-w-6xl mx-auto px-5 h-16 flex items-center justify-between">
        <div className="flex items-center gap-2.5">
          <div className="w-9 h-9 rounded-xl bg-gradient-to-br from-blue-500 to-violet-600 flex items-center justify-center text-white font-bold shadow-sm">
            S
          </div>
          <span className="font-bold text-lg tracking-tight text-slate-900">
            {brand}
          </span>
        </div>

        <nav className="hidden md:flex items-center gap-1">
          {navItems.map((item) => {
            const isSelected = activeTab === item;
            return (
              <button
                key={item}
                onClick={() => onSelectTab(item)}
                className={`px-3.5 py-1.5 rounded-full text-sm font-medium transition ${'$'}{
                  isSelected
                    ? 'bg-blue-50 text-blue-600'
                    : 'text-slate-600 hover:text-slate-900'
                }`}
              >
                {item}
              </button>
            );
          })}
        </nav>

        <button
          onClick={() => setMobileMenuOpen(!mobileMenuOpen)}
          className="px-4 py-2 rounded-full text-sm font-semibold text-white bg-gradient-to-r from-blue-500 to-violet-600 shadow-sm hover:opacity-95"
        >
          Get Started
        </button>
      </div>
    </header>
  );
};
    """.trimIndent()

    private fun generateHeroTsx(title: String, subtitle: String): String = """
import React from 'react';

export interface HeroProps {
  title: string;
  subtitle: string;
  primaryCta: string;
  onPrimaryAction: () => void;
}

export const Hero: React.FC<HeroProps> = ({
  title = "$title",
  subtitle = "$subtitle",
  primaryCta = "Launch Live Demo",
  onPrimaryAction,
}) => {
  return (
    <section className="relative overflow-hidden pt-12 pb-16 px-5">
      <div className="max-w-4xl mx-auto text-center">
        <div className="inline-flex items-center gap-2 px-3.5 py-1.5 rounded-full bg-blue-50 border border-blue-100 text-blue-600 text-xs font-semibold mb-6">
          <span className="w-2 h-2 rounded-full bg-blue-500 animate-pulse" />
          Built with React 18 + TypeScript 5
        </div>

        <h1 className="text-4xl md:text-5xl font-extrabold tracking-tight text-slate-900 leading-tight">
          {title}
        </h1>

        <p className="mt-4 text-base md:text-lg text-slate-600 max-w-2xl mx-auto">
          {subtitle}
        </p>

        <div className="mt-8 flex flex-wrap items-center justify-center gap-3">
          <button
            onClick={onPrimaryAction}
            className="px-6 py-3 rounded-full font-semibold text-sm text-white bg-gradient-to-r from-blue-500 to-violet-600 shadow-md hover:shadow-lg transition"
          >
            {primaryCta}
          </button>
          <a
            href="https://react.dev"
            target="_blank"
            rel="noreferrer"
            className="px-6 py-3 rounded-full font-semibold text-sm text-slate-700 bg-slate-100 hover:bg-slate-200 transition"
          >
            Documentation ↗
          </a>
        </div>
      </div>
    </section>
  );
};
    """.trimIndent()

    private fun generateAppTsx(title: String, prompt: String): String = """
import React, { useState } from 'react';
import { Navbar } from './components/Navbar';
import { Hero } from './components/Hero';

interface MetricCard {
  id: string;
  label: string;
  value: string;
  delta: string;
}

export default function App(): JSX.Element {
  const [activeTab, setActiveTab] = useState<string>('Overview');
  const [annualBilling, setAnnualBilling] = useState<boolean>(true);
  const [counter, setCounter] = useState<number>(128);

  const metrics: MetricCard[] = [
    { id: 'm1', label: 'Active Users', value: '24.8K', delta: '+18.4%' },
    { id: 'm2', label: 'Conversion Rate', value: '4.92%', delta: '+1.2%' },
    { id: 'm3', label: 'Avg. Response', value: '42ms', delta: '-14ms' },
  ];

  return (
    <div className="min-h-screen bg-white text-slate-900">
      <Navbar
        brand="$title"
        activeTab={activeTab}
        onSelectTab={setActiveTab}
      />

      <Hero
        title="$title"
        subtitle="${prompt.replace("\"", "\\\"").take(120)}"
        primaryCta={`Interactive Boost (${'$'}{counter})`}
        onPrimaryAction={() => setCounter((prev) => prev + 1)}
      />

      <main className="max-w-5xl mx-auto px-5 pb-20 space-y-10">
        <section className="grid grid-cols-1 md:grid-cols-3 gap-4">
          {metrics.map((item) => (
            <div
              key={item.id}
              className="p-5 rounded-3xl bg-slate-50 border border-slate-200/80 shadow-sm"
            >
              <div className="text-xs font-semibold uppercase tracking-wider text-slate-500">
                {item.label}
              </div>
              <div className="mt-2 flex items-baseline justify-between">
                <span className="text-2xl font-bold text-slate-900">{item.value}</span>
                <span className="text-xs font-semibold px-2.5 py-0.5 rounded-full bg-emerald-50 text-emerald-600">
                  {item.delta}
                </span>
              </div>
            </div>
          ))}
        </section>

        <section className="p-6 rounded-3xl bg-slate-50 border border-slate-200/80 flex items-center justify-between">
          <div>
            <h2 className="text-lg font-bold text-slate-900">Pro Plan Billing</h2>
            <p className="text-sm text-slate-600">
              {annualBilling ? '${'$'}24/month billed annually' : '${'$'}29/month billed monthly'}
            </p>
          </div>
          <button
            onClick={() => setAnnualBilling(!annualBilling)}
            className="px-4 py-2 rounded-full text-xs font-semibold bg-white border border-slate-200 shadow-sm"
          >
            Switch to {annualBilling ? 'Monthly' : 'Annual'}
          </button>
        </section>
      </main>
    </div>
  );
}
    """.trimIndent()

    private fun generateBundledPreviewHtml(title: String): String = """
<!doctype html>
<html lang="en">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <title>$title</title>
  <style>
    * { box-sizing: border-box; margin: 0; padding: 0; }
    body {
      font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif;
      background: #FFFFFF;
      color: #0B0B0F;
      line-height: 1.5;
      padding-bottom: 48px;
    }
    .nav {
      position: sticky;
      top: 0;
      z-index: 20;
      background: rgba(255,255,255,0.88);
      backdrop-filter: blur(14px);
      border-bottom: 1px solid #E8EAF0;
      padding: 14px 20px;
      display: flex;
      align-items: center;
      justify-content: space-between;
    }
    .brand {
      display: flex;
      align-items: center;
      gap: 10px;
      font-weight: 700;
      font-size: 16px;
    }
    .logo {
      width: 32px;
      height: 32px;
      border-radius: 10px;
      background: linear-gradient(135deg, #3B82F6, #8B5CF6);
      color: #fff;
      display: inline-flex;
      align-items: center;
      justify-content: center;
      font-weight: 800;
      font-size: 14px;
    }
    .pill-btn {
      background: linear-gradient(135deg, #3B82F6, #8B5CF6);
      color: #fff;
      border: none;
      padding: 8px 16px;
      border-radius: 999px;
      font-weight: 600;
      font-size: 13px;
      cursor: pointer;
    }
    .hero {
      padding: 40px 20px 28px;
      text-align: center;
      max-width: 680px;
      margin: 0 auto;
    }
    .badge {
      display: inline-flex;
      align-items: center;
      gap: 6px;
      background: #EFF6FF;
      border: 1px solid #DBEAFE;
      color: #2563EB;
      font-size: 12px;
      font-weight: 600;
      padding: 5px 12px;
      border-radius: 999px;
      margin-bottom: 16px;
    }
    .dot {
      width: 7px;
      height: 7px;
      border-radius: 50%;
      background: #22C55E;
    }
    h1 {
      font-size: 30px;
      font-weight: 800;
      letter-spacing: -0.6px;
      margin-bottom: 10px;
      color: #0B0B0F;
    }
    p.sub {
      color: #6B7280;
      font-size: 15px;
      max-width: 520px;
      margin: 0 auto 22px;
    }
    .actions {
      display: flex;
      gap: 10px;
      justify-content: center;
      flex-wrap: wrap;
    }
    .secondary-btn {
      background: #F5F6F8;
      color: #0B0B0F;
      border: 1px solid #E8EAF0;
      padding: 9px 16px;
      border-radius: 999px;
      font-weight: 600;
      font-size: 13px;
      text-decoration: none;
      cursor: pointer;
    }
    .grid {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(180px, 1fr));
      gap: 12px;
      max-width: 760px;
      margin: 12px auto 0;
      padding: 0 20px;
    }
    .card {
      background: #F5F6F8;
      border: 1px solid #E8EAF0;
      border-radius: 20px;
      padding: 18px;
    }
    .card-label {
      font-size: 11px;
      font-weight: 700;
      color: #6B7280;
      text-transform: uppercase;
      letter-spacing: 0.5px;
    }
    .card-val {
      font-size: 24px;
      font-weight: 800;
      margin-top: 6px;
      color: #0B0B0F;
    }
    .card-delta {
      display: inline-block;
      margin-top: 6px;
      font-size: 11px;
      font-weight: 700;
      color: #16A34A;
      background: #DCFCE7;
      padding: 2px 8px;
      border-radius: 999px;
    }
    .interactive-box {
      max-width: 760px;
      margin: 18px auto 0;
      padding: 0 20px;
    }
    .panel {
      background: #FFFFFF;
      border: 1px solid #E8EAF0;
      border-radius: 22px;
      padding: 20px;
      box-shadow: 0 8px 24px rgba(11,11,15,0.04);
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 12px;
      flex-wrap: wrap;
    }
  </style>
</head>
<body>
  <header class="nav">
    <div class="brand">
      <span class="logo">S</span>
      <span id="brandTitle">$title</span>
    </div>
    <button class="pill-btn" onclick="incrementClicks()">Live Counter: <span id="clickCount">128</span></button>
  </header>

  <section class="hero">
    <div class="badge"><span class="dot"></span> React 18 + TypeScript + Tailwind</div>
    <h1>$title</h1>
    <p class="sub">Interactive live preview rendered inside Spark Builder with responsive Phone, Tablet, and Desktop viewport modes.</p>
    <div class="actions">
      <button class="pill-btn" onclick="toggleThemeAccent()">Switch Plan Tier</button>
      <a class="secondary-btn" href="https://react.dev" target="_blank" rel="noopener">External React Docs ↗</a>
    </div>
  </section>

  <section class="grid">
    <div class="card">
      <div class="card-label">Active Sessions</div>
      <div class="card-val" id="metricSessions">24,890</div>
      <span class="card-delta">+18.4% this week</span>
    </div>
    <div class="card">
      <div class="card-label">Conversion</div>
      <div class="card-val">4.92%</div>
      <span class="card-delta">+1.2% lift</span>
    </div>
    <div class="card">
      <div class="card-label">Edge Latency</div>
      <div class="card-val">38ms</div>
      <span class="card-delta">99.98% uptime</span>
    </div>
  </section>

  <section class="interactive-box">
    <div class="panel">
      <div>
        <div style="font-weight:700;font-size:15px;" id="tierHeading">Annual Pro Workspace — $24/mo</div>
        <div style="color:#6B7280;font-size:13px;margin-top:2px;">Includes TypeScript strict mode, Tailwind JIT, and instant ZIP export.</div>
      </div>
      <button class="secondary-btn" onclick="toggleThemeAccent()">Toggle Billing</button>
    </div>
  </section>

  <script>
    var count = 128;
    var annual = true;
    function incrementClicks() {
      count += 1;
      document.getElementById('clickCount').textContent = count;
      document.getElementById('metricSessions').textContent = (24890 + (count - 128) * 7).toLocaleString();
    }
    function toggleThemeAccent() {
      annual = !annual;
      document.getElementById('tierHeading').textContent = annual
        ? 'Annual Pro Workspace — $24/mo'
        : 'Monthly Pro Workspace — $29/mo';
    }
  </script>
</body>
</html>
    """.trimIndent()
}

/**
 * PART E: RemoteBuilderRepository stub with BASE_URL constant and Firebase ID token
 * in the Authorization header.
 */
class RemoteBuilderRepository(
    private val context: Context
) : BuilderRepository {

    companion object {
        const val BASE_URL = "https://api.sparkbuilder.ai/v1"
    }

    private val fallbackFake = FakeBuilderRepository(context)

    private suspend fun getAuthorizationHeader(): String? {
        return try {
            val user = Firebase.auth.currentUser ?: return null
            val tokenResult = user.getIdToken(false).await()
            val token = tokenResult.token ?: return null
            "Bearer $token"
        } catch (_: Exception) {
            null
        }
    }

    @Suppress("unused")
    private suspend fun openAuthenticatedConnection(endpointPath: String): HttpURLConnection =
        withContext(Dispatchers.IO) {
            val url = URL("$BASE_URL/${endpointPath.trimStart('/')}")
            (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 15_000
                getAuthorizationHeader()?.let { authHeader ->
                    setRequestProperty("Authorization", authHeader)
                }
                setRequestProperty("Accept", "application/json")
            }
        }

    override suspend fun listProjects(): List<BuilderProject> = fallbackFake.listProjects()

    override suspend fun createProject(
        name: String,
        stack: BuilderStack,
        mode: BuilderMode
    ): BuilderProject = fallbackFake.createProject(name, stack, mode)

    override suspend fun renameProject(projectId: String, newName: String): BuilderProject =
        fallbackFake.renameProject(projectId, newName)

    override suspend fun duplicateProject(projectId: String): BuilderProject =
        fallbackFake.duplicateProject(projectId)

    override suspend fun deleteProject(projectId: String): Boolean =
        fallbackFake.deleteProject(projectId)

    override suspend fun updateProjectMode(projectId: String, mode: BuilderMode): BuilderProject =
        fallbackFake.updateProjectMode(projectId, mode)

    override suspend fun updateProjectStatus(
        projectId: String,
        status: BuilderProjectStatus
    ): BuilderProject = fallbackFake.updateProjectStatus(projectId, status)

    override suspend fun updateProjectStack(projectId: String, stack: BuilderStack): BuilderProject =
        fallbackFake.updateProjectStack(projectId, stack)

    override suspend fun updateProjectPrimaryColor(
        projectId: String,
        primaryColorHex: Long
    ): BuilderProject = fallbackFake.updateProjectPrimaryColor(projectId, primaryColorHex)

    override fun streamBuild(
        projectId: String,
        prompt: String,
        attachments: List<Uri>
    ): Flow<BuildEvent> = fallbackFake.streamBuild(projectId, prompt, attachments)

    override fun streamRun(
        projectId: String,
        runId: String,
        request: RunRequest,
        lastEventId: String?
    ): Flow<RunEvent> = fallbackFake.streamRun(projectId, runId, request, lastEventId)

    override suspend fun cancelRun(projectId: String, runId: String): Boolean =
        fallbackFake.cancelRun(projectId, runId)

    override suspend fun restoreCheckpoint(projectId: String, checkpointId: String): Boolean =
        fallbackFake.restoreCheckpoint(projectId, checkpointId)

    override suspend fun getUsageQuota(): BuilderUsageQuota =
        fallbackFake.getUsageQuota()

    override suspend fun enhancePrompt(prompt: String, style: BuilderStyleVibe): String =
        fallbackFake.enhancePrompt(prompt, style)

    override suspend fun listFiles(projectId: String): List<BuilderFileNode> =
        fallbackFake.listFiles(projectId)

    override suspend fun readFile(projectId: String, path: String): String =
        fallbackFake.readFile(projectId, path)

    override suspend fun saveFile(projectId: String, path: String, content: String): Boolean =
        fallbackFake.saveFile(projectId, path, content)

    override suspend fun renameFile(projectId: String, oldPath: String, newPath: String): Boolean =
        fallbackFake.renameFile(projectId, oldPath, newPath)

    override suspend fun deleteFile(projectId: String, path: String): Boolean =
        fallbackFake.deleteFile(projectId, path)

    override suspend fun updateProjectDescription(projectId: String, description: String): BuilderProject =
        fallbackFake.updateProjectDescription(projectId, description)

    override suspend fun getProjectEnvVars(projectId: String): List<ProjectEnvVar> =
        fallbackFake.getProjectEnvVars(projectId)

    override suspend fun saveProjectEnvVars(projectId: String, envVars: List<ProjectEnvVar>): Boolean =
        fallbackFake.saveProjectEnvVars(projectId, envVars)

    override suspend fun previewUrl(projectId: String): String? =
        fallbackFake.previewUrl(projectId)

    override suspend fun getBundledPreviewHtml(projectId: String): String =
        fallbackFake.getBundledPreviewHtml(projectId)

    override suspend fun publish(
        projectId: String,
        visibility: PublishVisibility
    ): PublishResult = fallbackFake.publish(projectId, visibility)

    override suspend fun getPublishResult(projectId: String): PublishResult? =
        fallbackFake.getPublishResult(projectId)

    override suspend fun downloadZip(projectId: String): Result<Uri> =
        fallbackFake.downloadZip(projectId)
}

fun isDeviceOnline(context: Context): Boolean {
    return try {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return true
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    } catch (_: Exception) {
        true
    }
}
