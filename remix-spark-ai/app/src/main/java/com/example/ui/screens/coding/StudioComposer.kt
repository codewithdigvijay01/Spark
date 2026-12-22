package com.example.ui.screens.coding

import androidx.compose.animation.*
import androidx.compose.material.icons.automirrored.outlined.Send
import com.example.ui.components.BottomInputDock
import com.example.ui.theme.brand
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.example.ui.theme.InterFont

@Composable
internal fun StudioComposer(state: StudioWorkspace, actions: StudioActions, flight: PromptFlight) {
    val motion = studioMotion
    val compactHint = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 395 ||
        androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.1f
    val focus = remember { FocusRequester() }
    val manager = LocalFocusManager.current
    var focused by remember { mutableStateOf(false) }
    val active = state.acceptsInstructions
    val task = state.task
    val mini = !state.home && state.tab != CodingWorkspaceTab.ACTIVITY && !focused && state.prompt.isEmpty()
    val expanded = focused || state.prompt.length > 68 || state.prompt.contains('\n')

    val attachmentCount = state.attached.size + if (state.reference != null) 1 else 0
    val canSend = !state.busy && state.prompt.isNotBlank() && (active || task == null || task.finished)
    LaunchedEffect(state.focusRequest) {
        if (state.focusRequest > 0) focus.requestFocus()
    }
    Column(Modifier.fillMaxWidth().padding(BottomInputDock.insets),
        horizontalAlignment = Alignment.CenterHorizontally) {
        if (!mini && !focused && !state.home && (state.busy || state.reconnecting || (task?.queued ?: 0) > 0)) {
            TextButton(onClick = { state.sheet = StudioSheet.STATUS }) {
                Text(state.pending ?: if (state.reconnecting) "Reconnecting…" else "${task?.queued} instructions queued",
                    color = ink.secondary, fontSize = 12.sp)
            }
        }
            if (attachmentCount > 0) {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(5.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (state.reference != null) {
                        StudioPill("Reference", action = { state.sheet = StudioSheet.REFERENCE })
                        IconButton(onClick = { state.reference = null }, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Outlined.Close, "Remove reference", tint = ink.text, modifier = Modifier.size(17.dp))
                        }
                    }
                    state.attached.keys.forEach { path ->
                        StudioPill(path.take(22) + "  ×", action = { state.attached -= path })
                    }
                }
            }
        if (!mini) {
            Row(Modifier.horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (active) StudioRunControls(state)
                else {
                    StudioPicker(state.selectedModel, "studio_model") { state.sheet = StudioSheet.MODEL }
                    StudioPicker(state.depth.label.removeSuffix(" Build"), "studio_depth") { state.sheet = StudioSheet.DEPTH }
                }
            }
        }
        BottomInputDock.Frame(shape = RoundedCornerShape(BottomInputDock.radius), focused = focused) {
            Row(Modifier.fillMaxWidth().heightIn(min = BottomInputDock.height)
                .then(if (motion) Modifier.animateContentSize(tween(190)) else Modifier)
                .padding(horizontal = 3.dp).testTag("studio_composer"),
                verticalAlignment = Alignment.CenterVertically) {
                if (active) {
                    IconButton(onClick = actions.voice, enabled = !state.busy) {
                        Icon(Icons.Outlined.MicNone, "Dictate instructions", tint = ink.text)
                    }
                } else {
                    IconButton(onClick = { state.sheet = StudioSheet.ATTACH }, enabled = !state.busy,
                        modifier = Modifier.testTag("studio_attach")) {
                        Icon(Icons.Outlined.AttachFile, "Attach project, source or screenshot", tint = ink.text)
                    }
                }
                BasicTextField(value = state.prompt, onValueChange = { state.prompt = it.take(if (active) 3000 else 16000) },
                    readOnly = state.busy, minLines = 1,
                    maxLines = if (expanded) 5 else 1,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    cursorBrush = SolidColor(ink.text), textStyle = TextStyle(fontFamily = InterFont,
                        fontSize = 15.sp, lineHeight = 21.sp, color = ink.text),
                    modifier = Modifier.weight(1f).focusRequester(focus).onFocusChanged { focused = it.isFocused }
                        .onGloballyPositioned { if (!flight.flying) flight.origin = it.boundsInRoot() }.testTag("studio_input"),
                    decorationBox = { inner ->
                        Box {
                            if (state.prompt.isEmpty()) {
                                Text(when {
                                    active -> if (mini) "Add instructions…" else "Add instructions while Spark works…"
                                    state.home -> if (compactHint) "Ask Spark Code" else "Describe what you want to build…"
                                    else -> "Describe your changes…"
                                }, color = ink.secondary, fontFamily = InterFont, fontSize = 15.sp,
                                    lineHeight = 21.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            inner()
                        }
                    })
                if (mini && active) StudioRunControls(state, compact = true)
                else {
                    val tint by animateColorAsState(if (canSend) ink.brand else ink.brand.copy(alpha = .62f),
                        if (motion) tween(140) else snap(), label = "Send state")
                    IconButton(onClick = { manager.clearFocus(); state.requestStart() }, enabled = canSend,
                        modifier = Modifier.testTag("studio_start")) {
                        if (state.busy) CircularProgressIndicator(Modifier.size(18.dp), color = ink.text, strokeWidth = 2.dp)
                        else Icon(Icons.AutoMirrored.Outlined.Send, if (active) "Add instructions" else "Review and start",
                            tint = tint, modifier = Modifier.size(24.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun StudioPicker(value: String, tag: String, choose: () -> Unit) {
    val animate = studioMotion
    Row(Modifier.clip(CircleShape).clickable(onClick = choose).heightIn(min = 48.dp)
        .padding(horizontal = 12.dp).testTag(tag), verticalAlignment = Alignment.CenterVertically) {
        AnimatedContent(value, transitionSpec = {
            if (animate) (fadeIn(tween(145)) + slideInVertically { it / 3 }) togetherWith fadeOut(tween(90))
            else EnterTransition.None togetherWith ExitTransition.None
        }, label = "Coding preference") {
            Text(it, fontFamily = InterFont, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = ink.text)
        }
        Icon(Icons.Outlined.ExpandMore, null, Modifier.size(19.dp), tint = ink.text)
    }
}

@Composable
internal fun StudioPill(label: String, chevron: Boolean = false, tag: String = "", strong: Boolean = false,
    enabled: Boolean = true, action: () -> Unit) {
    val color = if (strong) ink.iosBackground else ink.text
    Row(Modifier.clip(CircleShape).background(if (strong) ink.text else ink.iosSecondarySurface)
        .clickable(enabled = enabled, onClick = action).heightIn(min = 36.dp)
        .then(if (tag.isEmpty()) Modifier else Modifier.testTag(tag))
        .padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontFamily = InterFont, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = color,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (chevron) {
            Spacer(Modifier.width(3.dp))
            Icon(Icons.Outlined.ExpandMore, null, tint = color, modifier = Modifier.size(15.dp))
        }
    }
}

@Composable
internal fun StudioRunControls(state: StudioWorkspace, compact: Boolean = false) {
    val task = state.task ?: return
    val resume = task.status == "paused"
    val pause = task.status in listOf("queued", "running")
    val label = if (resume) "Resume" else "Pause"
    val action = { state.control(if (resume) "resume" else "pause") }
    val stop = {
        state.ask("Stop this task?", "The worker will cancel active work. Saved files and checkpoints will remain available.", "Stop") {
            state.control("cancel")
        }
    }
    if (pause || resume) {
        if (compact) IconButton(onClick = action, enabled = !state.busy, modifier = Modifier.size(38.dp)) {
            Icon(if (resume) Icons.Outlined.PlayArrow else Icons.Outlined.Pause, label, tint = ink.text)
        } else StudioPill(label, enabled = !state.busy, action = action)
    }
    if (task.status !in terminalStates && task.status != "cancelling") {
        if (compact) IconButton(onClick = stop, enabled = !state.busy, modifier = Modifier.size(38.dp)) {
            Icon(Icons.Outlined.Stop, "Stop", tint = ink.text)
        } else StudioPill("Stop", strong = true, enabled = !state.busy, action = stop)
    }
}
