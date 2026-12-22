package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.screens.main.PressScaleBox
import com.example.ui.theme.SparkGlowGradient

@Composable
fun GlowingButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(16.dp),
    glowBrush: Brush = SparkGlowGradient,
    contentPadding: PaddingValues = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
    testTag: String = "glowing_button",
    content: @Composable RowScope.() -> Unit
) {
    PressScaleBox(
        onClick = onClick,
        pressedScale = 0.95f,
        shape = shape,
        glowColor = Color(0xFF38BDF8),
        isPrimaryGradient = true,
        modifier = modifier
            .testTag(testTag)
            .defaultMinSize(minHeight = 48.dp, minWidth = 48.dp)
    ) {
        Box(
            modifier = Modifier
                .clip(shape)
                .background(glowBrush)
                .padding(contentPadding),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                content = content
            )
        }
    }
}

@Composable
fun GlassOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(16.dp),
    borderBrush: Brush = SparkGlowGradient,
    backgroundColor: Color = Color(0x180F1E3D),
    contentPadding: PaddingValues = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
    testTag: String = "glass_outlined_button",
    content: @Composable RowScope.() -> Unit
) {
    PressScaleBox(
        onClick = onClick,
        pressedScale = 0.95f,
        shape = shape,
        glowColor = Color(0xFF38BDF8),
        modifier = modifier
            .testTag(testTag)
            .defaultMinSize(minHeight = 48.dp, minWidth = 48.dp)
    ) {
        Box(
            modifier = Modifier
                .clip(shape)
                .background(backgroundColor)
                .border(width = 1.dp, brush = borderBrush, shape = shape)
                .padding(contentPadding),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                content = content
            )
        }
    }
}
