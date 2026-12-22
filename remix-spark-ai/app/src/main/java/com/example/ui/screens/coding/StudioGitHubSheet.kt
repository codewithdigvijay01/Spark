package com.example.ui.screens.coding

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import org.json.JSONObject

@Composable
internal fun AndroidAppSheet(state: StudioWorkspace) {
    var name by rememberSaveable { mutableStateOf(state.command?.takeIf { it.verb == "android" }?.argument.orEmpty()) }
    HelpText("Create a working Kotlin and Compose project with a unit test. Files stay on your device until you choose to share them.")
    StudioField(name, "App name") { name = it.take(46) }
    state.message?.let { HelpText(it) }
    StudioButton(state.pending ?: "Create Android project", !state.busy && name.isNotBlank()) { state.createAndroidApp(name) }
    StudioProjectLine("Start with a prompt", "Plan the app before creating files", Icons.Outlined.Edit) {
        if (!state.busy) {
            state.prompt = (state.prompt.trimEnd() + "\nBuild an Android app that ").trimStart()
            state.sheet = null
            state.focusRequest++
        }
    }
}

@Composable
internal fun GitHubEntry(state: StudioWorkspace) {
    StudioProjectLine("GitHub", "Repositories, branches and APK builds", Icons.Outlined.AccountTree) {
        state.sheet = StudioSheet.GITHUB
    }
}

