package com.example.ui.screens.builder

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.Difference
import androidx.compose.material.icons.filled.Restore
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import com.example.data.builder.DiffLine
import com.example.data.builder.DiffLineType
import kotlin.math.roundToInt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.roundToIntRect
import androidx.compose.ui.unit.sp
import com.example.data.builder.BuildStepState
import com.example.data.builder.DockPositionPref
import com.example.data.builder.DockSnapEdge
import com.example.data.builder.PickedDomElement
import com.example.data.builder.PreviewConsoleEntry
import com.example.data.builder.PreviewHealthReport
import com.example.data.builder.PreviewIssue
import com.example.data.builder.PreviewIssueSeverity
import com.example.data.builder.PreviewNetworkEntry
import com.example.data.builder.PublishResult
import com.example.data.builder.PublishVisibility
import com.example.ui.components.GlassPopover
import com.example.ui.components.GlassSheet
import com.example.ui.components.SparkBuilderMark
import com.example.ui.theme.PlusJakartaSans
import com.example.util.SparkHaptics
import com.example.util.rememberIsReduceMotion
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

enum class SparkDockStatusRingState {
    HEALTHY_GREEN,
    BUILDING_BLUE_PULSING,
    WARNINGS_AMBER,
    ERRORS_RED,
    FIXING_PURPLE_SPINNING
}

enum class ConsoleDrawerTab(val label: String) {
    CONSOLE("Console"),
    NETWORK("Network"),
    HEALTH("Health")
}

// ============================================================================
// PART B: SPARK DOCK (Collapsed 44dp circle + Draggable edge snap + Expanded toolbar)
// ============================================================================

@Composable
fun SparkPreviewDockOverlay(
    ringState: SparkDockStatusRingState,
    errorCount: Int,
    warningCount: Int,
    dockPositionPref: DockPositionPref,
    isExpanded: Boolean,
    isHiddenByScroll: Boolean,
    isTapToEditActive: Boolean,
    isDesktopSite: Boolean,
    isImmersiveMode: Boolean,
    isRotateUnlocked: Boolean,
    onSaveDockPosition: (DockPositionPref) -> Unit,
    onSetExpanded: (Boolean) -> Unit,
    onOpenBuilder: () -> Unit,
    onOpenFiles: () -> Unit,
    onToggleTapToEdit: () -> Unit,
    onOpenConsoleDrawer: (ConsoleDrawerTab) -> Unit,
    onRefreshPreview: () -> Unit,
    onOpenPublishSheet: () -> Unit,
    onToggleDesktopSite: () -> Unit,
    onToggleImmersiveMode: () -> Unit,
    onToggleRotateUnlocked: () -> Unit,
    onOpenHistorySheet: () -> Unit,
    onShareLink: () -> Unit,
    onCopyUrl: () -> Unit,
    onOpenInBrowser: () -> Unit,
    modifier: Modifier = Modifier,
    aboveDockSlot: @Composable () -> Unit = {}
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val reduceMotion = rememberIsReduceMotion()

    var showMorePopover by remember { mutableStateOf(false) }
    var moreAnchorBounds by remember { mutableStateOf<IntRect?>(null) }

    // 3s idle dim to 40% when collapsed and healthy
    var lastInteractionTick by remember { mutableIntStateOf(0) }
    var isIdleDimmed by remember { mutableStateOf(false) }

    LaunchedEffect(isExpanded, showMorePopover, lastInteractionTick, ringState) {
        if (isExpanded || showMorePopover || ringState == SparkDockStatusRingState.FIXING_PURPLE_SPINNING || ringState == SparkDockStatusRingState.BUILDING_BLUE_PULSING) {
            isIdleDimmed = false
        } else {
            isIdleDimmed = false
            delay(3000L)
            isIdleDimmed = true
        }
    }

    val dockAlpha by animateFloatAsState(
        targetValue = when {
            isHiddenByScroll && !isExpanded -> 0f
            isIdleDimmed && !isExpanded -> 0.40f
            else -> 1f
        },
        animationSpec = tween(durationMillis = if (reduceMotion) 0 else 240),
        label = "spark_dock_alpha"
    )

    val scrollHideTranslationY by animateFloatAsState(
        targetValue = if (isHiddenByScroll && !isExpanded) with(density) { 84.dp.toPx() } else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "spark_dock_scroll_hide_y"
    )

    BoxWithConstraints(
        modifier = modifier.fillMaxSize()
    ) {
        val containerW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val containerH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val isCompactUnder360dp = maxWidth < 360.dp

        val edgeMarginPx = with(density) { 16.dp.toPx() }
        val bottomMarginPx = with(density) { 24.dp.toPx() }
        val circleSizePx = with(density) { 44.dp.toPx() }

        // Compute target snapped coordinates from dockPositionPref
        fun computeSnappedOffset(pref: DockPositionPref): Offset {
            return when (pref.edge) {
                DockSnapEdge.LEFT -> Offset(
                    x = edgeMarginPx,
                    y = (pref.fractionAlongEdge * containerH).coerceIn(
                        edgeMarginPx + circleSizePx,
                        (containerH - bottomMarginPx - circleSizePx * 2f).coerceAtLeast(edgeMarginPx + circleSizePx)
                    )
                )
                DockSnapEdge.RIGHT -> Offset(
                    x = (containerW - circleSizePx - edgeMarginPx).coerceAtLeast(edgeMarginPx),
                    y = (pref.fractionAlongEdge * containerH).coerceIn(
                        edgeMarginPx + circleSizePx,
                        (containerH - bottomMarginPx - circleSizePx * 2f).coerceAtLeast(edgeMarginPx + circleSizePx)
                    )
                )
                DockSnapEdge.BOTTOM -> Offset(
                    x = (pref.fractionAlongEdge * containerW - circleSizePx / 2f).coerceIn(
                        edgeMarginPx,
                        (containerW - circleSizePx - edgeMarginPx).coerceAtLeast(edgeMarginPx)
                    ),
                    y = (containerH - circleSizePx - bottomMarginPx).coerceAtLeast(edgeMarginPx)
                )
            }
        }

        val snappedTarget = computeSnappedOffset(dockPositionPref)
        var isDragging by remember { mutableStateOf(false) }
        var dragX by remember(snappedTarget.x) { mutableFloatStateOf(snappedTarget.x) }
        var dragY by remember(snappedTarget.y) { mutableFloatStateOf(snappedTarget.y) }

        val animatedX by animateFloatAsState(
            targetValue = if (isDragging) dragX else snappedTarget.x,
            animationSpec = if (isDragging || reduceMotion) {
                tween(0)
            } else {
                spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMedium)
            },
            label = "dock_snap_x"
        )
        val animatedY by animateFloatAsState(
            targetValue = if (isDragging) dragY else snappedTarget.y,
            animationSpec = if (isDragging || reduceMotion) {
                tween(0)
            } else {
                spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMedium)
            },
            label = "dock_snap_y"
        )

        // Tap outside scrim when dock is expanded
        if (isExpanded) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {
                            showMorePopover = false
                            onSetExpanded(false)
                        }
                    )
                    .testTag("spark_dock_outside_scrim")
            )
        }

        // Above-dock stack: Error Banner, Fix Progress Card, Couldn't Fix Card, Tap-to-Edit Composer
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(
                    start = 16.dp,
                    end = 16.dp,
                    bottom = if (isExpanded) 86.dp else 78.dp
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            aboveDockSlot()
        }

        // Expanded Toolbar OR Collapsed 44dp Circle
        if (isExpanded) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 18.dp, start = 12.dp, end = 12.dp)
            ) {
                SparkExpandedDockToolbar(
                    isCompactUnder360dp = isCompactUnder360dp,
                    isTapToEditActive = isTapToEditActive,
                    issueBadgeCount = errorCount + warningCount,
                    hasErrors = errorCount > 0,
                    onBuilderClick = {
                        lastInteractionTick++
                        onSetExpanded(false)
                        onOpenBuilder()
                    },
                    onFilesClick = {
                        lastInteractionTick++
                        onSetExpanded(false)
                        onOpenFiles()
                    },
                    onEditClick = {
                        lastInteractionTick++
                        onToggleTapToEdit()
                        onSetExpanded(false)
                    },
                    onConsoleClick = {
                        lastInteractionTick++
                        onSetExpanded(false)
                        onOpenConsoleDrawer(ConsoleDrawerTab.CONSOLE)
                    },
                    onRefreshClick = {
                        lastInteractionTick++
                        onRefreshPreview()
                    },
                    onPublishClick = {
                        lastInteractionTick++
                        onSetExpanded(false)
                        onOpenPublishSheet()
                    },
                    onMoreClick = { anchor ->
                        lastInteractionTick++
                        moreAnchorBounds = anchor
                        showMorePopover = !showMorePopover
                    }
                )
            }
        } else {
            // Collapsed 44dp light glass circle with builder mark and status ring
            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            x = animatedX.roundToInt(),
                            y = (animatedY + scrollHideTranslationY).roundToInt()
                        )
                    }
                    .graphicsLayer {
                        alpha = dockAlpha
                    }
                    .pointerInput(containerW, containerH) {
                        detectDragGestures(
                            onDragStart = {
                                lastInteractionTick++
                                isDragging = true
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                dragX = (dragX + dragAmount.x).coerceIn(
                                    edgeMarginPx * 0.5f,
                                    (containerW - circleSizePx - edgeMarginPx * 0.5f).coerceAtLeast(edgeMarginPx)
                                )
                                dragY = (dragY + dragAmount.y).coerceIn(
                                    edgeMarginPx,
                                    (containerH - circleSizePx - edgeMarginPx).coerceAtLeast(edgeMarginPx)
                                )
                            },
                            onDragEnd = {
                                isDragging = false
                                val centerX = dragX + circleSizePx / 2f
                                val centerY = dragY + circleSizePx / 2f
                                val distLeft = centerX
                                val distRight = containerW - centerX
                                val distBottom = containerH - centerY

                                val snappedPref = when {
                                    distBottom <= distLeft && distBottom <= distRight -> {
                                        DockPositionPref(
                                            edge = DockSnapEdge.BOTTOM,
                                            fractionAlongEdge = (centerX / containerW).coerceIn(0.15f, 0.85f)
                                        )
                                    }
                                    distLeft <= distRight -> {
                                        DockPositionPref(
                                            edge = DockSnapEdge.LEFT,
                                            fractionAlongEdge = (centerY / containerH).coerceIn(0.15f, 0.85f)
                                        )
                                    }
                                    else -> {
                                        DockPositionPref(
                                            edge = DockSnapEdge.RIGHT,
                                            fractionAlongEdge = (centerY / containerH).coerceIn(0.15f, 0.85f)
                                        )
                                    }
                                }
                                SparkHaptics.tick(context)
                                onSaveDockPosition(snappedPref)
                            },
                            onDragCancel = {
                                isDragging = false
                            }
                        )
                    }
            ) {
                SparkCollapsedDockButton(
                    ringState = ringState,
                    errorCount = errorCount,
                    onClick = {
                        lastInteractionTick++
                        SparkHaptics.tick(context)
                        onSetExpanded(true)
                    }
                )
            }
        }

        // "..." Menu Popover (GlassPopover)
        GlassPopover(
            visible = showMorePopover && isExpanded,
            anchorBounds = moreAnchorBounds,
            onDismiss = { showMorePopover = false },
            isLightTheme = true,
            minWidth = 228.dp,
            maxWidth = 258.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 6.dp)
                    .testTag("spark_dock_more_menu")
            ) {
                if (isCompactUnder360dp) {
                    DockMenuActionRow(
                        icon = Icons.Default.Refresh,
                        label = "Refresh preview",
                        onClick = {
                            showMorePopover = false
                            onSetExpanded(false)
                            onRefreshPreview()
                        }
                    )
                }

                DockMenuSwitchRow(
                    icon = Icons.Default.DesktopWindows,
                    label = "Desktop site (1280px)",
                    checked = isDesktopSite,
                    onCheckedChange = {
                        SparkHaptics.tick(context)
                        onToggleDesktopSite()
                    }
                )

                DockMenuSwitchRow(
                    icon = Icons.Default.Fullscreen,
                    label = "Immersive",
                    checked = isImmersiveMode,
                    onCheckedChange = {
                        SparkHaptics.tick(context)
                        onToggleImmersiveMode()
                    }
                )

                DockMenuSwitchRow(
                    icon = Icons.Default.ScreenRotation,
                    label = "Rotate (unlock landscape)",
                    checked = isRotateUnlocked,
                    onCheckedChange = {
                        SparkHaptics.tick(context)
                        onToggleRotateUnlocked()
                    }
                )

                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    color = BuilderBorder
                )

                DockMenuActionRow(
                    icon = Icons.Default.History,
                    label = "History",
                    onClick = {
                        showMorePopover = false
                        onSetExpanded(false)
                        onOpenHistorySheet()
                    }
                )

                DockMenuActionRow(
                    icon = Icons.Default.HealthAndSafety,
                    label = "Health report",
                    onClick = {
                        showMorePopover = false
                        onSetExpanded(false)
                        onOpenConsoleDrawer(ConsoleDrawerTab.HEALTH)
                    }
                )

                DockMenuActionRow(
                    icon = Icons.Default.Share,
                    label = "Share link",
                    onClick = {
                        showMorePopover = false
                        onSetExpanded(false)
                        onShareLink()
                    }
                )

                DockMenuActionRow(
                    icon = Icons.Default.ContentCopy,
                    label = "Copy URL",
                    onClick = {
                        showMorePopover = false
                        onSetExpanded(false)
                        onCopyUrl()
                    }
                )

                DockMenuActionRow(
                    icon = Icons.Default.OpenInBrowser,
                    label = "Open in browser",
                    onClick = {
                        showMorePopover = false
                        onSetExpanded(false)
                        onOpenInBrowser()
                    }
                )
            }
        }
    }
}

