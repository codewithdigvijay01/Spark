package com.example.ui.screens.coding

import android.text.format.DateUtils
import androidx.compose.ui.draw.shadow
import kotlinx.coroutines.launch
import com.example.ui.theme.accentInk
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.example.ui.theme.InterFont

@Composable
internal fun StudioMark(modifier: Modifier, active: Boolean = false) {
    val tint = ink.text
    val turn = remember { Animatable(0f) }
    val motion = studioMotion
    LaunchedEffect(motion, active) {
        if (!motion) turn.snapTo(0f)
        else if (active) {
            turn.animateTo(turn.value + 360f, infiniteRepeatable(tween(6500, easing = LinearEasing)))
        } else {
            turn.snapTo(-55f)
            turn.animateTo(0f, tween(920, easing = FastOutSlowInEasing))
        }
    }
    Canvas(modifier) {
        val radius = size.minDimension / 2f
        rotate(turn.value) {
            repeat(12) { i ->
                rotate(30f * i) {
                    val length = if (i % 3 == 0) .91f else if (i % 2 == 0) .78f else .71f
                    drawLine(tint, center - Offset(0f, radius * .31f),
                        center - Offset(0f, radius * length), radius * .119f, StrokeCap.Round)
                }
            }
        }
    }
}

@Composable
internal fun StudioHome(state: StudioWorkspace, actions: StudioActions) {
    val ongoing = state.recent.firstOrNull { !it.finished }
    val recent = state.recent.filterNot { it.id == ongoing?.id }.take(4)
    val device = state.projects.take(3)
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val small = maxHeight < 460.dp
        val compact = maxWidth < 350.dp
        val top = if (small) 8.dp else if (ongoing == null) (maxHeight * .11f).coerceIn(18.dp, 96.dp) else 18.dp
        LazyColumn(Modifier.widthIn(max = 620.dp).fillMaxHeight().fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = top, bottom = 24.dp)) {
            item("intro") {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    Text("What will you build?", fontFamily = InterFont, fontWeight = FontWeight.Medium,
                        color = ink.text, fontSize = if (compact) 23.sp else 26.sp,
                        lineHeight = 32.sp, letterSpacing = (-.85).sp, textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("studio_heading"))
                    Spacer(Modifier.height(if (small) 16.dp else 27.dp))
                }
            }
            item("actions") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    fun prefill(value: String) {
                        if (state.prompt.isBlank()) state.prompt = value
                        else state.prompt = state.prompt.trimEnd() + "\n" + value
                        state.focusRequest++
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        StudioActionCard("Build an app", Icons.Outlined.GridView, small) { state.sheet = StudioSheet.ANDROID }
                        StudioActionCard("Create a website", Icons.Outlined.WebAsset, small) { prefill("Create a responsive website for ") }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        StudioActionCard("Fix a project", Icons.Outlined.Build, small) {
                            if (state.prompt.isBlank()) state.prompt = "Find and fix this issue in my project: "
                            state.sheet = StudioSheet.PROJECTS
                        }
                        StudioActionCard("Import repository", Icons.Outlined.FolderOpen, small) { state.sheet = StudioSheet.IMPORT }
                    }
                }
            }
            item("connection") {
                Row(Modifier.padding(top = 14.dp).horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { state.sheet = StudioSheet.STATUS }) {
                        Icon(Icons.Outlined.CloudQueue, null, Modifier.size(18.dp), tint = ink.secondary)
                        Spacer(Modifier.width(7.dp))
                        Text(state.cloudDescription, fontSize = 13.sp, color = ink.secondary)
                    }
                    if (state.problem != null && !state.connecting) {
                        TextButton(onClick = { state.scope.launch { state.discover() } }) {
                            Text("Retry", color = ink.accentInk)
                        }
                    }
                }
            }
            ongoing?.let { current ->
                item("resume") {
                    Spacer(Modifier.height(22.dp))
                    StudioProjectLine(current.name, "${current.status.humanize()} · ${current.stage.humanize()}",
                        Icons.Outlined.PlayCircleOutline, "Resume") { state.openCloud(current.id) }
                }
            }
            if (recent.isNotEmpty() || device.isNotEmpty()) {
                item("recent") {
                    Row(Modifier.fillMaxWidth().padding(top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Recent workspaces", fontWeight = FontWeight.SemiBold, fontFamily = InterFont,
                            fontSize = 15.sp, color = ink.text, modifier = Modifier.weight(1f))
                        TextButton(onClick = { state.sheet = StudioSheet.PROJECTS }) {
                            Text("View all", color = ink.secondary, fontSize = 13.sp)
                        }
                    }
                }
                items(recent, key = { "cloud-" + it.id }) { task ->
                    StudioProjectLine(task.name, "${task.status.humanize()} · ${relativeTime(task.updated)}", Icons.Outlined.CloudQueue) {
                        state.openCloud(task.id)
                    }
                }
                items(device, key = { "local-" + it.projectId }) { project ->
                    StudioProjectLine(project.name, "On device · ${relativeTime(project.updatedAtMs)}", Icons.Outlined.FolderOpen) {
                        state.openLocal(project, true)
                    }
                }
            }
        }
    }
}

internal fun relativeTime(ms: Long): String = if (ms > 0)
    DateUtils.getRelativeTimeSpanString(ms, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString() else "Saved"

@Composable
private fun RowScope.StudioActionCard(label: String, image: ImageVector, small: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(26.dp)
    Row(Modifier.weight(1f).heightIn(min = 49.dp)
        .shadow(3.dp, shape, ambientColor = ink.iosSubtleShadow, spotColor = ink.iosSubtleShadow)
        .clip(shape).background(ink.paper).border(.8.dp, ink.iosBorders, shape)
        .clickable(onClick = onClick).padding(horizontal = 9.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally)) {
        Icon(image, null, Modifier.size(19.dp), tint = ink.text)
        Text(label, color = ink.text, fontFamily = InterFont, fontWeight = FontWeight.Medium,
            fontSize = if (small) 12.sp else 13.sp, lineHeight = 17.sp, letterSpacing = (-.32).sp)
    }
}

@Composable
internal fun StudioProjectLine(name: String, subtitle: String, icon: ImageVector,
    endLabel: String? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick)
        .padding(horizontal = 4.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(35.dp).clip(RoundedCornerShape(12.dp)).background(ink.iosSecondarySurface),
            contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = ink.text, modifier = Modifier.size(17.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(name, fontFamily = InterFont, fontWeight = FontWeight.Medium, fontSize = 14.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis, color = ink.text)
            Text(subtitle, fontFamily = InterFont, fontSize = 12.sp, lineHeight = 17.sp,
                maxLines = 2, overflow = TextOverflow.Ellipsis, color = ink.secondary)
        }
        if (endLabel == null) Icon(Icons.Outlined.ChevronRight, null, tint = ink.tertiary, modifier = Modifier.size(18.dp))
        else Text(endLabel, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = ink.text)
    }
}
