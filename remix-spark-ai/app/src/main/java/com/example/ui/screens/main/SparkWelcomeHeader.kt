package com.example.ui.screens.main

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import com.example.ui.components.SparkCircleAction
import com.example.ui.components.SparkSidebarMenuButton
import com.example.ui.theme.*
import kotlin.math.roundToInt

@Composable
internal fun SparkWelcomeHeader(
    model: String, reduceMotion: Boolean, drawerProgress: () -> Float,
    onMenu: () -> Unit, onVoice: () -> Unit, onModel: (IntRect) -> Unit, modifier: Modifier = Modifier
) {
    val t = LocalSparkTokens.current
    var bounds by remember { mutableStateOf(IntRect.Zero) }
    Row(modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        SparkSidebarMenuButton(t.isDark, onMenu, reduceMotion = reduceMotion, drawerProgress = drawerProgress)
        TextButton({ onModel(bounds) }, modifier = Modifier.weight(1f, fill = false).onGloballyPositioned {
            val rect = it.boundsInWindow()
            bounds = IntRect(rect.left.roundToInt(), rect.top.roundToInt(), rect.right.roundToInt(), rect.bottom.roundToInt())
        }.testTag("home_model")) {
            Text(model, style = SparkStyle.title, color = t.iosPrimaryText, maxLines = 1)
            Icon(androidx.compose.material.icons.Icons.Outlined.KeyboardArrowDown, "Choose a model",
                Modifier.size(19.dp), t.iosPrimaryText)
        }
        SparkCircleAction(Icons.Outlined.GraphicEq, "Start voice chat", Modifier.testTag("home_voice"), onClick = onVoice)
    }
}