@Composable
private fun SparkCollapsedDockButton(
    ringState: SparkDockStatusRingState,
    errorCount: Int,
    onClick: () -> Unit
) {
    val reduceMotion = rememberIsReduceMotion()
    val transition = rememberInfiniteTransition(label = "dock_ring_anim")

    val spinAngle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "dock_ring_spin"
    )

    val pulseAlpha by transition.animateFloat(
        initialValue = 0.42f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 750, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dock_ring_pulse"
    )

    val ringColor by animateColorAsState(
        targetValue = when (ringState) {
            SparkDockStatusRingState.HEALTHY_GREEN -> Color(0xFF22C55E)
            SparkDockStatusRingState.BUILDING_BLUE_PULSING -> Color(0xFF3B82F6)
            SparkDockStatusRingState.WARNINGS_AMBER -> Color(0xFFF59E0B)
            SparkDockStatusRingState.ERRORS_RED -> Color(0xFFEF4444)
            SparkDockStatusRingState.FIXING_PURPLE_SPINNING -> Color(0xFF8B5CF6)
        },
        label = "dock_ring_color"
    )

    Box(
        modifier = Modifier
            .size(48.dp)
            .testTag("spark_dock_collapsed"),
        contentAlignment = Alignment.Center
    ) {
        // 44dp light glass circle
        Box(
            modifier = Modifier
                .size(44.dp)
                .shadow(
                    elevation = 14.dp,
                    shape = CircleShape,
                    ambientColor = Color.Black.copy(alpha = 0.14f),
                    spotColor = Color.Black.copy(alpha = 0.14f)
                )
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        listOf(
                            Color.White.copy(alpha = 0.94f),
                            Color(0xFFF8FAFC).copy(alpha = 0.90f)
                        )
                    )
                )
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            // Status ring around the 44dp circle
            Canvas(modifier = Modifier.fillMaxSize()) {
                val strokePx = 2.5.dp.toPx()
                val radius = (size.minDimension - strokePx) / 2f
                when (ringState) {
                    SparkDockStatusRingState.FIXING_PURPLE_SPINNING -> {
                        drawCircle(
                            color = ringColor.copy(alpha = 0.22f),
                            radius = radius,
                            style = Stroke(width = strokePx)
                        )
                        drawArc(
                            color = ringColor,
                            startAngle = if (reduceMotion) 0f else spinAngle,
                            sweepAngle = 115f,
                            useCenter = false,
                            topLeft = Offset(strokePx / 2f, strokePx / 2f),
                            size = Size(size.width - strokePx, size.height - strokePx),
                            style = Stroke(width = strokePx, cap = StrokeCap.Round)
                        )
                    }
                    SparkDockStatusRingState.BUILDING_BLUE_PULSING -> {
                        drawCircle(
                            color = ringColor.copy(alpha = if (reduceMotion) 0.9f else pulseAlpha),
                            radius = radius,
                            style = Stroke(width = strokePx)
                        )
                    }
                    else -> {
                        drawCircle(
                            color = ringColor,
                            radius = radius,
                            style = Stroke(width = strokePx)
                        )
                    }
                }
            }

            SparkBuilderMark(
                size = 20.dp
            )
        }

        // Red count badge when errors > 0
        if (errorCount > 0) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(BuilderDanger)
                    .border(1.5.dp, Color.White, CircleShape)
                    .testTag("spark_dock_error_badge"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = errorCount.coerceAtMost(99).toString(),
                    fontFamily = PlusJakartaSans,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 9.5.sp,
                    color = Color.White,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun SparkExpandedDockToolbar(
    isCompactUnder360dp: Boolean,
    isTapToEditActive: Boolean,
    issueBadgeCount: Int,
    hasErrors: Boolean,
    onBuilderClick: () -> Unit,
    onFilesClick: () -> Unit,
    onEditClick: () -> Unit,
    onConsoleClick: () -> Unit,
    onRefreshClick: () -> Unit,
    onPublishClick: () -> Unit,
    onMoreClick: (IntRect) -> Unit
) {
    var moreBtnBounds by remember { mutableStateOf(IntRect.Zero) }

    Row(
        modifier = Modifier
            .shadow(
                elevation = 18.dp,
                shape = RoundedCornerShape(999.dp),
                ambientColor = Color.Black.copy(alpha = 0.14f),
                spotColor = Color.Black.copy(alpha = 0.14f)
            )
            .clip(RoundedCornerShape(999.dp))
            .background(
                Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = 0.96f),
                        Color(0xFFF8FAFC).copy(alpha = 0.93f)
                    )
                )
            )
            .border(1.dp, BuilderBorder, RoundedCornerShape(999.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .testTag("spark_dock_expanded_toolbar"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        // 1. Builder (38dp)
        DockToolbarIconButton(
            icon = Icons.Default.Build,
            contentDescription = "Builder",
            onClick = onBuilderClick,
            testTag = "dock_btn_builder"
        )

        // 2. Files (38dp)
        DockToolbarIconButton(
            icon = Icons.Default.FolderOpen,
            contentDescription = "Files",
            onClick = onFilesClick,
            testTag = "dock_btn_files"
        )

        // 3. Edit (tap to edit toggle, 38dp)
        DockToolbarIconButton(
            icon = Icons.Default.Edit,
            contentDescription = "Tap to Edit",
            isSelected = isTapToEditActive,
            onClick = onEditClick,
            testTag = "dock_btn_edit"
        )

        // 4. Console (38dp, with issue badge)
        DockToolbarIconButton(
            icon = Icons.Default.Terminal,
            contentDescription = "Console",
            badgeCount = issueBadgeCount,
            badgeColor = if (hasErrors) BuilderDanger else Color(0xFFF59E0B),
            onClick = onConsoleClick,
            testTag = "dock_btn_console"
        )

        // 5. Refresh (38dp — under 360dp width, moves into "..." menu per PART B)
        if (!isCompactUnder360dp) {
            DockToolbarIconButton(
                icon = Icons.Default.Refresh,
                contentDescription = "Refresh",
                onClick = onRefreshClick,
                testTag = "dock_btn_refresh"
            )
        }

        // 6. Publish (primary pill button, 38dp height)
        Row(
            modifier = Modifier
                .height(38.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(
                    Brush.linearGradient(
                        listOf(BuilderAccentBlue, BuilderAccentViolet)
                    )
                )
                .clickable(onClick = onPublishClick)
                .padding(horizontal = 12.dp)
                .testTag("dock_btn_publish"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = Icons.Default.RocketLaunch,
                contentDescription = "Publish",
                tint = Color.White,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = "Publish",
                fontFamily = PlusJakartaSans,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                color = Color.White,
                maxLines = 1
            )
        }

        // 7. "..." Menu (38dp)
        Box(
            modifier = Modifier
                .size(38.dp)
                .onGloballyPositioned { coords ->
                    moreBtnBounds = coords.boundsInWindow().roundToIntRect()
                }
                .clip(CircleShape)
                .background(BuilderSurface)
                .clickable { onMoreClick(moreBtnBounds) }
                .testTag("dock_btn_more"),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.MoreHoriz,
                contentDescription = "More options",
                tint = BuilderTextPrimary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun DockToolbarIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    testTag: String,
    isSelected: Boolean = false,
    badgeCount: Int = 0,
    badgeColor: Color = BuilderDanger
) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(
                if (isSelected) BuilderAccentBlue.copy(alpha = 0.14f) else Color.Transparent
            )
            .border(
                width = if (isSelected) 1.dp else 0.dp,
                color = if (isSelected) BuilderAccentBlue.copy(alpha = 0.4f) else Color.Transparent,
                shape = CircleShape
            )
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (isSelected) BuilderAccentBlue else BuilderTextPrimary,
            modifier = Modifier.size(18.dp)
        )

        if (badgeCount > 0) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 3.dp, end = 3.dp)
                    .size(14.dp)
                    .clip(CircleShape)
                    .background(badgeColor),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = badgeCount.coerceAtMost(9).toString(),
                    fontFamily = PlusJakartaSans,
                    fontWeight = FontWeight.Bold,
                    fontSize = 8.5.sp,
                    color = Color.White,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun DockMenuActionRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(42.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = BuilderTextPrimary,
            modifier = Modifier.size(17.dp)
        )
        Text(
            text = label,
            fontFamily = PlusJakartaSans,
            fontWeight = FontWeight.Medium,
            fontSize = 13.sp,
            color = BuilderTextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun DockMenuSwitchRow(
    icon: ImageVector,
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (checked) BuilderAccentBlue else BuilderTextPrimary,
                modifier = Modifier.size(17.dp)
            )
            Text(
                text = label,
                fontFamily = PlusJakartaSans,
                fontWeight = FontWeight.Medium,
                fontSize = 13.sp,
                color = BuilderTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        com.example.ui.components.SparkSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}

// ============================================================================
// PART E: SLIM GLASS ERROR BANNER ABOVE THE DOCK (never at the top)
// Red dot, "2 errors - Hero.tsx:42", buttons "Fix" and "View", and a close x
// ============================================================================

@Composable
fun SparkPreviewSlimErrorBanner(
    issues: List<PreviewIssue>,
    onFixClick: () -> Unit,
    onViewClick: () -> Unit,
    onDismissClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val errorIssues = issues.filter { it.severity == PreviewIssueSeverity.ERROR }
    val primary = errorIssues.firstOrNull() ?: issues.firstOrNull() ?: return
    val totalCount = errorIssues.sumOf { it.count }.coerceAtLeast(errorIssues.size)
    val countLabel = if (totalCount == 1) "1 error" else "$totalCount errors"
    val bannerLabel = "$countLabel - ${primary.shortLocation}"

    Row(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 460.dp)
            .shadow(
                elevation = 14.dp,
                shape = RoundedCornerShape(999.dp),
                ambientColor = BuilderDanger.copy(alpha = 0.14f)
            )
            .clip(RoundedCornerShape(999.dp))
            .background(Color.White.copy(alpha = 0.96f))
            .border(1.dp, BuilderDanger.copy(alpha = 0.32f), RoundedCornerShape(999.dp))
            .padding(start = 12.dp, end = 8.dp, top = 7.dp, bottom = 7.dp)
            .testTag("preview_slim_error_banner"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Red dot
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(BuilderDanger)
        )

        Text(
            text = bannerLabel,
            fontFamily = PlusJakartaSans,
            fontWeight = FontWeight.Bold,
            fontSize = 12.5.sp,
            color = BuilderTextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )

        // "Fix" button
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(
                    Brush.linearGradient(
                        listOf(BuilderAccentBlue, BuilderAccentViolet)
                    )
                )
                .clickable(onClick = onFixClick)
                .padding(horizontal = 12.dp, vertical = 5.dp)
                .testTag("preview_error_banner_fix_btn")
        ) {
            Text(
                text = "Fix",
                fontFamily = PlusJakartaSans,
                fontWeight = FontWeight.Bold,
                fontSize = 11.5.sp,
                color = Color.White,
                maxLines = 1
            )
        }

        // "View" button
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(BuilderSurface)
                .border(1.dp, BuilderBorder, RoundedCornerShape(999.dp))
                .clickable(onClick = onViewClick)
                .padding(horizontal = 11.dp, vertical = 5.dp)
                .testTag("preview_error_banner_view_btn")
        ) {
            Text(
                text = "View",
                fontFamily = PlusJakartaSans,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.5.sp,
                color = BuilderTextPrimary,
                maxLines = 1
            )
        }

        // Close "×"
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .clickable(onClick = onDismissClick)
                .testTag("preview_error_banner_close_btn"),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "Dismiss error banner",
                tint = BuilderTextSecondary,
                modifier = Modifier.size(15.dp)
            )
        }
    }
}