@Composable
private fun SecondaryAction(label: String, enabled: Boolean = true, action: () -> Unit) {
    TextButton(onClick = action, enabled = enabled, contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)) {
        Text(label, color = if (enabled) ink.text else ink.secondary, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun ReadableCode(value: String) {
    SelectionContainer {
        Text(value, modifier = Modifier.fillMaxWidth().background(ink.iosSecondarySurface, RoundedCornerShape(14.dp))
            .padding(13.dp).horizontalScroll(rememberScrollState()), color = ink.text, fontFamily = FontFamily.Monospace,
            fontSize = 12.sp, lineHeight = 18.sp, softWrap = false)
    }
}

@Composable
internal fun GitHubSheet(state: StudioWorkspace) {
    val git = remember(state, state.selectedProject) { StudioGitHub(state) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val status = git.status
    val review = git.review
    val repos = git.repositories
    val command = remember { state.command }
    androidx.compose.runtime.DisposableEffect(state) { onDispose { state.command = null } }
    var downloadId by rememberSaveable { mutableStateOf("") }
    val target = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.android.package-archive")) { uri ->
        if (uri != null && downloadId.isNotBlank()) git.download(downloadId, uri)
        downloadId = ""
    }
    LaunchedEffect(git, git.accessible, lifecycle) {
        if (git.accessible) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            if (git.review == null && git.repositories == null) git.refresh()
            while (true) {
                delay(20000)
                if (git.runs.any { it.optBoolean("active") } && git.review == null && git.repositories == null)
                    git.refresh()
            }
        }
    }
    Row(Modifier.fillMaxWidth().testTag("studio_github"), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(if (status?.optBoolean("connected") == true) "@" + status.getString("login") else "GitHub Workspace",
                color = ink.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            HelpText(if (state.home) "Choose a repository or start a project." else state.currentName)
        }
        if (git.accessible) IconButton(onClick = git::refresh, enabled = !git.busy && review == null) {
            Icon(Icons.Outlined.Refresh, "Refresh GitHub", tint = ink.text)
        }
    }
    git.pending?.let {
        LinearProgressIndicator(color = ink.text, trackColor = ink.iosSecondarySurface, modifier = Modifier.fillMaxWidth())
        HelpText(it)
    }
    if (command?.verb == "fix-build" && git.runs.none { it.optionalText("details").isNotBlank() }) {
        HelpText("No failed build logs are available in this workspace yet.")
    }
    git.notice?.let { HelpText(it) }
    git.warning?.let { Text(it, fontSize = 14.sp, color = MaterialTheme.colorScheme.error) }
    Column(if (studioMotion) Modifier.fillMaxWidth().animateContentSize() else Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        when {
            !git.accessible || status?.optBoolean("configured") == false -> {
                HelpText(when {
                    state.uid.isBlank() -> "Sign in to Spark to link GitHub. You can start with a local Android project now."
                    state.endpoint == null -> "Your Studio server URL is missing. Ask the operator to configure spark_studio_url in Firebase Remote Config."
                    else -> "The server needs an installed GitHub App with device authorization and encrypted storage."
                })
                if (state.home) StudioProjectLine("Create Android project", "Kotlin and Compose · on device", Icons.Outlined.PhoneAndroid) {
                    state.sheet = StudioSheet.ANDROID
                }
                StudioButton("Server & usage") { state.sheet = StudioSheet.STATUS }
            }
            status == null -> if (!git.busy) StudioButton("Check connection") { git.refresh() }
            !status.optBoolean("connected") -> ConnectGitHub(git, status)
            review != null -> GitHubReview(git, review)
            repos != null -> GitHubRepositoryList(state, git, repos)
            else -> {
                val link = status.optJSONObject("link")
                if (!state.home) ProjectGitHubActions(state, git, link)
                if (git.runs.isNotEmpty()) {
                    HorizontalDivider(color = ink.iosBorders)
                    Text("APK builds", color = ink.text, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                    git.runs.forEach { run ->
                        key(run.getString("id")) {
                            GitHubRun(state, git, run) {
                                downloadId = run.getString("id")
                                target.launch("spark-" + run.getString("commitSha").take(8) + "-debug.apk")
                            }
                        }
                    }
                }
                HorizontalDivider(color = ink.iosBorders)
                StudioProjectLine("Import from GitHub", "Open a new local workspace", Icons.Outlined.FolderOpen) { git.list(1) }
                if (state.home) StudioProjectLine("New Android app", "Start with a Kotlin and Compose project", Icons.Outlined.PhoneAndroid) {
                    state.sheet = StudioSheet.ANDROID
                }
                val install = status.optionalText("installation")
                if (install.isNotEmpty()) SecondaryAction("Manage repository access") { git.open(install) }
                SecondaryAction("Disconnect GitHub", !git.busy) {
                    state.ask("Disconnect GitHub?", "Remove this GitHub session from Spark. Active builds can continue on GitHub. Reconnect to check them.", "Disconnect", git::disconnect)
                }
            }
        }
    }
}

@Composable
private fun ConnectGitHub(git: StudioGitHub, status: JSONObject) {
    val device = git.device
    HelpText("Authorize the Spark GitHub App in your browser. Choose only repositories you want Spark to access. Spark never needs your GitHub password.")
    val install = status.optionalText("installation")
    if (install.isNotEmpty()) SecondaryAction("Install the GitHub App") { git.open(install) }
    if (device != null) {
        SelectionContainer {
            Text(device.getString("code"), color = ink.text, fontSize = 25.sp, letterSpacing = 3.sp, fontFamily = FontFamily.Monospace)
        }
        HelpText("Only enter this one-time code at github.com/login/device. Come back after approval.")
        StudioButton("Open GitHub", !git.busy) { git.open(device.getString("verificationUrl")) }
    }
    if (device != null || status.optJSONObject("pending") != null)
        StudioButton("Check authorization", !git.busy) { git.checkLink() }
    SecondaryAction(if (device == null) "Connect GitHub" else "Request another code", !git.busy, git::begin)
}

@Composable
private fun GitHubRepositoryList(state: StudioWorkspace, git: StudioGitHub, response: JSONObject) {
    SecondaryAction("Back to GitHub", !git.busy, git::closeList)
    val repos = response.optJSONArray("repositories").entries()
    if (repos.isEmpty()) HelpText("No accessible repositories on this page. Check your GitHub App installation.")
    repos.forEach { repo ->
        val full = repo.getString("name")
        StudioProjectLine(full, (if (repo.optBoolean("private")) "Private" else "Public · read only") +
            " · " + repo.getString("branch"), Icons.Outlined.FolderOpen) {
            if (!git.busy) state.ask("Import $full?",
                "Spark will fetch this repository on the server and save supported text files to this device. Review files before sending anything to an AI provider.",
                "Import") { git.importProject(full) }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        if (git.page > 1) SecondaryAction("Previous", !git.busy) { git.list(git.page - 1) }
        if (response.optBoolean("more")) SecondaryAction("Next page", !git.busy) { git.list(git.page + 1) }
    }
}

@Composable
private fun ProjectGitHubActions(state: StudioWorkspace, git: StudioGitHub, link: JSONObject?) {
    val preset = state.command
    val fresh = preset?.verb == "repo" || (preset?.verb == "apk" && preset.argument.isNotBlank())
    var create by remember(link?.optString("full")) { mutableStateOf(link == null || fresh ||
        (preset?.verb == "apk" && link?.optBoolean("managed") != true)) }
    val android = state.repository.files.hasAndroidAppModule()
    var buildAfter by remember(state.selectedProject) { mutableStateOf(preset?.verb == "apk" && android) }
    var name by rememberSaveable(state.selectedProject) { mutableStateOf(preset?.argument?.takeIf { it.isNotBlank() } ?: state.currentName.replace(Regex("[^a-zA-Z0-9_-]+"), "-").trim('-').take(65)) }
    val ready = !state.home && state.repository.files.isNotEmpty() && state.attached.isEmpty() &&
        (state.local != null || (state.task?.finished == true && state.repository.sequence == state.task?.seq))
    if (android && ready && (create || link?.optBoolean("managed") == true)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            HelpText("Build a debug APK after publishing", Modifier.weight(1f))
            androidx.compose.material3.Switch(checked = buildAfter, onCheckedChange = { buildAfter = it },
                modifier = Modifier.testTag("github_build_after"))
        }
    }
    val combined = buildAfter && android
    if (link != null) {
        StudioProjectLine(link.getString("full"), link.getString("branch") + " · " + link.getString("head").take(8),
            Icons.Outlined.AccountTree) { git.open(link.getString("url")) }
        if (ready && !create) {
            StudioButton(if (combined) "Review changes and build" else "Review changes for GitHub", !git.busy) {
                git.prepare("push", buildAfter = combined)
            }
            if (link.optBoolean("managed")) {
                StudioButton("Review APK build", !git.busy) { git.prepare("build") }
            } else HelpText("Use a new private Spark repository for an APK. Spark leaves the imported workflow alone.")
        }
        SecondaryAction(if (create) "Keep current repository" else "Create another private repository", !git.busy) { create = !create }
    }
    if (!ready) HelpText("Finish the task and open its latest saved files to publish. Unsent attachments stay on this device.")
    else if (create) {
        StudioField(name, "Private repository name") { name = it.take(70) }
        HelpText("Review ${state.repository.files.size} saved files for secrets first. Spark will stage these files on your server for approval. Creating a repository changes this workspace’s GitHub link.")
        StudioButton(if (combined) "Review repository and build" else "Review private repository", name.isNotBlank() && !git.busy) { git.prepare("create", name, combined) }
    }
}

@Composable
private fun GitHubReview(git: StudioGitHub, item: JSONObject) {
    val create = item.getString("action") == "create"
    val build = item.getString("action") == "build"
    val workflows = item.strings("autoWorkflows")
    val combined = item.optBoolean("buildAfter")
    val needsUsage = requiresActionsConsent(item.getString("action"),combined,workflows)
    var allowUsage by remember(item) { mutableStateOf(false) }
    var full by remember(item) { mutableStateOf(false) }
    Text(item.getString("full"), fontWeight = FontWeight.SemiBold, color = ink.text)
    HelpText(item.getString("branch") + item.optionalText("sourceSha").takeIf { it.isNotBlank() }?.let { " · " + it.take(12) }.orEmpty())
    HelpText(when {
        build -> "Run Gradle, unit tests and APK checks on GitHub Actions. The debug signing key is temporary. Use a test device and inspect the source first."
        create -> "Create a private repository, install the reviewed manual build workflow and publish these files to a new branch."
        else -> "Publish these changes to a new branch. Existing branches stay unchanged."
    })
    if (combined) HelpText("Then run Gradle and unit tests on GitHub Actions for that exact commit. The debug APK uses a temporary signing key.")
    if (!build) ReadableCode(item.strings("files").joinToString("\n"))
    if (create) {
        SecondaryAction(if (full) "Hide workflow" else "Inspect workflow") { full = !full }
        if (full) ReadableCode(item.getString("workflow"))
    }
    if (workflows.isNotEmpty()) {
        HelpText("Existing workflows may execute on push with repository permissions. Check these files on GitHub before approving.")
        ReadableCode(workflows.joinToString("\n"))
    }
    if (needsUsage) Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = allowUsage, onCheckedChange = { allowUsage = it },
            colors = CheckboxDefaults.colors(checkedColor = ink.text, checkmarkColor = ink.iosBackground))
        HelpText("I authorize GitHub Actions usage and any applicable charges.", Modifier.weight(1f))
    }
    StudioButton(when {
        build -> "Start APK build"
        combined && create -> "Create privately and build APK"
        combined -> "Publish branch and build APK"
        create -> "Create and publish privately"
        else -> "Publish branch"
    },
        !git.busy && (!needsUsage || allowUsage)) { git.confirm(allowUsage) }
    SecondaryAction("Reject", !git.busy, git::reject)
}

