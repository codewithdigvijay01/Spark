package com.example.ui.screens.main

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.GlassSheet
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalSparkTokens
import com.example.ui.theme.SparkTokens
import com.example.ui.theme.SquircleShape
import com.example.util.SavedBookmarkItem
import com.example.util.glassPress
import kotlin.math.max

@Composable
internal fun SavedResponsesSheet(
    tokens: SparkTokens,
    bookmarks: List<SavedBookmarkItem>,
    onDismiss: () -> Unit,
    onCopyBookmark: (SavedBookmarkItem) -> Unit,
    onOpenBookmarkChat: (SavedBookmarkItem) -> Unit,
    onRemoveBookmark: (SavedBookmarkItem) -> Unit
) {
    GlassSheet(
        visible = true,
        onDismiss = onDismiss,
        isLightTheme = !tokens.isDark,
        sheetId = "saved_responses_sheet",
        testTag = "saved_responses_sheet"
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = SfChatIcons.BookmarkFilled,
                        contentDescription = null,
                        tint = tokens.accentStart,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Saved Responses",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = tokens.text
                    )
                }
                Text(
                    text = "${bookmarks.size} saved",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.5.sp,
                    color = tokens.secondary
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (bookmarks.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 36.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = SfChatIcons.BookmarkBoldOutline,
                            contentDescription = null,
                            tint = tokens.tertiary,
                            modifier = Modifier.size(32.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "No saved responses yet",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            color = tokens.text
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Tap the bookmark icon below any Spark AI response to save it here.",
                            fontFamily = InterFont,
                            fontSize = 13.sp,
                            color = tokens.secondary,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    itemsIndexed(bookmarks, key = { _, item -> item.messageId }) { _, item ->
                        val cardBg = if (tokens.isDark) Color.White.copy(alpha = 0.06f) else Color(0xFFF6F7FB)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(cardBg)
                                .border(0.5.dp, tokens.hairline, RoundedCornerShape(16.dp))
                                .clickable { onOpenBookmarkChat(item) }
                                .padding(14.dp)
                                .testTag("saved_bookmark_item_${item.messageId}")
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = item.sessionTitle.ifBlank { "Saved Chat" },
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp,
                                    color = tokens.accentStart,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .glassPress(pressedScale = 0.92f, onClick = { onCopyBookmark(item) }),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = SfChatIcons.CopyBoldOutline,
                                            contentDescription = "Copy saved response",
                                            tint = tokens.secondary,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .glassPress(pressedScale = 0.92f, onClick = { onRemoveBookmark(item) }),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = SfChatIcons.Trash,
                                            contentDescription = "Remove bookmark",
                                            tint = tokens.danger,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = item.text.replace(Regex("\\[STICKER:[^\\]]+\\]"), "").trim(),
                                fontFamily = InterFont,
                                fontSize = 13.5.sp,
                                lineHeight = 19.sp,
                                color = tokens.text,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
internal fun DeleteChatSheet(onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val tokens = LocalSparkTokens.current
    GlassSheet(
        visible = true,
        onDismiss = onDismiss,
        isLightTheme = !tokens.isDark,
        sheetId = "delete_chat_confirm_sheet",
        testTag = "delete_chat_confirm_dialog"
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "Delete conversation?",
                fontFamily = InterFont,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                color = if (tokens.isDark) Color(0xFFF8FAFC) else Color(0xFF171717)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "This will permanently remove this conversation from your history.",
                fontFamily = InterFont,
                fontSize = 14.5.sp,
                lineHeight = 21.sp,
                color = if (tokens.isDark) Color(0xFF94A3B8) else Color(0xFF777777)
            )
            Spacer(modifier = Modifier.height(18.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                PressScaleBox(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("cancel_delete_chat_button")
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (tokens.isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFF5F5F7))
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = "Cancel",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = if (tokens.isDark) Color.White else Color(0xFF171717)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(10.dp))
                PressScaleBox(
                    onClick = onConfirm,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("confirm_delete_chat_button")
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFFDC2626))
                            .padding(horizontal = 18.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = "Delete",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun RenameChatSheet(
    renameDraftText: String,
    onDraftChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    val tokens = LocalSparkTokens.current
    GlassSheet(
        visible = true,
        onDismiss = onDismiss,
        isLightTheme = !tokens.isDark,
        sheetId = "chat_rename_sheet",
        testTag = "chat_rename_sheet"
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "Rename Chat",
                fontFamily = InterFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 18.sp,
                color = tokens.text
            )
            Spacer(modifier = Modifier.height(12.dp))
            BasicTextField(
                value = renameDraftText,
                onValueChange = onDraftChange,
                singleLine = true,
                textStyle = TextStyle(
                    fontFamily = InterFont,
                    fontSize = 16.sp,
                    color = tokens.text
                ),
                cursorBrush = SolidColor(tokens.accentStart),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(SquircleShape(14.dp))
                    .background(if (tokens.isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFF2F4FA))
                    .border(1.dp, tokens.hairline, SquircleShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp)
                    .testTag("rename_chat_input"),
                decorationBox = { innerTextField ->
                    Box {
                        if (renameDraftText.isEmpty()) {
                            Text(
                                text = "Enter chat title...",
                                fontFamily = InterFont,
                                fontSize = 16.sp,
                                color = tokens.tertiary
                            )
                        }
                        innerTextField()
                    }
                }
            )
            Spacer(modifier = Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                PressScaleBox(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = "Cancel",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 14.sp,
                        color = tokens.secondary,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                PressScaleBox(
                    onClick = {
                        val nextTitle = renameDraftText.trim()
                        if (nextTitle.isNotEmpty()) {
                            onConfirm(nextTitle)
                        }
                        onDismiss()
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("confirm_rename_chat_button")
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(tokens.accentGradient)
                            .padding(horizontal = 18.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = "Save",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}