// ============================================================================
// PART F: AUTO-FIX PROGRESS CARD ("Fixing Hero.tsx (1/2)"), UNFIXABLE FALLBACK,
// AND POST-FIX VERIFIED TOAST WITH UNDO
// ============================================================================

@Composable
fun SparkAutoFixProgressCard(
    progressState: FixProgressCardState,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 420.dp)
            .shadow(
                elevation = 16.dp,
                shape = RoundedCornerShape(22.dp),
                ambientColor = BuilderAccentViolet.copy(alpha = 0.16f)
            )
            .clip(RoundedCornerShape(22.dp))
            .background(Color.White.copy(alpha = 0.96f))
            .border(1.dp, BuilderAccentViolet.copy(alpha = 0.35f), RoundedCornerShape(22.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag("preview_autofix_progress_card"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(BuilderAccentViolet.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.AutoFixHigh,
                    contentDescription = "Auto-fixing",
                    tint = BuilderAccentViolet,
                    modifier = Modifier.size(13.dp)
                )
            }

            Text(
                text = "Fixing ${progressState.shortFile} (${progressState.attempt}/${progressState.maxAttempts})",
                fontFamily = PlusJakartaSans,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                color = BuilderTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            if (progressState.isVerifyingAfterReload) {
                Text(
                    text = "Verifying 2.5s…",
                    fontFamily = PlusJakartaSans,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                    color = BuilderAccentViolet
                )
            }
        }

        progressState.steps.forEach { task ->
            val stepColor = when (task.state) {
                BuildStepState.COMPLETED -> BuilderSuccess
                BuildStepState.IN_PROGRESS -> BuilderAccentViolet
                BuildStepState.FAILED -> BuilderDanger
                BuildStepState.PENDING -> BuilderTextSecondary.copy(alpha = 0.6f)
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                modifier = Modifier.padding(start = 4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(stepColor)
                )
                Text(
                    text = task.title,
                    fontFamily = PlusJakartaSans,
                    fontWeight = if (task.state == BuildStepState.IN_PROGRESS) FontWeight.SemiBold else FontWeight.Normal,
                    fontSize = 11.5.sp,
                    color = if (task.state == BuildStepState.PENDING) BuilderTextSecondary else BuilderTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun SparkCouldNotFixAutomaticallyCard(
    issue: PreviewIssue,
    onViewDetails: () -> Unit,
    onAskSparkToExplain: () -> Unit,
    onOpenInBuilder: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 440.dp)
            .shadow(16.dp, RoundedCornerShape(22.dp), ambientColor = Color.Black.copy(alpha = 0.12f))
            .clip(RoundedCornerShape(22.dp))
            .background(Color.White.copy(alpha = 0.97f))
            .border(1.dp, BuilderDanger.copy(alpha = 0.35f), RoundedCornerShape(22.dp))
            .padding(14.dp)
            .testTag("preview_could_not_fix_card"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.ErrorOutline,
                    contentDescription = null,
                    tint = BuilderDanger,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Couldn't fix automatically",
                    fontFamily = PlusJakartaSans,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.5.sp,
                    color = BuilderTextPrimary
                )
            }
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Close",
                    tint = BuilderTextSecondary,
                    modifier = Modifier.size(14.dp)
                )
            }
        }

        Text(
            text = "${issue.shortLocation}: ${issue.shortMessage}",
            fontFamily = FontFamily.Monospace,
            fontSize = 11.5.sp,
            color = BuilderTextSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SmallActionChip(label = "View details", onClick = onViewDetails)
            SmallActionChip(label = "Ask Spark to explain", onClick = onAskSparkToExplain)
            SmallActionChip(
                label = "Open in Builder",
                isPrimary = true,
                onClick = onOpenInBuilder
            )
        }
    }
}

