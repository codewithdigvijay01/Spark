package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.snap
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalSparkTokens
import com.example.ui.theme.SparkStyle
import com.example.ui.theme.brand

@Composable
fun SparkCircleAction(
    icon: ImageVector, description: String, modifier: Modifier = Modifier,
    enabled: Boolean = true, onClick: () -> Unit
) {
    val t = LocalSparkTokens.current
    val interaction = remember { MutableInteractionSource() }
    val down by interaction.collectIsPressedAsState()
    val reduced by com.example.util.UiPrefs.reduceMotionFlow.collectAsState()
    val scale = animateFloatAsState(if (down && !reduced) .92f else 1f, tween(120), label = "Circle press")
    IconButton(onClick = onClick, enabled = enabled, interactionSource = interaction,
        modifier = modifier.size(SparkStyle.touch).graphicsLayer { scaleX = scale.value; scaleY = scale.value }) {
        Box(Modifier.size(46.dp).shadow(2.dp, CircleShape, ambientColor = t.iosSubtleShadow, spotColor = t.iosSubtleShadow)
            .background(t.iosInputBackground, CircleShape).border(0.7.dp, t.iosBorders, CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, description, Modifier.size(SparkStyle.icon), tint = if (enabled) t.iosPrimaryText else t.iosSecondaryText)
        }
    }
}

@Composable
fun TopChrome(
    title: String, leading: @Composable () -> Unit, trailing: @Composable () -> Unit = {}
) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(SparkStyle.touch), contentAlignment = Alignment.Center) { leading() }
        Text(title, style = SparkStyle.title, color = LocalSparkTokens.current.iosPrimaryText,
            textAlign = TextAlign.Center, modifier = Modifier.weight(1f).semantics { heading() })
        Box(Modifier.size(SparkStyle.touch), contentAlignment = Alignment.Center) { trailing() }
    }
}

// Move only the painted shell between tab compositions. IME connections, selection,
// drafts and permission scopes always belong to the route that supplies the editor.
internal typealias DockSurface = @Composable (Shape, Boolean) -> Unit
internal val LocalDockSurface = staticCompositionLocalOf<DockSurface?> { null }

@Composable
internal fun rememberDockSurface(): DockSurface = remember {
    movableContentOf { shape: Shape, focused: Boolean -> DockPaint(shape, focused) }
}

@Composable
private fun DockPaint(shape: Shape, focused: Boolean) {
    val t = LocalSparkTokens.current
    val reduced by com.example.util.UiPrefs.reduceMotionFlow.collectAsState()
    val edge by animateColorAsState(if (focused) t.iosFocusBorder else t.iosBorders,
        if (reduced) snap() else tween(145), label = "Input focus")
    Box(Modifier.fillMaxSize().shadow(if (t.isDark) 0.dp else 5.dp, shape,
        ambientColor = t.iosSubtleShadow, spotColor = t.iosSubtleShadow)
        .background(t.iosInputBackground, shape).border(.8.dp, edge, shape))
}

object BottomInputDock {
    val height = 50.dp
    val radius = 25.dp
    val gap = 10.dp
    val insets = PaddingValues(horizontal = SparkStyle.pageInset, vertical = gap)

    @Composable
    fun Frame(modifier: Modifier = Modifier, shape: Shape = SparkStyle.pill,
              focused: Boolean = false, content: @Composable () -> Unit) {
        Box(modifier) {
        Box(bounds(Modifier).testTag("spark_input_dock"), contentAlignment = Alignment.Center) {
            val paint = LocalDockSurface.current
            Box(Modifier.matchParentSize()) {
                if (paint != null) paint(shape, focused) else DockPaint(shape, focused)
            }
            Box(Modifier.fillMaxWidth().clip(shape), contentAlignment = Alignment.CenterStart) { content() }
        }
        }
    }

    fun bounds(modifier: Modifier, min: androidx.compose.ui.unit.Dp = height,
               max: androidx.compose.ui.unit.Dp = androidx.compose.ui.unit.Dp.Unspecified) =
        modifier.fillMaxWidth().heightIn(min = min, max = max)
}

@Composable
fun SparkSearchField(
    value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier,
    inputTag: String? = null, clearTag: String? = null
) {
    val t = LocalSparkTokens.current
    val focus = LocalFocusManager.current
    var focused by remember { mutableStateOf(false) }
    BottomInputDock.Frame(focused = focused, modifier = modifier) {
    BasicTextField(
        value = value, onValueChange = { onChange(it.take(200)) },
        modifier = BottomInputDock.bounds(Modifier).onFocusChanged { focused = it.hasFocus }
            .then(if (inputTag != null) Modifier.testTag(inputTag) else Modifier)
            .semantics { contentDescription = hint },
        singleLine = true, textStyle = SparkStyle.row.copy(color = t.iosPrimaryText),
        cursorBrush = SolidColor(t.brand),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        decorationBox = { field ->
            Row(Modifier.padding(start = 16.dp, end = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Search, null, Modifier.size(23.dp), t.iosPrimaryText)
                Box(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 4.dp)) {
                    if (value.isEmpty()) Text(hint, color = t.iosSecondaryText, style = SparkStyle.row, maxLines = 1)
                    field()
                }
                if (value.isNotEmpty()) IconButton({ onChange("") }, modifier = if (clearTag != null) Modifier.testTag(clearTag) else Modifier) {
                    Icon(Icons.Outlined.Close, "Clear search", Modifier.size(19.dp), t.iosSecondaryText)
                }
            }
        }
    )
    }
}
