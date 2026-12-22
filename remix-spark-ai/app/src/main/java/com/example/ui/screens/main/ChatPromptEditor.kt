package com.example.ui.screens.main

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.theme.InterFont
import com.example.ui.theme.NotoSansDevanagariFont
import com.example.ui.theme.SparkTokens
import com.example.util.glassPress
import kotlinx.coroutines.delay

/**
 * Full-Screen Prompt Editor Modal:
 * Opens ONLY when the user explicitly clicks the Expand to Full-Screen button on a heavy/long prompt.
 * Supports all languages and scripts (including English, Hindi/Devanagari, Hinglish, code, and markdown).
 */
@Composable
fun FullScreenPromptEditorDialog(
    tokens: SparkTokens,
    textFieldValue: TextFieldValue,
    onTextFieldValueChange: (TextFieldValue) -> Unit,
    canSend: Boolean,
    onDismiss: () -> Unit,
    onSend: () -> Unit
) {
    val editorFocusRequester = remember { FocusRequester() }
    val inputText = textFieldValue.text
    val hasDevanagari = remember(inputText) {
        inputText.any { it in '\u0900'..'\u097F' }
    }
    val wordCount = remember(inputText) {
        val trimmed = inputText.trim()
        if (trimmed.isEmpty()) 0 else trimmed.split(Regex("\\s+")).size
    }

    LaunchedEffect(Unit) {
        delay(80)
        runCatching { editorFocusRequester.requestFocus() }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        val bg = if (tokens.isDark) tokens.bg else tokens.iosBackground
        val surfaceSecondary = if (tokens.isDark) Color(0xFF151924) else tokens.iosSecondarySurface
        val borderColor = if (tokens.isDark) tokens.hairline else tokens.iosBorders
        val primaryText = if (tokens.isDark) tokens.text else tokens.iosPrimaryText
        val secondaryText = if (tokens.isDark) tokens.secondary else tokens.iosSecondaryText
        val activeIcon = if (tokens.isDark) Color.White else tokens.iosActiveIcon

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(bg)
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .testTag("fullscreen_prompt_editor_dialog")
        ) {
            // Top bar: Collapse button + Title + Word/Char counter
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(surfaceSecondary)
                            .border(1.dp, borderColor, CircleShape)
                            .glassPress(pressedScale = 0.92f, onClick = onDismiss)
                            .testTag("fullscreen_prompt_collapse_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = SfChatIcons.CollapseFullScreen,
                            contentDescription = "Collapse full screen editor",
                            tint = primaryText,
                            modifier = Modifier.size(17.dp)
                        )
                    }

                    Column {
                        Text(
                            text = "Prompt Editor",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 16.sp,
                            letterSpacing = (-0.2).sp,
                            color = primaryText
                        )
                        Text(
                            text = "$wordCount words • ${inputText.length} chars",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Normal,
                            fontSize = 12.sp,
                            color = secondaryText
                        )
                    }
                }

                // Done / Collapse pill button
                Box(
                    modifier = Modifier
                        .height(34.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(surfaceSecondary)
                        .border(1.dp, borderColor, RoundedCornerShape(999.dp))
                        .glassPress(pressedScale = 0.95f, onClick = onDismiss)
                        .padding(horizontal = 14.dp)
                        .testTag("fullscreen_prompt_done_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Collapse",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.sp,
                        color = primaryText
                    )
                }
            }

            HorizontalDivider(thickness = 1.dp, color = borderColor)

            // Full-screen scrollable multiline text editor
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 16.dp)
            ) {
                if (inputText.isEmpty()) {
                    Text(
                        text = "Write or paste a detailed prompt in any language...",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Normal,
                        fontSize = 16.5.sp,
                        lineHeight = 25.sp,
                        color = secondaryText
                    )
                }

                BasicTextField(
                    value = textFieldValue,
                    onValueChange = onTextFieldValueChange,
                    modifier = Modifier
                        .fillMaxSize()
                        .focusRequester(editorFocusRequester)
                        .testTag("fullscreen_prompt_input"),
                    textStyle = TextStyle(
                        fontFamily = if (hasDevanagari) NotoSansDevanagariFont else InterFont,
                        fontWeight = FontWeight.Normal,
                        fontSize = 16.5.sp,
                        lineHeight = if (hasDevanagari) 28.sp else 25.sp,
                        color = primaryText
                    ),
                    cursorBrush = SolidColor(activeIcon)
                )
            }

            HorizontalDivider(thickness = 1.dp, color = borderColor)

            // Bottom action bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Supports multilingual & long-form prompts",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Normal,
                    fontSize = 12.5.sp,
                    color = secondaryText
                )

                Box(
                    modifier = Modifier
                        .height(40.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            if (canSend) activeIcon else surfaceSecondary
                        )
                        .border(
                            width = 1.dp,
                            color = if (canSend) Color.Transparent else borderColor,
                            shape = RoundedCornerShape(999.dp)
                        )
                        .glassPress(
                            pressedScale = 0.94f,
                            enabled = canSend,
                            onClick = onSend
                        )
                        .padding(horizontal = 18.dp)
                        .testTag("fullscreen_prompt_send_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Send",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = if (canSend) {
                                if (tokens.isDark) Color(0xFF0B0B0F) else Color.White
                            } else {
                                secondaryText
                            }
                        )
                        Icon(
                            imageVector = SfChatIcons.SendUpBoldCute,
                            contentDescription = "Send prompt",
                            tint = if (canSend) {
                                if (tokens.isDark) Color(0xFF0B0B0F) else Color.White
                            } else {
                                secondaryText
                            },
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}