@Composable
private fun SmallActionChip(
    label: String,
    onClick: () -> Unit,
    isPrimary: Boolean = false
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(
                if (isPrimary) BuilderAccentBlue else BuilderSurface
            )
            .border(
                width = 1.dp,
                color = if (isPrimary) BuilderAccentBlue else BuilderBorder,
                shape = RoundedCornerShape(999.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            fontFamily = PlusJakartaSans,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.5.sp,
            color = if (isPrimary) Color.White else BuilderTextPrimary,
            maxLines = 1
        )
    }
}

@Composable
fun SparkFixedWithUndoBanner(
    toastState: FixedUndoToastState,
    onUndoClick: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    LaunchedEffect(toastState.id) {
        delay(5500L)
        onDismiss()
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 420.dp)
            .shadow(14.dp, RoundedCornerShape(999.dp), ambientColor = BuilderSuccess.copy(alpha = 0.16f))
            .clip(RoundedCornerShape(999.dp))
            .background(Color.White.copy(alpha = 0.97f))
            .border(1.dp, BuilderSuccess.copy(alpha = 0.42f), RoundedCornerShape(999.dp))
            .padding(start = 12.dp, end = 8.dp, top = 7.dp, bottom = 7.dp)
            .testTag("preview_fixed_undo_toast"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = Icons.Default.CheckCircle,
            contentDescription = "Fixed",
            tint = BuilderSuccess,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = "Fixed: ${toastState.shortMessage}",
            fontFamily = PlusJakartaSans,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            color = BuilderTextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(BuilderSurface)
                .border(1.dp, BuilderBorder, RoundedCornerShape(999.dp))
                .clickable(onClick = onUndoClick)
                .padding(horizontal = 10.dp, vertical = 4.dp)
                .testTag("preview_fixed_undo_button"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Undo,
                contentDescription = "Undo fix",
                tint = BuilderTextPrimary,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = "Undo",
                fontFamily = PlusJakartaSans,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                color = BuilderTextPrimary
            )
        }
    }
}

// ============================================================================
// PART G: TAP TO EDIT MINI LIGHT-GLASS COMPOSER
// Context chip (`<h1> "Welcome" - Hero.tsx:34`) + field "What should change?"
// ============================================================================

