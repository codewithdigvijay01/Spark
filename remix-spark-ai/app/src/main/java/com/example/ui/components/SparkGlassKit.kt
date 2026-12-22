package com.example.ui.components

import android.os.SystemClock
import android.util.Log
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.ui.theme.LocalSparkTokens
import com.example.util.SparkHaptics
import com.example.util.UiPrefs
import com.example.util.rememberIsReduceMotion
import kotlin.math.roundToInt

/**
 * Spark AI — iOS-Inspired Pure Light & Liquid-Glass Design Tokens.
 */
object SparkTokens {
    // Pure Light Tokens
    val PureWhite = Color(0xFFFFFFFF)
    val SecondaryBg = Color(0xFFF5F5F7)
    val TertiaryBg = Color(0xFFEBEBF0)
    val PrimaryText = Color(0xFF111111)
    val SecondaryText = Color(0xFF737780)
    val MutedText = Color(0xFF98989F)
    val BorderLight = Color(0xFFE5E5EA)

    // Dark Tokens
    val DarkBg = Color(0xFF000000)
    val DarkSecondaryBg = Color(0xFF1C1C1E)
    val DarkElevatedBg = Color(0xFF2C2C2E)
    val DarkPrimaryText = Color(0xFFF5F5F7)
    val DarkSecondaryText = Color(0xFF8E8E93)
    val DarkBorder = Color(0xFF2C2C2E)

    // Spark Blue — "On / Selected" Accent (never green)
    val SparkBlueLight = Color(0xFF007AFF)
    val SparkBlueDark = Color(0xFF0A84FF)
    val SparkBlueSoftFillLight = Color(0x14007AFF)
    val SparkBlueSoftFillDark = Color(0x240A84FF)

    // Destructive
    val DangerRed = Color(0xFFFF3B30)

    @Composable
    fun accentFill(): Color {
        val isDark = LocalSparkTokens.current.isDark
        val accent = com.example.ui.theme.LocalSparkAccent.current
        val animated by animateColorAsState(
            targetValue = accent.fillColor(isDark),
            animationSpec = tween(220),
            label = "spark_accent_fill"
        )
        return animated
    }

    @Composable
    fun accentOnFill(): Color {
        val isDark = LocalSparkTokens.current.isDark
        return com.example.ui.theme.LocalSparkAccent.current.onFillColor(isDark)
    }

    @Composable
    fun sparkBlue(): Color = accentFill()

    @Composable
    fun primaryBg(): Color = if (LocalSparkTokens.current.isDark) DarkBg else PureWhite

    @Composable
    fun secondaryBg(): Color = if (LocalSparkTokens.current.isDark) DarkSecondaryBg else SecondaryBg

    @Composable
    fun primaryText(): Color = if (LocalSparkTokens.current.isDark) DarkPrimaryText else PrimaryText

    @Composable
    fun secondaryText(): Color = if (LocalSparkTokens.current.isDark) DarkSecondaryText else SecondaryText

    @Composable
    fun border(): Color = if (LocalSparkTokens.current.isDark) DarkBorder else BorderLight
}

/**
 * Debug-only tap tracer to verify tap reliability across all interactive controls.
 */
object SparkTapTracer {
    private const val TAG = "SparkTapTracer"

    fun trace(tag: String, label: String? = null) {
        if (BuildConfig.DEBUG) {
            val detail = if (!label.isNullOrBlank()) "$tag ($label)" else tag
            Log.d(TAG, "TAP -> $detail @ ${SystemClock.uptimeMillis()}ms")
        }
    }
}

/**
 * Composable helper that reads whether unified `Glass mode` is currently active.
 */
@Composable
fun rememberSparkGlassMode(): Boolean {
    val uiPrefs by UiPrefs.stateFlow.collectAsState()
    return uiPrefs.glassMode || uiPrefs.translucentBackground || uiPrefs.glassBlur
}

/**
 * Universal iOS-grade clickable modifier with:
 * - Guaranteed 48dp × 48dp minimum touch target (when [enforceMinTouchTarget] is true)
 * - Smooth spring press scale (`0.96f` by default, disabled under Reduce Motion)
 * - Optional haptic tick
 * - Built-in debounce (`350ms` default) to prevent accidental double-triggers
 * - Full TalkBack semantics & debug tap tracing
 */
fun Modifier.sparkClickable(
    enabled: Boolean = true,
    pressedScale: Float = 0.96f,
    debounceMs: Long = 300L,
    enforceMinTouchTarget: Boolean = true,
    haptic: Boolean = true,
    role: Role = Role.Button,
    contentDescription: String? = null,
    traceTag: String = "spark_control",
    onClick: () -> Unit
): Modifier = composed {
    val context = LocalContext.current
    val view = LocalView.current
    val reduceMotion = rememberIsReduceMotion()
    var isPressed by remember { mutableStateOf(false) }
    var lastTapTime by remember { mutableLongStateOf(0L) }

    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled && !reduceMotion) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = 0.78f,
            stiffness = 500f
        ),
        label = "sparkClickableScale"
    )

    val triggerClick = {
        val now = SystemClock.elapsedRealtime()
        if (enabled && (debounceMs <= 0L || now - lastTapTime >= debounceMs)) {
            lastTapTime = now
            SparkTapTracer.trace(traceTag, contentDescription)
            if (haptic) {
                SparkHaptics.tick(context)
            }
            onClick()
        }
    }

    this
        .then(
            if (enforceMinTouchTarget) {
                Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            } else {
                Modifier
            }
        )
        .semantics(mergeDescendants = true) {
            this.role = role
            if (!contentDescription.isNullOrBlank()) {
                this.contentDescription = contentDescription
            }
            if (enabled) {
                this.onClick(label = contentDescription) {
                    triggerClick()
                    true
                }
            }
        }
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
            alpha = if (enabled) 1f else 0.45f
        }
        .pointerInput(enabled, onClick, debounceMs, haptic) {
            if (!enabled) return@pointerInput
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                isPressed = true
                val up = waitForUpOrCancellation()
                isPressed = false
                if (up != null) {
                    triggerClick()
                }
            }
        }
}