@Composable
private fun GitHubRun(state: StudioWorkspace, git: StudioGitHub, run: JSONObject, download: () -> Unit) {
    val id = run.getString("id")
    val details = run.optionalText("details")
    val status = run.getString("state")
    var expanded by remember { mutableStateOf(false) }
    Text(run.getString("commitSha").take(9) + "  ·  " + status.humanize(), fontWeight = FontWeight.Medium, color = ink.text)
    HelpText(run.getString("full") + " · " + relativeTime(run.getLong("updated")))
    if (run.optBoolean("download")) StudioButton("Download debug APK", !git.busy, download)
    else if (status == "success") HelpText("This build artifact expired. Start a new build for another APK.")
    if (details.isNotBlank()) {
        if (details.length > 230) SecondaryAction(if (expanded) "Hide details" else "Show build output") { expanded = !expanded }
        if (expanded) ReadableCode(details) else HelpText(details.take(230))
        if (status == "failed" && (state.local != null || state.task?.finished == true)) {
            SecondaryAction("Draft a fix in Studio", !git.busy) {
                if (state.prompt.isBlank()) git.debug(run)
                else state.ask("Replace your draft?", "Use the redacted build errors as context. You can edit and review before sending.", "Replace") { git.debug(run) }
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        SecondaryAction("Open on GitHub") { git.open(run.getString("url")) }
        if (run.optBoolean("active") && run.optLong("runId") > 0L && status != "cancelling")
            SecondaryAction("Stop build", !git.busy) {
                state.ask("Stop this build?", "Cancel this workflow run on GitHub. Usage already incurred may still be charged.", "Stop") { git.cancel(id) }
            }
    }
}