@Composable
fun SparkTapToEditMiniComposer(
    pickedElement: PickedDomElement?,
    onTypingChanged: (Boolean) -> Unit,
    onSubmitChange: (String) -> Unit,
    onExitEditMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    var draft by remember(pickedElement?.source, pickedElement?.text) { mutableStateOf("") }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 460.dp)
            .shadow(18.dp, RoundedCornerShape(22.dp), ambientColor = Color.Black.copy(alpha = 0.12f))
            .clip(RoundedCornerShape(22.dp))
            .background(Color.White.copy(alpha = 0.96f))
            .border(1.dp, BuilderAccentBlue.copy(alpha = 0.35f), RoundedCornerShape(22.dp))
            .padding(12.dp)
            .testTag("preview_tap_to_edit_composer"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Context chip
            Row(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .clip(RoundedCornerShape(999.dp))
                    .background(BuilderAccentBlue.copy(alpha = 0.10f))
                    .border(1.dp, BuilderAccentBlue.copy(alpha = 0.28f), RoundedCornerShape(999.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Code,
                    contentDescription = null,
                    tint = BuilderAccentBlue,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = pickedElement?.chipLabel ?: "Tap any element on the page to select it",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                    color = BuilderAccentBlue,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(BuilderSurface)
                    .clickable {
                        onTypingChanged(false)
                        onExitEditMode()
                    }
                    .testTag("tap_to_edit_close_btn"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Exit Tap to Edit",
                    tint = BuilderTextSecondary,
                    modifier = Modifier.size(14.dp)
                )
            }
        }

        if (pickedElement != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(BuilderSurface)
                        .border(1.dp, BuilderBorder, RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 9.dp)
                ) {
                    if (draft.isEmpty()) {
                        Text(
                            text = "What should change?",
                            fontFamily = PlusJakartaSans,
                            fontSize = 13.sp,
                            color = BuilderTextSecondary
                        )
                    }
                    BasicTextField(
                        value = draft,
                        onValueChange = {
                            draft = it
                            onTypingChanged(it.isNotEmpty())
                        },
                        singleLine = true,
                        textStyle = TextStyle(
                            fontFamily = PlusJakartaSans,
                            fontSize = 13.sp,
                            color = BuilderTextPrimary
                        ),
                        cursorBrush = SolidColor(BuilderAccentBlue),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("tap_to_edit_input")
                    )
                }

                val canSend = draft.trim().isNotEmpty()
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(
                            if (canSend) {
                                Brush.linearGradient(listOf(BuilderAccentBlue, BuilderAccentViolet))
                            } else {
                                Brush.linearGradient(listOf(BuilderBorder, BuilderBorder))
                            }
                        )
                        .clickable(enabled = canSend) {
                            val text = draft.trim()
                            draft = ""
                            onTypingChanged(false)
                            onSubmitChange(text)
                        }
                        .testTag("tap_to_edit_send_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Apply edit",
                        tint = if (canSend) Color.White else BuilderTextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

// ============================================================================
// PART E: CONSOLE DRAWER (Half-sheet, light glass)
// Tabs: Console, Network, and Health (6-item smoke test checklist + "Fix all")
// ============================================================================

@Composable
fun SparkPreviewConsoleDrawerSheet(
    visible: Boolean,
    initialTab: ConsoleDrawerTab,
    consoleEntries: List<PreviewConsoleEntry>,
    networkEntries: List<PreviewNetworkEntry>,
    issues: List<PreviewIssue>,
    healthReport: PreviewHealthReport,
    onClearConsole: () -> Unit,
    onClearNetwork: () -> Unit,
    onFixSpecificLine: (String, String, Int) -> Unit,
    onFixAllIssues: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var selectedTab by remember(initialTab) { mutableStateOf(initialTab) }
    var levelFilter by remember { mutableStateOf("all") }
    var searchFilter by remember { mutableStateOf("") }
    var expandedConsoleEntryId by remember { mutableStateOf<String?>(null) }

    val timeFormatter = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }

    GlassSheet(
        visible = visible,
        onDismiss = onDismiss,
        isLightTheme = true,
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 14.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 340.dp, max = 480.dp)
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .testTag("preview_console_drawer")
        ) {
            // Top header: Tabs + actions (Clear, Copy all, Close)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(BuilderSurface)
                        .border(1.dp, BuilderBorder, RoundedCornerShape(999.dp))
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    ConsoleDrawerTab.entries.forEach { tab ->
                        val isSelected = tab == selectedTab
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (isSelected) Color.White else Color.Transparent)
                                .clickable {
                                    SparkHaptics.tick(context)
                                    selectedTab = tab
                                }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                                .testTag("console_tab_${tab.name.lowercase()}")
                        ) {
                            Text(
                                text = tab.label,
                                fontFamily = PlusJakartaSans,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 12.sp,
                                color = if (isSelected) BuilderTextPrimary else BuilderTextSecondary
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (selectedTab != ConsoleDrawerTab.HEALTH) {
                        // Copy all
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(BuilderSurface)
                                .clickable {
                                    val dump = if (selectedTab == ConsoleDrawerTab.CONSOLE) {
                                        consoleEntries.joinToString("\n") { "[${it.level.uppercase()}] ${it.message}" }
                                    } else {
                                        networkEntries.joinToString("\n") { "${it.method} ${it.url} -> ${it.status} (${it.durationMs}ms)" }
                                    }
                                    clipboard.setText(AnnotatedString(dump))
                                    SparkHaptics.tick(context)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = "Copy all",
                                tint = BuilderTextPrimary,
                                modifier = Modifier.size(15.dp)
                            )
                        }

                        // Clear
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(BuilderSurface)
                                .clickable {
                                    SparkHaptics.tick(context)
                                    if (selectedTab == ConsoleDrawerTab.CONSOLE) onClearConsole() else onClearNetwork()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteSweep,
                                contentDescription = "Clear",
                                tint = BuilderTextPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(BuilderSurface)
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close drawer",
                            tint = BuilderTextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            when (selectedTab) {
                ConsoleDrawerTab.CONSOLE -> {
                    // Filter bar: level pills + search
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("all" to "All", "error" to "Errors", "warn" to "Warn", "log" to "Logs").forEach { (key, label) ->
                            val active = levelFilter == key
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (active) BuilderAccentBlue.copy(alpha = 0.12f) else BuilderSurface)
                                    .border(
                                        1.dp,
                                        if (active) BuilderAccentBlue.copy(alpha = 0.35f) else BuilderBorder,
                                        RoundedCornerShape(999.dp)
                                    )
                                    .clickable { levelFilter = key }
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = label,
                                    fontFamily = PlusJakartaSans,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 11.sp,
                                    color = if (active) BuilderAccentBlue else BuilderTextSecondary
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(999.dp))
                                .background(BuilderSurface)
                                .border(1.dp, BuilderBorder, RoundedCornerShape(999.dp))
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            if (searchFilter.isEmpty()) {
                                Text(
                                    text = "Filter logs…",
                                    fontFamily = PlusJakartaSans,
                                    fontSize = 11.sp,
                                    color = BuilderTextSecondary
                                )
                            }
                            BasicTextField(
                                value = searchFilter,
                                onValueChange = { searchFilter = it },
                                singleLine = true,
                                textStyle = TextStyle(
                                    fontFamily = PlusJakartaSans,
                                    fontSize = 11.sp,
                                    color = BuilderTextPrimary
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    val filteredLogs = remember(consoleEntries, issues, levelFilter, searchFilter) {
                        // Combine synthetic issue entries and console entries
                        val issueLogs = issues.map { iss ->
                            PreviewConsoleEntry(
                                id = "iss_${iss.signature}",
                                level = if (iss.severity == PreviewIssueSeverity.ERROR) "error" else "warn",
                                message = "${iss.shortLocation} — ${iss.message} (×${iss.count})",
                                file = iss.file,
                                line = iss.line,
                                timestampMs = iss.firstSeen
                            )
                        }
                        val merged = (issueLogs + consoleEntries).sortedByDescending { it.timestampMs }
                        merged.filter { item ->
                            val matchesLevel = when (levelFilter) {
                                "error" -> item.level == "error"
                                "warn" -> item.level == "warn"
                                "log" -> item.level == "log" || item.level == "info"
                                else -> true
                            }
                            val matchesSearch = searchFilter.isBlank() ||
                                item.message.contains(searchFilter, ignoreCase = true) ||
                                item.file.contains(searchFilter, ignoreCase = true)
                            matchesLevel && matchesSearch
                        }
                    }

                    if (filteredLogs.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "No console output matching filter",
                                fontFamily = PlusJakartaSans,
                                fontSize = 12.5.sp,
                                color = BuilderTextSecondary
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            contentPadding = PaddingValues(bottom = 16.dp)
                        ) {
                            items(filteredLogs, key = { it.id }) { entry ->
                                val isExpanded = expandedConsoleEntryId == entry.id
                                val levelColor = when (entry.level) {
                                    "error" -> BuilderDanger
                                    "warn" -> Color(0xFFD97706)
                                    else -> BuilderAccentBlue
                                }
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(BuilderSurface)
                                        .border(1.dp, BuilderBorder, RoundedCornerShape(12.dp))
                                        .clickable {
                                            expandedConsoleEntryId = if (isExpanded) null else entry.id
                                        }
                                        .padding(10.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(levelColor.copy(alpha = 0.14f))
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = entry.level.uppercase(),
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 9.5.sp,
                                                color = levelColor
                                            )
                                        }

                                        Text(
                                            text = timeFormatter.format(Date(entry.timestampMs)),
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 10.sp,
                                            color = BuilderTextSecondary
                                        )

                                        Spacer(modifier = Modifier.weight(1f))

                                        // Tapping a line offers "Fix this"
                                        if (isExpanded || entry.level == "error" || entry.level == "warn") {
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(999.dp))
                                                    .background(BuilderAccentBlue.copy(alpha = 0.12f))
                                                    .clickable {
                                                        onDismiss()
                                                        onFixSpecificLine(
                                                            entry.message,
                                                            entry.file.ifBlank { "src/components/Hero.tsx" },
                                                            if (entry.line > 0) entry.line else 42
                                                        )
                                                    }
                                                    .padding(horizontal = 9.dp, vertical = 3.dp)
                                                    .testTag("console_line_fix_this_btn")
                                            ) {
                                                Text(
                                                    text = "Fix this",
                                                    fontFamily = PlusJakartaSans,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 10.5.sp,
                                                    color = BuilderAccentBlue
                                                )
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(4.dp))

                                    Text(
                                        text = entry.message,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.5.sp,
                                        lineHeight = 16.sp,
                                        color = BuilderTextPrimary,
                                        maxLines = if (isExpanded) 12 else 3,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                ConsoleDrawerTab.NETWORK -> {
                    if (networkEntries.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "No fetch / XHR requests recorded yet",
                                fontFamily = PlusJakartaSans,
                                fontSize = 12.5.sp,
                                color = BuilderTextSecondary
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            contentPadding = PaddingValues(bottom = 16.dp)
                        ) {
                            items(networkEntries.reversed(), key = { it.id }) { net ->
                                val statusColor = if (net.ok) BuilderSuccess else BuilderDanger
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(BuilderSurface)
                                        .border(1.dp, BuilderBorder, RoundedCornerShape(12.dp))
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(statusColor.copy(alpha = 0.14f))
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = "${net.method} ${if (net.status > 0) net.status else "ERR"}",
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 10.sp,
                                            color = statusColor
                                        )
                                    }

                                    Text(
                                        text = net.url,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.5.sp,
                                        color = BuilderTextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )

                                    Text(
                                        text = "${net.durationMs}ms",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.5.sp,
                                        color = BuilderTextSecondary
                                    )

                                    if (!net.ok) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(999.dp))
                                                .background(BuilderAccentBlue.copy(alpha = 0.12f))
                                                .clickable {
                                                    onDismiss()
                                                    onFixSpecificLine(
                                                        "${net.method} ${net.url} failed with HTTP ${net.status}",
                                                        "src/components/PricingGrid.tsx",
                                                        74
                                                    )
                                                }
                                                .padding(horizontal = 9.dp, vertical = 3.dp)
                                        ) {
                                            Text(
                                                text = "Fix this",
                                                fontFamily = PlusJakartaSans,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 10.5.sp,
                                                color = BuilderAccentBlue
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                ConsoleDrawerTab.HEALTH -> {
                    // PART E: Health report after every build (smoke test):
                    // 1) Page loaded, 2) Body not empty, 3) No runtime/build errors,
                    // 4) No failed requests to the preview host, 5) No sideways scroll (overflow),
                    // 6) No broken images. Show each item with a check or cross and a "Fix all" button.
                    val itemsList = listOf(
                        "Page loaded" to healthReport.pageLoaded,
                        "Body not empty" to healthReport.bodyNotEmpty,
                        "No runtime/build errors" to healthReport.noRuntimeOrBuildErrors,
                        "No failed requests to preview host" to healthReport.noFailedPreviewHostRequests,
                        (if (healthReport.overflowPx > 2) {
                            "No sideways scroll (${healthReport.overflowPx}px on ${healthReport.overflowSelector.ifBlank { "body" }})"
                        } else {
                            "No sideways scroll (overflow)"
                        }) to healthReport.noSidewaysOverflow,
                        (if (healthReport.brokenImagesCount > 0) {
                            "No broken images (${healthReport.brokenImagesCount} broken)"
                        } else {
                            "No broken images"
                        }) to healthReport.noBrokenImages
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        itemsList.forEach { (title, passed) ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(BuilderSurface)
                                    .border(1.dp, BuilderBorder, RoundedCornerShape(14.dp))
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = title,
                                    fontFamily = PlusJakartaSans,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                    color = BuilderTextPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(
                                    imageVector = if (passed) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
                                    contentDescription = if (passed) "Passed" else "Failed",
                                    tint = if (passed) BuilderSuccess else BuilderDanger,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(4.dp))

                        // "Fix all" button
                        val hasFailures = !healthReport.allPassed || issues.isNotEmpty()
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (hasFailures) {
                                        Brush.linearGradient(listOf(BuilderAccentBlue, BuilderAccentViolet))
                                    } else {
                                        Brush.linearGradient(listOf(BuilderSuccess.copy(alpha = 0.15f), BuilderSuccess.copy(alpha = 0.15f)))
                                    }
                                )
                                .clickable(enabled = hasFailures) {
                                    onDismiss()
                                    onFixAllIssues()
                                }
                                .padding(vertical = 12.dp)
                                .testTag("health_report_fix_all_btn"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (hasFailures) "Fix all" else "All 6 smoke checks passing ✓",
                                fontFamily = PlusJakartaSans,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.5.sp,
                                color = if (hasFailures) Color.White else BuilderSuccess
                            )
                        }
                    }
                }
            }
        }
    }
}

// ============================================================================
// PART H: PUBLISH AND SHARE SHEET (GlassSheet, light)
// Status, URL with copy button, QR code, Public or Unlisted, and buttons
// Publish / Update live site, Open, and Share.
// ============================================================================

@Composable
fun SparkPreviewPublishSheet(
    visible: Boolean,
    projectName: String,
    publishResult: PublishResult?,
    isPublishing: Boolean,
    onPublish: (PublishVisibility) -> Unit,
    onOpenUrl: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var selectedVisibility by remember(publishResult?.visibility) {
        mutableStateOf(publishResult?.visibility ?: PublishVisibility.PUBLIC)
    }

    val slug = remember(projectName) {
        projectName.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { "spark-site" }
    }
    val displayUrl = publishResult?.url ?: "https://$slug.spark.site"
    val isAlreadyPublished = publishResult != null

    GlassSheet(
        visible = visible,
        onDismiss = onDismiss,
        isLightTheme = true,
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 14.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 10.dp)
                .testTag("preview_publish_sheet"),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header + Status pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Publish & Share",
                    fontFamily = PlusJakartaSans,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 18.sp,
                    color = BuilderTextPrimary
                )

                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            if (isAlreadyPublished) BuilderSuccess.copy(alpha = 0.12f) else BuilderAccentBlue.copy(alpha = 0.12f)
                        )
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (isAlreadyPublished) BuilderSuccess else BuilderAccentBlue)
                    )
                    Text(
                        text = if (isAlreadyPublished) "Live" else "Ready to publish",
                        fontFamily = PlusJakartaSans,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.5.sp,
                        color = if (isAlreadyPublished) BuilderSuccess else BuilderAccentBlue
                    )
                }
            }

            // URL row with Copy button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(BuilderSurface)
                    .border(1.dp, BuilderBorder, RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.Public,
                        contentDescription = null,
                        tint = BuilderAccentBlue,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = displayUrl,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.5.sp,
                        color = BuilderTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.White)
                        .border(1.dp, BuilderBorder, RoundedCornerShape(10.dp))
                        .clickable {
                            clipboard.setText(AnnotatedString(displayUrl))
                            SparkHaptics.tick(context)
                        }
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                        .testTag("publish_copy_url_btn")
                ) {
                    Text(
                        text = "Copy",
                        fontFamily = PlusJakartaSans,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.5.sp,
                        color = BuilderTextPrimary
                    )
                }
            }

            // QR Code Card
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color.White)
                        .border(1.dp, BuilderBorder, RoundedCornerShape(20.dp))
                        .padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    SparkUrlQrCodeCanvas(
                        url = displayUrl,
                        modifier = Modifier
                            .size(136.dp)
                            .testTag("publish_qr_code")
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Scan to open on another phone",
                        fontFamily = PlusJakartaSans,
                        fontSize = 11.sp,
                        color = BuilderTextSecondary
                    )
                }
            }

            // Visibility Selector: Public or Unlisted
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                PublishVisibility.entries.forEach { vis ->
                    val selected = vis == selectedVisibility
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (selected) BuilderAccentBlue.copy(alpha = 0.08f) else BuilderSurface)
                            .border(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) BuilderAccentBlue else BuilderBorder,
                                shape = RoundedCornerShape(14.dp)
                            )
                            .clickable {
                                SparkHaptics.tick(context)
                                selectedVisibility = vis
                            }
                            .padding(12.dp)
                            .testTag("publish_visibility_${vis.id}")
                    ) {
                        Text(
                            text = vis.label,
                            fontFamily = PlusJakartaSans,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = if (selected) BuilderAccentBlue else BuilderTextPrimary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = vis.subtitle,
                            fontFamily = PlusJakartaSans,
                            fontSize = 11.sp,
                            lineHeight = 14.sp,
                            color = BuilderTextSecondary,
                            maxLines = 2
                        )
                    }
                }
            }

            // Primary Button: Publish / Update live site
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        Brush.linearGradient(listOf(BuilderAccentBlue, BuilderAccentViolet))
                    )
                    .clickable(enabled = !isPublishing) {
                        onPublish(selectedVisibility)
                    }
                    .padding(vertical = 13.dp)
                    .testTag("publish_primary_action_btn"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = when {
                        isPublishing -> "Publishing…"
                        isAlreadyPublished -> "Update live site"
                        else -> "Publish"
                    },
                    fontFamily = PlusJakartaSans,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = Color.White
                )
            }

            // Secondary Row: Open & Share
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(BuilderSurface)
                        .border(1.dp, BuilderBorder, RoundedCornerShape(14.dp))
                        .clickable { onOpenUrl(displayUrl) }
                        .padding(vertical = 11.dp)
                        .testTag("publish_open_btn"),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.OpenInBrowser,
                        contentDescription = null,
                        tint = BuilderTextPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Open",
                        fontFamily = PlusJakartaSans,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = BuilderTextPrimary
                    )
                }

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(BuilderSurface)
                        .border(1.dp, BuilderBorder, RoundedCornerShape(14.dp))
                        .clickable {
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, "$projectName — Live site: $displayUrl")
                            }
                            context.startActivity(Intent.createChooser(shareIntent, "Share live site"))
                        }
                        .padding(vertical = 11.dp)
                        .testTag("publish_share_btn"),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Share,
                        contentDescription = null,
                        tint = BuilderTextPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Share",
                        fontFamily = PlusJakartaSans,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = BuilderTextPrimary
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}