/**
 * Shared surface modifier that renders:
 * - Flat Pure Light (`#F5F5F7` or `#FFFFFF`) + `1.dp` `#E5E5EA` border when `Glass mode` is OFF.
 * - Translucent iOS 27 Liquid Glass surface (translucent fill + top inner specular highlight + `1.dp` gradient rim + soft shadow) when `Glass mode` is ON.
 */
fun Modifier.sparkGlassSurface(
    shape: Shape = RoundedCornerShape(16.dp),
    elevated: Boolean = false,
    selected: Boolean = false,
    cornerRadiusDp: Dp = 16.dp
): Modifier = composed {
    val isDark = LocalSparkTokens.current.isDark
    val glassMode = rememberSparkGlassMode()
    val reduceMotion = rememberIsReduceMotion()
    val accent = com.example.ui.theme.LocalSparkAccent.current
    val sparkBlue by animateColorAsState(
        targetValue = accent.fillColor(isDark),
        animationSpec = tween(220),
        label = "glass_surface_accent"
    )

    val flatFill = when {
        selected -> accent.softFill(isDark)
        elevated -> if (isDark) SparkTokens.DarkElevatedBg else SparkTokens.PureWhite
        else -> if (isDark) SparkTokens.DarkSecondaryBg else SparkTokens.SecondaryBg
    }

    val glassFill = when {
        selected -> sparkBlue.copy(alpha = if (isDark) 0.24f else 0.14f)
        elevated -> if (isDark) Color(0xB82C2C2E) else Color(0xCCFFFFFF)
        else -> if (isDark) Color(0xA31C1C1E) else Color(0xA8FFFFFF)
    }

    val borderColor = when {
        selected -> sparkBlue
        isDark -> SparkTokens.DarkBorder
        else -> SparkTokens.BorderLight
    }

    val shadowElevation = when {
        !glassMode && !elevated -> 0.dp
        reduceMotion -> 1.dp
        elevated -> 6.dp
        else -> 3.dp
    }

    this
        .then(
            if (shadowElevation > 0.dp) {
                Modifier.shadow(
                    elevation = shadowElevation,
                    shape = shape,
                    ambientColor = Color.Black.copy(alpha = if (isDark) 0.35f else 0.08f),
                    spotColor = Color.Black.copy(alpha = if (isDark) 0.45f else 0.10f)
                )
            } else {
                Modifier
            }
        )
        .clip(shape)
        .background(if (glassMode) glassFill else flatFill, shape)
        .then(
            if (glassMode) {
                Modifier.drawWithCache {
                    val radiusPx = cornerRadiusDp.toPx()
                    val rimBrush = Brush.linearGradient(
                        colors = if (selected) {
                            listOf(
                                sparkBlue.copy(alpha = 0.9f),
                                sparkBlue.copy(alpha = 0.45f)
                            )
                        } else if (isDark) {
                            listOf(
                                Color.White.copy(alpha = 0.28f),
                                Color.White.copy(alpha = 0.06f)
                            )
                        } else {
                            listOf(
                                Color.White.copy(alpha = 0.85f),
                                Color(0xFFD1D1D6).copy(alpha = 0.55f)
                            )
                        },
                        start = Offset.Zero,
                        end = Offset(size.width, size.height)
                    )
                    val topHighlightBrush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = if (isDark) 0.16f else 0.55f),
                            Color.Transparent
                        ),
                        startY = 0f,
                        endY = (size.height * 0.42f).coerceAtLeast(1f)
                    )
                    onDrawWithContent {
                        drawRoundRect(
                            brush = topHighlightBrush,
                            cornerRadius = CornerRadius(radiusPx, radiusPx)
                        )
                        drawContent()
                        drawRoundRect(
                            brush = rimBrush,
                            cornerRadius = CornerRadius(radiusPx, radiusPx),
                            style = Stroke(width = if (selected) 1.6.dp.toPx() else 1.dp.toPx())
                        )
                    }
                }
            } else {
                Modifier.border(
                    width = if (selected) 1.5.dp else 1.dp,
                    color = borderColor,
                    shape = shape
                )
            }
        )
}

/**
 * 1. SparkIconButton — 36dp or 40dp visual circle, 48dp minimum touch target,
 * 20dp centered icon, flat `#F5F5F7` (`1dp` `#E5E5EA` border) or glass circle.
 */
