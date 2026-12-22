package com.example.ui.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import com.example.data.navigation.SparkPlace
import com.example.ui.theme.LocalSparkTokens
import com.example.ui.theme.brand
import kotlin.math.roundToInt

internal val LocalHubDrag = staticCompositionLocalOf<HubDrag?> { null }

internal class HubDrag(val account: String?) {
    var rail = Rect.Zero
    var item by mutableStateOf<SparkPlace?>(null)
    var pointer by mutableStateOf(Offset.Zero)
    fun slot(count: Int, direction: LayoutDirection): Int? {
        if (item == null || !rail.contains(pointer) || rail.width <= 0 || count < 1) return null
        val i = ((pointer.x - rail.left) * count / rail.width).toInt().coerceIn(0, count - 1)
        return if (direction == LayoutDirection.Rtl) count - 1 - i else i
    }
}

internal fun dropTab(pins: List<SparkPlace>, place: SparkPlace, slot: Int): List<SparkPlace> {
    if (slot !in pins.indices) return pins
    return pins.toMutableList().apply {
        when {
            remove(place) -> add(slot, place)
            size < 5 -> add(slot + 1, place)
            else -> set(slot, place)
        }
    }
}

internal fun Modifier.tabDropBounds(drag: HubDrag?, visible: Boolean) =
    if (drag == null || !visible) this else onGloballyPositioned { drag.rail = it.boundsInRoot() }

@Composable
internal fun Modifier.dropHighlight(drag: HubDrag?, index: Int, count: Int, direction: LayoutDirection): Modifier {
    val color = LocalSparkTokens.current.brand
    return if (drag == null) this else drawBehind {
        if (drag.slot(count, direction) == index) {
            drawRoundRect(color.copy(alpha = .19f), cornerRadius = CornerRadius(20.dp.toPx()))
        }
    }
}

@Composable
internal fun HubDragPreview(drag: HubDrag) {
    val place = drag.item ?: return
    var origin by remember { mutableStateOf(Offset.Zero) }
    val t = LocalSparkTokens.current
    Box(Modifier.fillMaxSize().onGloballyPositioned { origin = it.boundsInRoot().topLeft }) {
        Box(Modifier.offset {
            val pt = drag.pointer - origin
            IntOffset(pt.x.roundToInt() - 29.dp.roundToPx(), pt.y.roundToInt() - 70.dp.roundToPx())
        }.size(58.dp).shadow(10.dp, CircleShape).background(t.iosInputBackground, CircleShape),
            contentAlignment = Alignment.Center) {
            Icon(place.tileIcon, place.label, Modifier.size(28.dp), tint = place.tileColor)
        }
    }
}