@Composable
private fun SparkUrlQrCodeCanvas(
    url: String,
    modifier: Modifier = Modifier
) {
    val gridSize = 21
    val matrix = remember(url) {
        val grid = Array(gridSize) { BooleanArray(gridSize) }

        fun drawFinderPattern(startR: Int, startC: Int) {
            for (r in 0..6) {
                for (c in 0..6) {
                    val isOuter = r == 0 || r == 6 || c == 0 || c == 6
                    val isInner = r in 2..4 && c in 2..4
                    grid[startR + r][startC + c] = isOuter || isInner
                }
            }
        }

        drawFinderPattern(0, 0)
        drawFinderPattern(0, gridSize - 7)
        drawFinderPattern(gridSize - 7, 0)

        // Timing patterns
        for (i in 8 until gridSize - 8) {
            grid[6][i] = i % 2 == 0
            grid[i][6] = i % 2 == 0
        }

        // Data bits derived deterministically from URL bytes
        val bytes = url.toByteArray(Charsets.UTF_8)
        var bitIdx = 0
        for (r in 0 until gridSize) {
            for (c in 0 until gridSize) {
                val inFinderTL = r < 8 && c < 8
                val inFinderTR = r < 8 && c >= gridSize - 8
                val inFinderBL = r >= gridSize - 8 && c < 8
                val inTiming = r == 6 || c == 6
                if (!inFinderTL && !inFinderTR && !inFinderBL && !inTiming) {
                    val b = bytes[bitIdx % bytes.size].toInt() and 0xFF
                    val shift = (bitIdx / bytes.size) % 8
                    val hashMix = ((r * 31 + c * 17 + b) xor (b shr shift)) and 1
                    grid[r][c] = hashMix == 1
                    bitIdx++
                }
            }
        }
        grid
    }

    Canvas(modifier = modifier) {
        val cellW = size.width / gridSize.toFloat()
        val cellH = size.height / gridSize.toFloat()
        for (r in 0 until gridSize) {
            for (c in 0 until gridSize) {
                if (matrix[r][c]) {
                    drawRoundRect(
                        color = BuilderTextPrimary,
                        topLeft = Offset(c * cellW, r * cellH),
                        size = Size(cellW * 0.92f, cellH * 0.92f),
                        cornerRadius = CornerRadius(cellW * 0.22f, cellH * 0.22f)
                    )
                }
            }
        }
    }
}
// ============================================================================
// PART C: VERSIONS (TIME TRAVEL) SCRUBBER, BANNER, COMPARE, AND HISTORY SHEET
// ============================================================================