@Composable
fun SparkIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    visualSize: Dp = 38.dp,
    iconSize: Dp = 20.dp,
    enabled: Boolean = true,
    selected: Boolean = false,
    elevated: Boolean = false,
    tint: Color? = null,
    testTag: String? = null
) {
    val resolvedTint = tint ?: when {
        selected -> SparkTokens.sparkBlue()
        else -> SparkTokens.primaryText()
    }

    Box(
        modifier = modifier
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .sparkClickable(
                enabled = enabled,
                pressedScale = 0.94f,
                enforceMinTouchTarget = true,
                role = Role.Button,
                contentDescription = contentDescription,
                traceTag = testTag ?: "SparkIconButton",
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(visualSize)
                .sparkGlassSurface(
                    shape = CircleShape,
                    elevated = elevated,
                    selected = selected,
                    cornerRadiusDp = visualSize / 2
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = resolvedTint,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

enum class SparkPillStyle {
    Primary,
    Secondary,
    Selected,
    Outline
}

/**
 * 2. SparkPillButton — 36–40dp height capsule, `14dp` horizontal padding, `6dp` icon-text gap,
 * `14sp` Medium/SemiBold label, minimum `48dp` touch height.
 */
@Composable
fun SparkPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    trailingIcon: ImageVector? = null,
    style: SparkPillStyle = SparkPillStyle.Secondary,
    isPrimary: Boolean? = null,
    selected: Boolean = style == SparkPillStyle.Selected,
    enabled: Boolean = true,
    visualHeight: Dp = 38.dp,
    contentDescription: String = text,
    testTag: String? = null
) {
    val isDark = LocalSparkTokens.current.isDark
    val sparkBlue = SparkTokens.sparkBlue()
    val accentOnFill = SparkTokens.accentOnFill()
    val resolvedStyle = when (isPrimary) {
        true -> SparkPillStyle.Primary
        false -> SparkPillStyle.Secondary
        null -> style
    }
    val effectiveStyle = if (selected && resolvedStyle == SparkPillStyle.Secondary) SparkPillStyle.Selected else resolvedStyle

    val containerBg = when (effectiveStyle) {
        SparkPillStyle.Primary, SparkPillStyle.Selected -> sparkBlue
        SparkPillStyle.Secondary -> if (isDark) SparkTokens.DarkSecondaryBg else SparkTokens.SecondaryBg
        SparkPillStyle.Outline -> if (isDark) SparkTokens.DarkBg else SparkTokens.PureWhite
    }

    val contentColor = when (effectiveStyle) {
        SparkPillStyle.Primary, SparkPillStyle.Selected -> accentOnFill
        SparkPillStyle.Secondary -> SparkTokens.primaryText()
        SparkPillStyle.Outline -> SparkTokens.primaryText()
    }

    val borderColor = when (effectiveStyle) {
        SparkPillStyle.Primary -> Color.Transparent
        SparkPillStyle.Selected -> sparkBlue
        SparkPillStyle.Secondary -> SparkTokens.border()
        SparkPillStyle.Outline -> SparkTokens.border()
    }

    val useGlass = rememberSparkGlassMode() &&
        (effectiveStyle == SparkPillStyle.Secondary || effectiveStyle == SparkPillStyle.Outline)

    Box(
        modifier = modifier
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .sparkClickable(
                enabled = enabled,
                pressedScale = 0.96f,
                enforceMinTouchTarget = true,
                role = Role.Button,
                contentDescription = contentDescription,
                traceTag = testTag ?: "SparkPillButton:$text",
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .height(visualHeight)
                .then(
                    if (useGlass) {
                        Modifier.sparkGlassSurface(
                            shape = CircleShape,
                            elevated = effectiveStyle == SparkPillStyle.Outline,
                            selected = selected,
                            cornerRadiusDp = visualHeight / 2
                        )
                    } else {
                        Modifier
                            .clip(CircleShape)
                            .background(containerBg, CircleShape)
                            .then(
                                if (borderColor != Color.Transparent) {
                                    Modifier.border(1.dp, borderColor, CircleShape)
                                } else {
                                    Modifier
                                }
                            )
                    }
                )
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = text,
                color = contentColor,
                fontSize = 14.sp,
                fontWeight = if (effectiveStyle == SparkPillStyle.Primary || effectiveStyle == SparkPillStyle.Selected) {
                    FontWeight.SemiBold
                } else {
                    FontWeight.Medium
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (trailingIcon != null) {
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                    imageVector = trailingIcon,
                    contentDescription = null,
                    tint = contentColor.copy(alpha = 0.85f),
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}

/**
 * 3. SparkBackButton — 40dp circle (`‹`) or 36dp capsule (`‹ Back`), 48dp touch target.
 */
@Composable
fun SparkBackButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    contentDescription: String = "Back",
    testTag: String = "spark_back_button"
) {
    if (label.isNullOrBlank()) {
        SparkIconButton(
            icon = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
            contentDescription = contentDescription,
            onClick = onClick,
            modifier = modifier,
            visualSize = 40.dp,
            iconSize = 24.dp,
            testTag = testTag
        )
    } else {
        SparkPillButton(
            text = label,
            leadingIcon = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
            onClick = onClick,
            modifier = modifier,
            style = SparkPillStyle.Secondary,
            visualHeight = 36.dp,
            contentDescription = contentDescription,
            testTag = testTag
        )
    }
}

/**
 * 4. SparkCloseButton — 36dp or 40dp circle (`✕`) for sheets/modals/overlays, 48dp touch target.
 */
@Composable
fun SparkCloseButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    visualSize: Dp = 36.dp,
    contentDescription: String = "Close",
    testTag: String = "spark_close_button"
) {
    SparkIconButton(
        icon = Icons.Rounded.Close,
        contentDescription = contentDescription,
        onClick = onClick,
        modifier = modifier,
        visualSize = visualSize,
        iconSize = 18.dp,
        testTag = testTag
    )
}

/**
 * 5. SparkSearchField — 42dp height capsule (`CircleShape`), leading search icon (`#737780`),
 * placeholder (`#737780`), `#111111` text, animated clear `✕` button when non-empty,
 * subtle focus ring (`1.5dp`), `ImeAction.Search`, keyboard dismiss on search.
 */
@Composable
fun SparkSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "Search…",
    onClear: (() -> Unit)? = null,
    onSearch: ((String) -> Unit)? = null,
    testTag: String = "spark_search_field"
) {
    val isDark = LocalSparkTokens.current.isDark
    val glassMode = rememberSparkGlassMode()
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    var isFocused by remember { mutableStateOf(false) }

    val primaryText = SparkTokens.primaryText()
    val secondaryText = SparkTokens.secondaryText()
    val focusBorderColor by animateColorAsState(
        targetValue = when {
            isFocused -> if (isDark) SparkTokens.PureWhite else SparkTokens.PrimaryText
            else -> SparkTokens.border()
        },
        animationSpec = tween(150),
        label = "searchFocusBorder"
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(42.dp)
            .testTag(testTag)
            .then(
                if (glassMode && !isFocused) {
                    Modifier.sparkGlassSurface(
                        shape = CircleShape,
                        elevated = false,
                        selected = false,
                        cornerRadiusDp = 21.dp
                    )
                } else {
                    Modifier
                        .clip(CircleShape)
                        .background(SparkTokens.secondaryBg(), CircleShape)
                        .border(
                            width = if (isFocused) 1.5.dp else 1.dp,
                            color = focusBorderColor,
                            shape = CircleShape
                        )
                }
            )
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = secondaryText,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart
        ) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    color = secondaryText,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(
                    color = primaryText,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Normal
                ),
                cursorBrush = SolidColor(SparkTokens.sparkBlue()),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        onSearch?.invoke(value)
                        keyboardController?.hide()
                        focusManager.clearFocus()
                    }
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { isFocused = it.isFocused }
            )
        }
        AnimatedVisibility(
            visible = value.isNotEmpty(),
            enter = fadeIn(tween(120)) + scaleIn(tween(120), initialScale = 0.8f),
            exit = fadeOut(tween(100)) + scaleOut(tween(100), targetScale = 0.8f)
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .sparkClickable(
                        enforceMinTouchTarget = false,
                        pressedScale = 0.9f,
                        debounceMs = 150L,
                        contentDescription = "Clear search",
                        traceTag = "${testTag}_clear",
                        onClick = {
                            onValueChange("")
                            onClear?.invoke()
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(secondaryText.copy(alpha = 0.22f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = null,
                        tint = primaryText,
                        modifier = Modifier.size(12.dp)
                    )
                }
            }
        }
    }
}

data class SparkToolbarAction(
    val icon: ImageVector,
    val contentDescription: String,
    val onClick: () -> Unit,
    val selected: Boolean = false,
    val testTag: String? = null
)

/**
 * 6. SparkToolbarGroup — shared pill container (`40dp` height, `CircleShape`) grouping 2–3 icon actions
 * with subtle `1dp` vertical dividers (`#E5E5EA` or `#FFFFFF40`), each action >= 44–48dp hit target.
 */
@Composable
fun SparkToolbarGroup(
    actions: List<SparkToolbarAction>,
    modifier: Modifier = Modifier
) {
    if (actions.isEmpty()) return
    val isDark = LocalSparkTokens.current.isDark
    val glassMode = rememberSparkGlassMode()
    val dividerColor = if (glassMode) {
        if (isDark) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.08f)
    } else {
        SparkTokens.border()
    }

    Row(
        modifier = modifier
            .height(40.dp)
            .sparkGlassSurface(
                shape = CircleShape,
                elevated = false,
                selected = false,
                cornerRadiusDp = 20.dp
            )
            .padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        actions.forEachIndexed { index, action ->
            Box(
                modifier = Modifier
                    .then(if (action.testTag != null) Modifier.testTag(action.testTag) else Modifier)
                    .defaultMinSize(minWidth = 44.dp, minHeight = 40.dp)
                    .sparkClickable(
                        enforceMinTouchTarget = false,
                        pressedScale = 0.92f,
                        contentDescription = action.contentDescription,
                        traceTag = action.testTag ?: "ToolbarAction_${action.contentDescription}",
                        onClick = action.onClick
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = action.icon,
                    contentDescription = null,
                    tint = if (action.selected) SparkTokens.sparkBlue() else SparkTokens.primaryText(),
                    modifier = Modifier.size(20.dp)
                )
            }
            if (index < actions.lastIndex) {
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(18.dp)
                        .background(dividerColor)
                )
            }
        }
    }
}

