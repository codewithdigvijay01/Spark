package com.example.ui.navigation

import androidx.compose.animation.core.*
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import kotlinx.coroutines.delay
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.navigation.*
import com.example.ui.components.SparkCircleAction
import com.example.ui.components.SparkSearchField
import com.example.ui.components.SparkSidebarMenuButton
import com.example.ui.theme.*

@Composable
fun SparkHubScreen(
    onOpenSidebar: () -> Unit,
    onOpen: (SparkPlace) -> Unit,
    onReorder: () -> Unit,
    onChange: (List<SparkPlace>) -> Unit,
    pins: List<SparkPlace> = SparkPlace.builtIns,
    access: SparkAccess = LocalSparkAccess.current,
    bottomNavClearanceDp: Dp = 0.dp,
    reduceMotion: Boolean = false,
    availability: Map<SparkPlace, String> = emptyMap(),
    blocked: Set<SparkPlace> = emptySet()
) {
    val t = LocalSparkTokens.current
    var query by rememberSaveable { mutableStateOf("") }
    val drag = LocalHubDrag.current ?: remember { HubDrag(null) }
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("spark_hub_tiles_v1", 0) }
    val storageKey = drag.account ?: ":guest"
    var order by remember(storageKey) {
        val saved = prefs.getString(storageKey, "").orEmpty().split(',').mapNotNull(SparkPlace::parse)
        mutableStateOf((saved + SparkPlace.entries).distinct().filterNot { it == SparkPlace.HUB })
    }
    val places = remember(order, access, blocked, query, availability) {
        val term = query.trim()
        order.filter { p -> access.allows(p) && p !in blocked &&
            listOf(p.label, p.detail, p.id, availability[p].orEmpty()).any { it.contains(term, true) }
        }.let { if (term.isEmpty()) it.take(8) else it }
    }
    var editing by remember { mutableStateOf(false) }
    val layout = LocalLayoutDirection.current
    val focus = LocalFocusManager.current
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val narrow = LocalConfiguration.current.screenWidthDp < 350 && density.fontScale > 1.1f
    val grid = rememberLazyGridState()
    var bounds by remember { mutableStateOf(Rect.Zero) }
    val livePins by rememberUpdatedState(pins)
    val commit by rememberUpdatedState(onChange)
    fun hit(point: Offset): SparkPlace? {
        if (!bounds.contains(point)) return null
        val local = point - bounds.topLeft
        return grid.layoutInfo.visibleItemsInfo.firstOrNull {
            local.x >= it.offset.x && local.x < it.offset.x + it.size.width &&
                local.y >= it.offset.y && local.y < it.offset.y + it.size.height
        }?.key?.let(SparkPlace::parse)
    }
    fun reorder(source: SparkPlace, target: SparkPlace) {
        if (source == target || target !in places || source !in places) return
        order = order.toMutableList().apply { add(indexOf(target), removeAt(indexOf(source))) }
        prefs.edit().putString(storageKey, order.joinToString(",") { it.id }).apply()
    }
    fun toggle(p: SparkPlace) {
        when {
            p in livePins -> commit(PinnedTabs.remove(livePins, p))
            livePins.size < 5 -> commit(PinnedTabs.add(livePins, p))
            else -> onReorder()
        }
    }
    val moving = drag.item
    BackHandler(editing) { editing = false; drag.item = null }
    DisposableEffect(drag, places) { onDispose { drag.item = null } }
    LaunchedEffect(query) { if (query.isNotBlank()) grid.scrollToItem(0) }
    LaunchedEffect(moving) {
        if (moving != null) while (true) {
            val y = drag.pointer.y
            val edge = with(density) { 36.dp.toPx() }
            if (y in bounds.top..bounds.bottom) {
                if (y < bounds.top + edge) grid.scrollBy(-edge / 4)
                else if (y > bounds.bottom - edge) grid.scrollBy(edge / 4)
            }
            delay(32)
        }
    }
    val tilt = if (editing && !reduceMotion) {
        rememberInfiniteTransition(label = "Arrange tools").animateFloat(-1.05f, 1.05f,
            infiniteRepeatable(tween(185, easing = LinearEasing), RepeatMode.Reverse), label = "Jiggle")
    } else null
    Column(Modifier.fillMaxSize().background(t.iosBackground)
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top))
        .navigationBarsPadding().imePadding().padding(bottom = bottomNavClearanceDp)
        .testTag("spark_hub")) {
        com.example.ui.components.TopChrome(if (editing) "Arrange tools" else SparkPlace.HUB.label, leading = {
            if (editing) SparkCircleAction(Icons.Outlined.Tune, "Edit tabs", Modifier.testTag("hub_edit_tabs"), onClick = onReorder)
            else SparkSidebarMenuButton(t.isDark, onOpenSidebar, reduceMotion = reduceMotion, testTag = "hub_sidebar")
        }, trailing = {
            if (editing) SparkCircleAction(Icons.Outlined.Check, "Done arranging") { editing = false }
            else SparkCircleAction(Icons.Outlined.Settings, "Open settings", Modifier.testTag("hub_settings")) {
                onOpen(SparkPlace.SETTINGS)
            }
        })
        if (places.isEmpty()) {
            Column(Modifier.weight(1f).fillMaxWidth(), Arrangement.Center, Alignment.CenterHorizontally) {
                Text("No tools found", style = SparkStyle.row, color = t.iosPrimaryText)
                TextButton({ query = "" }) { Text("Clear search", color = t.accentInk) }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(if (density.fontScale > 1.45f) 1 else 2),
                state = grid, horizontalArrangement = Arrangement.spacedBy(18.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
                contentPadding = PaddingValues(horizontal = SparkStyle.pageInset, vertical = 21.dp),
                modifier = Modifier.weight(1f).fillMaxWidth().testTag("hub_grid")
                    .onGloballyPositioned { bounds = it.boundsInRoot() }
                    .pointerInput(places, layout) {
                        // Normal scrolling owns the gesture until a long press. In arrange
                        // mode intercept real drags before the grid can scroll, but let
                        // taps through to the pin button. Keep tracking outside the grid.
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val source = hit(down.position + bounds.topLeft) ?: return@awaitEachGesture
                            if (!editing) {
                                awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
                                focus.clearFocus()
                                editing = true
                                drag.pointer = down.position + bounds.topLeft
                                drag.item = source
                                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                            }
                            try {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    val change = event.changes.singleOrNull { it.id == down.id } ?: break
                                    if (event.changes.size != 1 || change.isConsumed || !editing) break
                                    if (drag.item == null) {
                                        if (!change.pressed) break
                                        if ((change.position - down.position).getDistance() < viewConfiguration.touchSlop) continue
                                        drag.item = source
                                    }
                                    change.consume()
                                    drag.pointer = change.position + bounds.topLeft
                                    if (!change.pressed) {
                                        val slot = drag.slot(livePins.size, layout)
                                        if (slot != null) commit(dropTab(livePins, source, slot))
                                        else hit(drag.pointer)?.let { reorder(source, it) }
                                        break
                                    }
                                }
                            } finally { drag.item = null }
                        }
                    }
            ) {
                itemsIndexed(places, key = { _, p -> p.id }) { index, p ->
                    val pinned = p in pins
                    val label = when {
                        pinned && pins.size == 1 -> "Keep one tab"
                        pinned -> "Unpin from tab bar"
                        pins.size == 5 -> "Edit full tab bar"
                        else -> "Pin to tab bar"
                    }
                    val shape = SparkStyle.panel
                    val placement = if (reduceMotion) Modifier else Modifier.animateItem(
                        fadeInSpec = tween(140), placementSpec = spring(stiffness = 510f), fadeOutSpec = tween(95))
                    Box(placement.fillMaxWidth().graphicsLayer {
                        rotationZ = (tilt?.value ?: 0f) * (if (index % 2 == 0) 1 else -1)
                        alpha = if (moving == p) .48f else 1f
                    }.shadow(3.dp, shape, ambientColor = t.iosSubtleShadow, spotColor = t.iosSubtleShadow)
                        .background(t.iosInputBackground, shape).border(.8.dp, t.iosBorders, shape)
                        .clip(shape).clickable { if (!editing && drag.item == null) onOpen(p) }
                        .semantics {
                            stateDescription = availability[p].orEmpty() + if (pinned) ", pinned" else ""
                            customActions = buildList {
                                if (!pinned || pins.size > 1) add(CustomAccessibilityAction(label) { toggle(p); true })
                                if (index > 0) add(CustomAccessibilityAction("Move earlier") { reorder(p, places[index-1]); true })
                                if (index < places.lastIndex) add(CustomAccessibilityAction("Move later") { reorder(p, places[index+1]); true })
                                add(CustomAccessibilityAction("Arrange tools") { editing = true; true })
                            }
                        }.testTag("hub_${p.id}")) {
                        Column(Modifier.fillMaxWidth().heightIn(min = 108.dp)
                            .padding(horizontal = if (narrow) 11.dp else 17.dp, vertical = 19.dp), verticalArrangement = Arrangement.SpaceBetween) {
                            Text(p.label, style = SparkStyle.row, fontWeight = FontWeight.SemiBold,
                                fontSize = if (narrow) 14.sp else 15.sp, color = t.iosPrimaryText)
                            Spacer(Modifier.height(12.dp))
                            Icon(p.tileIcon, null, Modifier.size(28.dp), tint = p.tileColor)
                        }
                        if (editing) IconButton({ toggle(p) }, enabled = !pinned || pins.size > 1,
                            modifier = Modifier.align(Alignment.BottomEnd).testTag("hub_menu_${p.id}")) {
                            Icon(if (pinned) Icons.Outlined.RemoveCircleOutline else Icons.Outlined.PushPin,
                                label, Modifier.size(19.dp))
                        }
                    }
                }
            }
        }
        SparkSearchField(query, { query = it }, "Search tools",
            Modifier.padding(com.example.ui.components.BottomInputDock.insets), inputTag = "hub_search")
    }
}