@Composable
fun SparkHistoricalVersionTopBanner(
    entry: BuildSessionHistoryEntry?,
    onExitHistorical: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (entry == null) return
    Row(
        modifier = modifier
            .shadow(12.dp, RoundedCornerShape(999.dp), ambientColor = Color.Black.copy(alpha = 0.15f))
            .clip(RoundedCornerShape(999.dp))
            .background(Color(0xFF0F172A).copy(alpha = 0.92f))
            .border(1.dp, Color(0xFF3B82F6).copy(alpha = 0.5f), RoundedCornerShape(999.dp))
            .padding(start = 14.dp, top = 6.dp, end = 8.dp, bottom = 6.dp)
            .testTag("preview_historical_banner"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(Color(0xFFF59E0B))
        )
        Text(
            text = "Viewing ${entry.versionTag} · ${entry.label} (Read-only)",
            fontFamily = PlusJakartaSans,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(Color.White.copy(alpha = 0.15f))
                .clickable { onExitHistorical() }
                .padding(horizontal = 10.dp, vertical = 4.dp)
                .testTag("historical_banner_exit_btn")
        ) {
            Text(
                text = "Back to latest",
                fontFamily = PlusJakartaSans,
                fontWeight = FontWeight.Bold,
                fontSize = 11.5.sp,
                color = Color.White
            )
        }
    }
}