/**
 * 7. SparkSwitch — iOS 27 Liquid-Glass Toggle
 * - Track: 52dp × 30dp, full-pill (15dp radius), 2dp inner padding.
 * - Track color OFF: `#E5E5EA` (Light) / `#39393D` (Dark); translucent `#78788029` when Glass mode ON.
 * - Track color ON: Spark Blue (`#007AFF` Light / `#0A84FF` Dark) — never green.
 * - Thumb (`Glass mode` OFF, idle): 26dp × 26dp pure `#FFFFFF` pill with soft drop shadow.
 * - Thumb (`Glass mode` ON or while pressed/dragged): morphs smoothly into a translucent liquid-glass
 *   pill (34dp × 26dp when pressed/dragged, 28dp × 26dp at rest in Glass mode) with 42% white fill,
 *   1.2dp bright specular rim (`#FFFFFFB8` top-left -> `#FFFFFF33` bottom-right), inner highlight arc,
 *   and subtle tint bleed from the underlying track.
 */
@Composable
fun SparkSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentDescription: String? = null,
    testTag: String? = null
) {
    val isDark = LocalSparkTokens.current.isDark
    val glassMode = rememberSparkGlassMode()
    val reduceMotion = rememberIsReduceMotion()
    val context = LocalContext.current
    val view = LocalView.current
    val haptic = LocalHapticFeedback.current

    var isPressed by remember { mutableStateOf(false) }
    var dragFraction by remember(checked) { mutableFloatStateOf(if (checked) 1f else 0f) }
    var isDragging by remember { mutableStateOf(false) }

    val sparkBlue = SparkTokens.sparkBlue()
    val offTrackColor = when {
        glassMode && isDark -> Color(0x5239393D)
        glassMode -> Color(0x3D787880)
        isDark -> Color(0xFF39393D)
        else -> Color(0xFFE5E5EA)
    }

    val progress by animateFloatAsState(
        targetValue = if (isDragging) dragFraction else if (checked) 1f else 0f,
        animationSpec = if (reduceMotion) {
            tween(durationMillis = 0)
        } else {
            spring(stiffness = 500f, dampingRatio = 0.78f)
        },
        label = "sparkSwitchProgress"
    )

    val trackColor by animateColorAsState(
        targetValue = if (progress >= 0.5f) sparkBlue else offTrackColor,
        animationSpec = tween(durationMillis = if (reduceMotion) 0 else 160),
        label = "sparkSwitchTrackColor"
    )

    val isLiquidThumb = glassMode || isPressed || isDragging
    val thumbWidthDp by animateDpAsState(
        targetValue = when {
            (isPressed || isDragging) && !reduceMotion -> 36.dp // ~1.4x wide stretch on press/drag
            glassMode -> 28.dp
            else -> 26.dp
        },
        animationSpec = spring(stiffness = 500f, dampingRatio = 0.78f),
        label = "sparkSwitchThumbWidth"
    )
    val thumbScaleY by animateFloatAsState(
        targetValue = if ((isPressed || isDragging) && !reduceMotion) 1.15f else 1f,
        animationSpec = spring(stiffness = 500f, dampingRatio = 0.78f),
        label = "sparkSwitchThumbScaleY"
    )

    val liquidAlpha by animateFloatAsState(
        targetValue = if (isLiquidThumb) 1f else 0f,
        animationSpec = tween(durationMillis = if (reduceMotion) 0 else 150),
        label = "sparkSwitchLiquidAlpha"
    )

    val toggleAction = { newValue: Boolean ->
        if (enabled && onCheckedChange != null && newValue != checked) {
            SparkTapTracer.trace(testTag ?: "SparkSwitch", "$contentDescription -> $newValue")
            try {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            } catch (_: Exception) {
                SparkHaptics.tick(context)
            }
            onCheckedChange(newValue)
        }
    }

    Box(
        modifier = modifier
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .defaultMinSize(minWidth = 52.dp, minHeight = 48.dp)
            .semantics(mergeDescendants = true) {
                role = Role.Switch
                stateDescription = if (checked) "On" else "Off"
                if (!contentDescription.isNullOrBlank()) {
                    this.contentDescription = contentDescription
                }
                if (enabled && onCheckedChange != null) {
                    onClick(label = contentDescription) {
                        toggleAction(!checked)
                        true
                    }
                }
            }
            .graphicsLayer {
                alpha = if (enabled) 1f else 0.4f
            }
            .pointerInput(enabled, checked, onCheckedChange) {
                if (!enabled || onCheckedChange == null) return@pointerInput
                detectTapGestures(
                    onPress = {
                        isPressed = true
                        try {
                            awaitRelease()
                        } finally {
                            isPressed = false
                        }
                    },
                    onTap = {
                        toggleAction(!checked)
                    }
                )
            }
            .pointerInput(enabled, checked, onCheckedChange) {
                if (!enabled || onCheckedChange == null) return@pointerInput
                var accumulatedDrag = 0f
                detectHorizontalDragGestures(
                    onDragStart = {
                        isDragging = true
                        isPressed = true
                        dragFraction = if (checked) 1f else 0f
                        accumulatedDrag = 0f
                    },
                    onDragEnd = {
                        val targetState = dragFraction >= 0.5f
                        isDragging = false
                        isPressed = false
                        if (targetState != checked) {
                            toggleAction(targetState)
                        } else {
                            dragFraction = if (checked) 1f else 0f
                        }
                    },
                    onDragCancel = {
                        isDragging = false
                        isPressed = false
                        dragFraction = if (checked) 1f else 0f
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        val trackTravelPx = 22.dp.toPx().coerceAtLeast(1f)
                        accumulatedDrag += dragAmount / trackTravelPx
                        val base = if (checked) 1f else 0f
                        dragFraction = (base + accumulatedDrag).coerceIn(0f, 1f)
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        val trackWidth = 52.dp
        val trackHeight = 30.dp
        val innerPadding = 2.dp
        val thumbHeight = 26.dp
        val maxThumbOffset = trackWidth - (innerPadding * 2) - thumbWidthDp

        // Track
        Box(
            modifier = Modifier
                .size(width = trackWidth, height = trackHeight)
                .clip(CircleShape)
                .background(trackColor, CircleShape)
                .drawWithCache {
                    val radiusPx = size.height / 2f
                    val innerHighlight = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = if (glassMode || progress > 0.5f) 0.25f else 0.08f),
                            Color.Transparent
                        ),
                        startY = 0f,
                        endY = size.height * 0.5f
                    )
                    val trackRim = Brush.verticalGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.06f),
                            Color.White.copy(alpha = 0.18f)
                        )
                    )
                    onDrawWithContent {
                        drawContent()
                        drawRoundRect(
                            brush = innerHighlight,
                            cornerRadius = CornerRadius(radiusPx, radiusPx)
                        )
                        drawRoundRect(
                            brush = trackRim,
                            cornerRadius = CornerRadius(radiusPx, radiusPx),
                            style = Stroke(width = 1.dp.toPx())
                        )
                    }
                }
                .padding(innerPadding),
            contentAlignment = Alignment.CenterStart
        ) {
            // Thumb
            val xOffsetDp = maxThumbOffset * progress.coerceIn(0f, 1f)
            val isBlackInDarkState = androidx.compose.runtime.rememberUpdatedState(
                isDark &&
                    com.example.ui.theme.LocalSparkAccent.current == com.example.ui.theme.SparkAccent.BLACK &&
                    progress >= 0.5f
            )
            Box(
                modifier = Modifier
                    .offset(x = xOffsetDp)
                    .graphicsLayer {
                        scaleY = thumbScaleY
                    }
                    .size(width = thumbWidthDp, height = thumbHeight)
                    .shadow(
                        elevation = if (isPressed) 4.dp else 2.dp,
                        shape = CircleShape,
                        ambientColor = Color.Black.copy(alpha = 0.18f),
                        spotColor = Color.Black.copy(alpha = 0.22f)
                    )
                    .clip(CircleShape)
                    .drawWithCache {
                        val r = size.height / 2f
                        // Crisp white fill blended with translucent liquid-glass fill
                        val solidAlpha = (1f - (liquidAlpha * 0.56f)).coerceIn(0.42f, 1f)
                        val tintBleed = if (progress >= 0.5f) {
                            sparkBlue.copy(alpha = 0.16f * liquidAlpha)
                        } else {
                            Color(0xFF737780).copy(alpha = 0.12f * liquidAlpha)
                        }
                        val specularRim = Brush.linearGradient(
                            colors = listOf(
                                Color(0xB8FFFFFF),
                                Color(0x66FFFFFF),
                                Color(0x33FFFFFF)
                            ),
                            start = Offset.Zero,
                            end = Offset(size.width, size.height)
                        )
                        val innerArcBrush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.72f * liquidAlpha),
                                Color.Transparent
                            ),
                            startY = 0f,
                            endY = size.height * 0.55f
                        )
                        onDrawBehind {
                            val thumbBaseColor = if (isBlackInDarkState.value) Color(0xFF0B0B0F) else Color.White
                            // Underlying tint refraction bleed when in liquid state
                            if (liquidAlpha > 0.01f) {
                                drawRoundRect(
                                    color = tintBleed,
                                    cornerRadius = CornerRadius(r, r)
                                )
                            }
                            // Base thumb body
                            drawRoundRect(
                                color = thumbBaseColor.copy(alpha = solidAlpha),
                                cornerRadius = CornerRadius(r, r)
                            )
                            // Top inner refraction highlight arc
                            if (liquidAlpha > 0.01f) {
                                drawRoundRect(
                                    brush = innerArcBrush,
                                    topLeft = Offset(1.5.dp.toPx(), 1.dp.toPx()),
                                    size = Size(
                                        (size.width - 3.dp.toPx()).coerceAtLeast(1f),
                                        (size.height * 0.48f).coerceAtLeast(1f)
                                    ),
                                    cornerRadius = CornerRadius(r, r)
                                )
                                // 1.2dp bright specular rim
                                drawRoundRect(
                                    brush = specularRim,
                                    cornerRadius = CornerRadius(r, r),
                                    style = Stroke(width = 1.2.dp.toPx())
                                )
                            }
                        }
                    }
            )
        }
    }
}

