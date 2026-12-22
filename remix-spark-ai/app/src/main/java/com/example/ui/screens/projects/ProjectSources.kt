package com.example.ui.screens.projects

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.local.ProjectEntity
import com.example.data.local.ProjectFileEntity
import com.example.data.projects.ProjectFileUploadResult
import com.example.data.projects.ProjectsWorkspaceEngine
import com.example.ui.theme.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun SourcePicker(project: ProjectEntity) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val colors = LocalSparkTokens.current
    var loading by remember { mutableStateOf(false) }
    var issue by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && project.userId == ProjectsWorkspaceEngine.currentUserId()) {
            loading = true
            issue = null
            scope.launch {
                try {
                    val result = ProjectsWorkspaceEngine.uploadAndExtractProjectFile(context, project.id, uri)
                    if (result is ProjectFileUploadResult.Error) issue = result.message
                } finally { loading = false }
            }
        }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = SparkStyle.pageInset),
        verticalAlignment = Alignment.CenterVertically) {
        Text(issue ?: "Stored on this device", color = if (issue == null) colors.iosSecondaryText else colors.accentInk,
            style = SparkStyle.hint, modifier = Modifier.weight(1f))
        if (loading) CircularProgressIndicator(Modifier.size(21.dp), strokeWidth = 2.dp, color = colors.brand)
        else if (!project.isArchived) TextButton({
            try {
                picker.launch(arrayOf("text/*","application/pdf","image/*","application/json",
                    "application/vnd.openxmlformats-officedocument.wordprocessingml.document"))
            } catch (_: android.content.ActivityNotFoundException) { issue = "No document picker available." }
        }, modifier = Modifier.testTag("project_add_source")) {
            Icon(Icons.Outlined.AttachFile, null, Modifier.size(18.dp), tint = colors.iosPrimaryText)
            Text(if (issue != null) "Retry" else "Add file", color = colors.iosPrimaryText)
        }
    }
}

@Composable
internal fun SourceOptions(file: ProjectFileEntity) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var open by remember(file.id) { mutableStateOf(false) }
    var confirming by remember(file.id) { mutableStateOf(false) }
    var issue by remember(file.id) { mutableStateOf(false) }
    val t = LocalSparkTokens.current
    IconButton({ open = true }) {
        Icon(Icons.Outlined.MoreHoriz, "Review ${file.fileName}", tint = t.iosPrimaryText)
    }
    if (open) AlertDialog(
        onDismissRequest = { confirming = false; open = false },
        title = { Text(if (confirming) "Remove source?" else file.fileName) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(when {
                    issue -> "Could not remove the project copy. Try again."
                    confirming -> "Only the copy in this project will be removed. The original file will stay in place."
                    else -> file.extractedText.take(4000).ifBlank { "No readable text" } +
                        if (file.extractedText.length > 4000) "… (preview shortened)" else ""
                })
            }
        },
        confirmButton = {
            TextButton({
                if (!confirming) confirming = true
                else scope.launch {
                    try {
                        ProjectsWorkspaceEngine.deleteProjectFile(context, file.projectId, file.id)
                        open = false
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { issue = true }
                }
            }) { Text(if (confirming) "Confirm removal" else "Remove", color = t.accentInk) }
        },
        dismissButton = { TextButton({ confirming = false; open = false; issue = false }) { Text("Close") } }
    )
}