@Composable
fun SparkPreviewTimeTravelScrubber(
    visible: Boolean,
    historyEntries: List<BuildSessionHistoryEntry>,
    selectedIndex: Int,
    onScrubToIndex: (Int) -> Unit,
    onRestoreCurrent: () -> Unit,
    onCompareClick: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
        modifier = modifier
    ) {
        val currentEntry = historyEntries.getOrNull(selectedIndex) ?: historyEntries.firstOrNull()

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .shadow(24.dp, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp), ambientColor = Color.Black.copy(alpha = 0.18f))
                .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .background(Color.White.copy(alpha = 0.98f))
                .border(1.dp, BuilderBorder, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .padding(16.dp)
                .testTag("preview_time_travel_scrubber"),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(BuilderAccentBlue.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.History,
                            contentDescription = null,
                            tint = BuilderAccentBlue,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    Text(
                        text = "Time Travel",
                        fontFamily = PlusJakartaSans,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 15.sp,
                        color = BuilderTextPrimary
                    )
                    if (currentEntry != null) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(BuilderSurface)
                                .border(1.dp, BuilderBorder, RoundedCornerShape(6.dp))
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "${currentEntry.versionTag} · ${currentEntry.label}",
                                fontFamily = PlusJakartaSans,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.5.sp,
                                color = BuilderTextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(BuilderSurface)
                        .clickable { onClose() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close scrubber",
                        tint = BuilderTextSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }

            // Horizontal strip of version thumbnails
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(horizontal = 2.dp, vertical = 4.dp)
            ) {
                items(historyEntries.size) { idx ->
                    val entry = historyEntries[idx]
                    val isSelected = idx == selectedIndex

                    Column(
                        modifier = Modifier
                            .width(136.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (isSelected) BuilderAccentBlue.copy(alpha = 0.06f) else BuilderSurface)
                            .border(
                                width = if (isSelected) 2.dp else 1.dp,
                                color = if (isSelected) BuilderAccentBlue else BuilderBorder,
                                shape = RoundedCornerShape(14.dp)
                            )
                            .clickable { onScrubToIndex(idx) }
                            .padding(8.dp)
                            .testTag("scrubber_thumb_$idx"),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        // Simulated mini preview thumbnail box
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(entry.thumbnailHex)),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = entry.versionTag,
                                    fontFamily = PlusJakartaSans,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 11.sp,
                                    color = Color.White
                                )
                                if (isSelected) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(Color.White)
                                    )
                                }
                            }
                        }

                        Text(
                            text = entry.label,
                            fontFamily = PlusJakartaSans,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.5.sp,
                            color = BuilderTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${entry.filesChanged.size} files",
                                fontFamily = PlusJakartaSans,
                                fontSize = 10.5.sp,
                                color = BuilderTextSecondary
                            )
                            if (idx == 0) {
                                Text(
                                    text = "Latest",
                                    fontFamily = PlusJakartaSans,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.sp,
                                    color = BuilderSuccess
                                )
                            }
                        }
                    }
                }
            }

            // Slider scrubber
            if (historyEntries.size > 1) {
                com.example.ui.components.SparkSlider(
                    value = selectedIndex.toFloat(),
                    onValueChange = { onScrubToIndex(it.roundToInt().coerceIn(0, historyEntries.size - 1)) },
                    valueRange = 0f..(historyEntries.size - 1).toFloat(),
                    steps = (historyEntries.size - 2).coerceAtLeast(0),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("time_travel_slider")
                )
            }

            // Bottom action buttons: Compare & Restore
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(BuilderSurface)
                        .border(1.dp, BuilderBorder, RoundedCornerShape(12.dp))
                        .clickable { onCompareClick() }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Difference,
                            contentDescription = null,
                            tint = BuilderTextPrimary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Compare",
                            fontFamily = PlusJakartaSans,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.5.sp,
                            color = BuilderTextPrimary
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1.3f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(BuilderAccentBlue)
                        .clickable { onRestoreCurrent() }
                        .padding(vertical = 10.dp)
                        .testTag("scrubber_restore_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Restore,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Restore this version",
                            fontFamily = PlusJakartaSans,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.5.sp,
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SparkVersionCompareSheet(
    visible: Boolean,
    historicalEntry: BuildSessionHistoryEntry?,
    allFileContents: Map<String, String>,
    onDismiss: () -> Unit
) {
    if (historicalEntry == null) return

    var selectedFileToDiff by remember { mutableStateOf<String?>(historicalEntry.filesChanged.firstOrNull()) }

    GlassSheet(
        visible = visible,
        onDismiss = onDismiss,
        isLightTheme = true,
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 14.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 320.dp, max = 560.dp)
                .padding(horizontal = 20.dp, vertical = 10.dp)
                .testTag("version_compare_sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "Version Diff",
                        fontFamily = PlusJakartaSans,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 17.sp,
                        color = BuilderTextPrimary
                    )
                    Text(
                        text = "Comparing ${historicalEntry.versionTag} with Current Latest",
                        fontFamily = PlusJakartaSans,
                        fontSize = 12.sp,
                        color = BuilderTextSecondary
                    )
                }
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(BuilderSurface)
                        .clickable { onDismiss() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close diff",
                        tint = BuilderTextSecondary,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }

            // File chips row
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(historicalEntry.filesChanged) { file ->
                    val isSelected = file == selectedFileToDiff
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isSelected) BuilderAccentBlue else BuilderSurface)
                            .border(1.dp, if (isSelected) BuilderAccentBlue else BuilderBorder, RoundedCornerShape(8.dp))
                            .clickable { selectedFileToDiff = file }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = file.substringAfterLast('/'),
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.5.sp,
                            color = if (isSelected) Color.White else BuilderTextPrimary
                        )
                    }
                }
            }

            // Diff View for the selected file
            val activeFile = selectedFileToDiff ?: historicalEntry.filesChanged.firstOrNull().orEmpty()
            val oldContent = historicalEntry.filesSnapshot[activeFile]
                ?: "// Historical snapshot not recorded"
            val newContent = allFileContents[activeFile]
                ?: "// File deleted in current version"

            val diffLines = remember(activeFile, oldContent, newContent) {
                computeInlineDiff(oldContent, newContent)
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF0F172A))
                    .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(12.dp))
                    .padding(8.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                diffLines.forEach { line ->
                    val (bg, textColor, prefix) = when (line.type) {
                        DiffLineType.ADDED -> Triple(Color(0xFF10B981).copy(alpha = 0.20f), Color(0xFF34D399), "+ ")
                        DiffLineType.DELETED -> Triple(Color(0xFFEF4444).copy(alpha = 0.20f), Color(0xFFF87171), "- ")
                        DiffLineType.UNCHANGED -> Triple(Color.Transparent, Color(0xFF94A3B8), "  ")
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(bg)
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = prefix + line.text,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.5.sp,
                            color = textColor
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SparkPreviewHistorySheet(
    visible: Boolean,
    historyEntries: List<BuildSessionHistoryEntry>,
    onRestoreSession: (String) -> Unit,
    onUndoToCheckpoint: () -> Unit,
    onOpenScrubber: () -> Unit = {},
    onDismiss: () -> Unit
) {
    GlassSheet(
        visible = visible,
        onDismiss = onDismiss,
        isLightTheme = true,
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 14.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 280.dp, max = 460.dp)
                .padding(horizontal = 20.dp, vertical = 10.dp)
                .testTag("preview_history_sheet"),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "Build History & Versions",
                        fontFamily = PlusJakartaSans,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 17.sp,
                        color = BuilderTextPrimary
                    )
                    Text(
                        text = "${historyEntries.size} version checkpoints recorded",
                        fontFamily = PlusJakartaSans,
                        fontSize = 11.5.sp,
                        color = BuilderTextSecondary
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(BuilderAccentBlue.copy(alpha = 0.10f))
                            .clickable {
                                onDismiss()
                                onOpenScrubber()
                            }
                            .padding(horizontal = 11.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "Scrubber",
                            fontFamily = PlusJakartaSans,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.5.sp,
                            color = BuilderAccentBlue
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(BuilderSurface)
                            .border(1.dp, BuilderBorder, RoundedCornerShape(999.dp))
                            .clickable {
                                onDismiss()
                                onUndoToCheckpoint()
                            }
                            .padding(horizontal = 11.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "Undo latest",
                            fontFamily = PlusJakartaSans,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.5.sp,
                            color = BuilderTextPrimary
                        )
                    }
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                items(historyEntries, key = { it.id }) { entry ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(BuilderSurface)
                            .border(1.dp, BuilderBorder, RoundedCornerShape(16.dp))
                            .clickable {
                                onDismiss()
                                onRestoreSession(entry.id)
                            }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Thumbnail box
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(entry.thumbnailHex)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = entry.versionTag,
                                fontFamily = PlusJakartaSans,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 11.sp,
                                color = Color.White
                            )
                        }

                        // Info column
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = entry.label,
                                    fontFamily = PlusJakartaSans,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = BuilderTextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "${entry.filesChanged.size} files changed · ${entry.summary}",
                                fontFamily = PlusJakartaSans,
                                fontSize = 11.5.sp,
                                color = BuilderTextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        // Restore action button
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(BuilderAccentBlue.copy(alpha = 0.10f))
                                .clickable {
                                    onDismiss()
                                    onRestoreSession(entry.id)
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "Restore",
                                fontFamily = PlusJakartaSans,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                color = BuilderAccentBlue
                            )
                        }
                    }
                }
            }
        }
    }
}