/**
 * 8. SparkSlider — iOS 27 Liquid-Glass Slider
 * - Track: 6dp height (`8dp` while dragging), rounded ends (`3dp`),
 *   active side = Spark Blue `#007AFF` / `#0A84FF`, inactive side = `#E5E5EA` / `#39393D`.
 * - Thumb: 24dp circle (`Glass mode` OFF) or `28×22dp` liquid-glass pill (`Glass mode` ON or while dragging)
 *   with specular rim and `1.12x` press/drag scale.
 * - Optional discrete steps with subtle haptic ticks on step change.
 */
@Composable
fun SparkSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null,
    contentDescription: String? = null,
    testTag: String? = null
) {
    val isDark = LocalSparkTokens.current.isDark
    val glassMode = rememberSparkGlassMode()
    val reduceMotion = rememberIsReduceMotion()
    val haptic = LocalHapticFeedback.current
    val sparkBlue = SparkTokens.sparkBlue()
    val inactiveTrackColor = if (isDark) Color(0xFF39393D) else Color(0xFFE5E5EA)

    var trackWidthPx by remember { mutableIntStateOf(1) }
    var isDragging by remember { mutableStateOf(false) }
    var lastStepIndex by remember { mutableIntStateOf(-1) }

    val rangeSpan = (valueRange.endInclusive - valueRange.start).takeIf { it > 0f } ?: 1f
    val normalized = ((value - valueRange.start) / rangeSpan).coerceIn(0f, 1f)

    val trackHeightDp by animateDpAsState(
        targetValue = if (isDragging && !reduceMotion) 8.dp else 6.dp,
        animationSpec = spring(stiffness = 500f, dampingRatio = 0.78f),
        label = "sliderTrackHeight"
    )

    val thumbScale by animateFloatAsState(
        targetValue = if (isDragging && !reduceMotion) 1.12f else 1f,
        animationSpec = spring(stiffness = 500f, dampingRatio = 0.78f),
        label = "sliderThumbScale"
    )

    val isLiquidThumb = glassMode || isDragging
    val thumbWidthDp by animateDpAsState(
        targetValue = when {
            isDragging && !reduceMotion -> 33.6.dp // 24dp * 1.4x wide capsule stretch on drag
            glassMode -> 28.dp
            else -> 24.dp
        },
        animationSpec = spring(stiffness = 500f, dampingRatio = 0.78f),
        label = "sliderThumbWidth"
    )
    val thumbHeightDp by animateDpAsState(
        targetValue = when {
            isDragging && !reduceMotion -> 27.6.dp // 24dp * 1.15x tall capsule stretch on drag
            glassMode -> 22.dp
            else -> 24.dp
        },
        animationSpec = spring(stiffness = 500f, dampingRatio = 0.78f),
        label = "sliderThumbHeight"
    )

    val snapAndEmit = { rawFraction: Float ->
        val clamped = rawFraction.coerceIn(0f, 1f)
        val snappedFraction = if (steps > 0) {
            val totalIntervals = steps + 1
            val idx = (clamped * totalIntervals).roundToInt()
            if (idx != lastStepIndex && lastStepIndex != -1) {
                try {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                } catch (_: Exception) {}
            }
            lastStepIndex = idx
            idx.toFloat() / totalIntervals.toFloat()
        } else {
            clamped
        }
        val mapped = valueRange.start + snappedFraction * rangeSpan
        onValueChange(mapped)
    }

    BoxWithConstraints(
        modifier = modifier
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .fillMaxWidth()
            .height(48.dp)
            .semantics {
                if (!contentDescription.isNullOrBlank()) {
                    this.contentDescription = contentDescription
                }
            }
            .onSizeChanged { trackWidthPx = it.width.coerceAtLeast(1) }
            .pointerInput(enabled, valueRange, steps) {
                if (!enabled) return@pointerInput
                detectTapGestures(
                    onPress = { offset ->
                        isDragging = true
                        snapAndEmit(offset.x / trackWidthPx.toFloat())
                        try {
                            awaitRelease()
                        } finally {
                            isDragging = false
                            onValueChangeFinished?.invoke()
                        }
                    }
                )
            }
            .pointerInput(enabled, valueRange, steps) {
                if (!enabled) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = { startOffset ->
                        isDragging = true
                        snapAndEmit(startOffset.x / trackWidthPx.toFloat())
                    },
                    onDragEnd = {
                        isDragging = false
                        onValueChangeFinished?.invoke()
                    },
                    onDragCancel = {
                        isDragging = false
                        onValueChangeFinished?.invoke()
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        snapAndEmit(change.position.x / trackWidthPx.toFloat())
                    }
                )
            },
        contentAlignment = Alignment.CenterStart
    ) {
        val availableThumbTravel = (maxWidth - thumbWidthDp).coerceAtLeast(0.dp)
        val thumbOffsetX = availableThumbTravel * normalized

        // Track Canvas
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(trackHeightDp)
        ) {
            val strokePx = size.height
            val yCenter = size.height / 2f
            val activeX = (size.width * normalized).coerceIn(0f, size.width)

            // Inactive track
            drawLine(
                color = inactiveTrackColor,
                start = Offset(0f, yCenter),
                end = Offset(size.width, yCenter),
                strokeWidth = strokePx,
                cap = StrokeCap.Round
            )

            // Active Spark Blue track
            if (activeX > 0.5f) {
                drawLine(
                    color = sparkBlue,
                    start = Offset(0f, yCenter),
                    end = Offset(activeX, yCenter),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round
                )
            }

            // Optional step dots
            if (steps > 0) {
                val intervals = steps + 1
                for (i in 1..steps) {
                    val stepFrac = i.toFloat() / intervals.toFloat()
                    val stepX = size.width * stepFrac
                    drawCircle(
                        color = if (stepFrac <= normalized) {
                            Color.White.copy(alpha = 0.7f)
                        } else {
                            Color.Black.copy(alpha = 0.2f)
                        },
                        radius = 2.dp.toPx(),
                        center = Offset(stepX, yCenter)
                    )
                }
            }
        }

        // Thumb
        Box(
            modifier = Modifier
                .offset(x = thumbOffsetX)
                .graphicsLayer {
                    scaleX = thumbScale
                    scaleY = thumbScale
                }
                .size(width = thumbWidthDp, height = thumbHeightDp)
                .shadow(
                    elevation = if (isDragging) 5.dp else 2.5.dp,
                    shape = CircleShape,
                    ambientColor = Color.Black.copy(alpha = 0.2f),
                    spotColor = Color.Black.copy(alpha = 0.25f)
                )
                .clip(CircleShape)
                .drawWithCache {
                    val r = size.height / 2f
                    val specularRim = Brush.linearGradient(
                        colors = listOf(
                            Color(0xCCFFFFFF),
                            Color(0x4DFFFFFF)
                        ),
                        start = Offset.Zero,
                        end = Offset(size.width, size.height)
                    )
                    onDrawBehind {
                        if (isLiquidThumb) {
                            drawRoundRect(
                                color = sparkBlue.copy(alpha = 0.14f),
                                cornerRadius = CornerRadius(r, r)
                            )
                            drawRoundRect(
                                color = Color.White.copy(alpha = 0.58f),
                                cornerRadius = CornerRadius(r, r)
                            )
                            drawRoundRect(
                                brush = specularRim,
                                cornerRadius = CornerRadius(r, r),
                                style = Stroke(width = 1.2.dp.toPx())
                            )
                        } else {
                            drawRoundRect(
                                color = Color.White,
                                cornerRadius = CornerRadius(r, r)
                            )
                        }
                    }
                }
        )
    }
}

