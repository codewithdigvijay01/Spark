package com.example.ui.screens.main

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.material3.*
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.ui.platform.LocalAccessibilityManager
import com.example.ui.theme.*
import com.example.data.navigation.SparkPlace
import com.example.ui.navigation.LocalSparkAccess
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.CropFree
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.ShortText
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.GlassLevel
import com.example.ui.components.GlassOutlinedButton
import com.example.ui.components.GlassSheet
import com.example.ui.components.GlassSurface
import com.example.ui.components.GlowingButton
import com.example.ui.components.OrbStyle
import com.example.ui.components.OrbView
import com.example.ui.theme.PlusJakartaSans
import com.example.util.DetectedScreenshot
import com.example.util.glassPress
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class ScreenshotChipAction(
    val label: String,
    val prompt: String,
    val icon: ImageVector
) {
    BUILD_THIS(
        label = "Build this",
        prompt = "Recreate this design as a responsive React site",
        icon = Icons.Outlined.AutoAwesome
    ),
    EXPLAIN(
        label = "Explain",
        prompt = "Explain what is in this screenshot simply.",
        icon = Icons.Outlined.AutoAwesome
    ),
    EXTRACT_TEXT(
        label = "Extract text",
        prompt = "Extract all text from this screenshot exactly and keep the structure.",
        icon = Icons.Outlined.CropFree
    ),
    TRANSLATE(
        label = "Translate",
        prompt = "Translate all text in this screenshot to Hindi, or to English if it is already Hindi.",
        icon = Icons.Outlined.Translate
    ),
    SUMMARIZE(
        label = "Summarize",
        prompt = "Summarize this screenshot in a few lines.",
        icon = Icons.Outlined.ShortText
    ),
    SOLVE(
        label = "Solve",
        prompt = "Solve the problem in this screenshot step by step.",
        icon = Icons.Outlined.Psychology
    ),
    REPLY_IDEAS(
        label = "Reply ideas",
        prompt = "This is a chat screenshot. Suggest 4 replies: funny, polite, short, bold.",
        icon = Icons.Outlined.ChatBubbleOutline
    )
}

/**
 * First-run Permission Glass Sheet using in-window GlassSheet in OverlayHost.
 */
@Composable
fun ScreenshotPermissionBottomSheet(
    onAllow: () -> Unit,
    onNotNow: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current

    GlassSheet(
        visible = true,
        onDismiss = onNotNow,
        sheetId = "screenshot_permission_sheet",
        testTag = "screenshot_permission_sheet",
        modifier = modifier
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(contentAlignment = Alignment.Center) {
                OrbView(size = 64.dp, style = OrbStyle.HOME)
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "Screenshot Assistant",
                fontFamily = PlusJakartaSans,
                fontWeight = FontWeight.Bold,
                fontSize = 22.sp,
                color = Color.White,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = "Spark can notice when you take a screenshot and offer quick help. Nothing is uploaded unless you tap an action.",
                fontFamily = PlusJakartaSans,
                fontWeight = FontWeight.Normal,
                fontSize = 14.5.sp,
                lineHeight = 21.sp,
                color = Color.White.copy(alpha = 0.76f),
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 12.dp)
            )

            Spacer(modifier = Modifier.height(24.dp))

            GlowingButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onAllow()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("screenshot_permission_allow")
            ) {
                Text(
                    text = "Allow",
                    fontFamily = PlusJakartaSans,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = Color(0xFF041322)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            GlassOutlinedButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onNotNow()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("screenshot_permission_not_now")
            ) {
                Text(
                    text = "Not now",
                    fontFamily = PlusJakartaSans,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    color = Color.White
                )
            }
        }
    }
}

/** The primary action opens an on-device editor. AI processing requires a separate explicit choice. */
@Composable
fun ScreenshotAssistantPopup(
    event: DetectedScreenshot?,
    onDismiss: () -> Unit,
    onPillClick: ((DetectedScreenshot) -> Unit)? = null,
    onChipClick: ((DetectedScreenshot, ScreenshotChipAction) -> Unit)? = null,
    modifier: Modifier = Modifier,
    onCard: (DetectedScreenshot) -> Unit
) {
    event ?: return
    val t = LocalSparkTokens.current
    val access = LocalSparkAccess.current
    val manager = LocalAccessibilityManager.current
    var more by remember(event) { mutableStateOf(false) }
    var confirm by remember(event) { mutableStateOf<ScreenshotChipAction?>(null) }
    LaunchedEffect(event, more, confirm) {
        if (!more && confirm == null) {
            delay(manager?.calculateRecommendedTimeoutMillis(7000L, containsText = true, containsControls = true) ?: 7000L)
            onDismiss()
        }
    }
    Row(modifier.statusBarsPadding().padding(start = 14.dp, end = 14.dp, top = 66.dp)
        .fillMaxWidth().clip(SparkStyle.panel).background(t.iosInputBackground)
        .border(.8.dp, t.iosBorders, SparkStyle.panel).padding(start = 15.dp, end = 3.dp, top = 5.dp, bottom = 5.dp)
        .testTag("screenshot_assistant_popup"), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.CropFree, null, Modifier.size(22.dp), t.accentInk)
        Column(Modifier.weight(1f).clickable { onDismiss(); onCard(event) }.padding(horizontal = 11.dp, vertical = 8.dp)
            .testTag("create_share_card")) {
            Text("Share your photo", color = t.iosPrimaryText, style = SparkStyle.row)
            Text(if (event.uri == null) "Choose screenshot · On device" else "Preview on device",
                color = t.iosSecondaryText, style = SparkStyle.hint)
        }
        if (onPillClick != null && onChipClick != null) Box {
            IconButton({ more = true }) { Icon(Icons.Outlined.MoreHoriz, "More screenshot actions", tint = t.iosPrimaryText) }
            DropdownMenu(more, { more = false }, modifier = Modifier.background(t.iosInputBackground)) {
                DropdownMenuItem(text = { Text("Attach to chat", color = t.iosPrimaryText) },
                    onClick = { more = false; onDismiss(); onPillClick(event) })
                for (item in ScreenshotChipAction.entries) {
                    if (item == ScreenshotChipAction.BUILD_THIS && !access.allows(SparkPlace.CODE)) continue
                    DropdownMenuItem(text = { Text(item.label, color = t.iosPrimaryText) },
                        leadingIcon = { Icon(item.icon, null, Modifier.size(19.dp), t.iosSecondaryText) },
                        onClick = { more = false; confirm = item })
                }
            }
        }
        IconButton(onDismiss) { Icon(Icons.Filled.Close, "Dismiss screenshot", Modifier.size(19.dp), tint = t.iosSecondaryText) }
    }
    val action = confirm
    if (action != null && onChipClick != null) AlertDialog(
        onDismissRequest = { confirm = null },
        title = { Text("Send image to Spark?") },
        text = { Text("“${action.label}” sends the selected screenshot to the AI service. Check it for private details first. Creating a share card stays on this device.") },
        dismissButton = { TextButton({ confirm = null }) { Text("Cancel") } },
        confirmButton = { TextButton({ onDismiss(); onChipClick(event, action) }) {
            Text(if (event.uri == null) "Choose and send" else "Send")
        } }
    )
}