internal val SparkPlace.tileIcon get() = when (this) {
    SparkPlace.CHAT -> Icons.Filled.ChatBubble
    SparkPlace.AERA -> Icons.Filled.Cloud
    SparkPlace.PROJECTS -> Icons.Filled.Folder
    SparkPlace.CODE -> Icons.Filled.Code
    SparkPlace.SETTINGS -> Icons.Filled.Settings
    SparkPlace.SCHEDULE -> Icons.Filled.Schedule
    SparkPlace.PLUGINS -> Icons.Filled.Extension
    SparkPlace.IMAGES -> Icons.Filled.Image
    SparkPlace.CUSTOMIZE -> Icons.Filled.Tune
    else -> icon
}

internal val SparkPlace.tileColor get() = Color(when (this) {
    SparkPlace.CHAT -> 0xFF407CF6
    SparkPlace.AERA -> 0xFF00A3F5
    SparkPlace.PROJECTS -> 0xFFFFB933
    SparkPlace.CODE -> 0xFF6759DA
    SparkPlace.SETTINGS -> 0xFF15A7BD
    SparkPlace.SCHEDULE -> 0xFF8546D7
    SparkPlace.PLUGINS -> 0xFF19AF84
    SparkPlace.CUSTOMIZE -> 0xFFAF51C6
    else -> 0xFF449FE6
})