/**
 * 9. SparkSegmented — iOS 27 Liquid-Glass Segmented Control
 * - Outer pill: 38dp height, 4dp inner padding, `#F5F5F7` (`1dp` `#E5E5EA` border) or glass track.
 * - Active indicator: spring-animated (`stiffness = 500f`, `dampingRatio = 0.8f`) sliding white pill
 *   (`Glass mode` OFF) or liquid-glass pill (`Glass mode` ON) with `1dp` specular border and soft shadow.
 * - Labels: `13sp`, `FontWeight.SemiBold` `#111111` when selected, `FontWeight.Medium` `#737780` when unselected.
 */
@Composable
fun SparkSegmented(
    options: List<String>,
    selectedIndex: Int,
    onOptionSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    testTagPrefix: String = "spark_segmented"
) {
    if (options.isEmpty()) return
    val isDark = LocalSparkTokens.current.isDark
    val glassMode = rememberSparkGlassMode()
    val reduceMotion = rememberIsReduceMotion()
    val safeSelectedIndex = selectedIndex.coerceIn(0, options.lastIndex)

    val animatedIndex by animateFloatAsState(
        targetValue = safeSelectedIndex.toFloat(),
        animationSpec = if (reduceMotion) {
            tween(0)
        } else {
            spring(stiffness = 500f, dampingRatio = 0.8f)
        },
        label = "sparkSegmentedIndicator"
    )

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .testTag(testTagPrefix),
        contentAlignment = Alignment.Center
    ) {
        val outerPadding = 4.dp
        val trackHeight = 38.dp
        val segmentWidth = (maxWidth - (outerPadding * 2)) / options.size.coerceAtLeast(1)

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(trackHeight)
                .sparkGlassSurface(
                    shape = CircleShape,
                    elevated = false,
                    selected = false,
                    cornerRadiusDp = trackHeight / 2
                )
                .padding(outerPadding)
        ) {
            // Sliding active pill indicator
            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            x = (segmentWidth.toPx() * animatedIndex).roundToInt(),
                            y = 0
                        )
                    }
                    .width(segmentWidth)
                    .fillMaxHeight()
                    .shadow(
                        elevation = 2.dp,
                        shape = CircleShape,
                        ambientColor = Color.Black.copy(alpha = 0.12f),
                        spotColor = Color.Black.copy(alpha = 0.14f)
                    )
                    .clip(CircleShape)
                    .background(
                        color = when {
                            glassMode && isDark -> Color(0xCC2C2C2E)
                            glassMode -> Color(0xD9FFFFFF)
                            isDark -> SparkTokens.DarkElevatedBg
                            else -> SparkTokens.PureWhite
                        },
                        shape = CircleShape
                    )
                    .border(
                        width = 1.dp,
                        color = if (glassMode) {
                            Color.White.copy(alpha = if (isDark) 0.25f else 0.85f)
                        } else {
                            Color.Black.copy(alpha = if (isDark) 0.2f else 0.04f)
                        },
                        shape = CircleShape
                    )
            )

            // Segment labels & hit targets
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                options.forEachIndexed { index, label ->
                    val isSelected = index == safeSelectedIndex
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .testTag("${testTagPrefix}_option_$index")
                            .semantics {
                                role = Role.Tab
                                selected = isSelected
                                contentDescription = label
                            }
                            .sparkClickable(
                                enabled = enabled,
                                enforceMinTouchTarget = false,
                                pressedScale = 0.97f,
                                debounceMs = 150L,
                                role = Role.Tab,
                                contentDescription = label,
                                traceTag = "${testTagPrefix}_$label",
                                onClick = {
                                    if (index != safeSelectedIndex) {
                                        onOptionSelected(index)
                                    }
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            color = if (isSelected) SparkTokens.primaryText() else SparkTokens.secondaryText(),
                            fontSize = 13.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 6.dp)
                        )
                    }
                }
            }
        }
    }
}
