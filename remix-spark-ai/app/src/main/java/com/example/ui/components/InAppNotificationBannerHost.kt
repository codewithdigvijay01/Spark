package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.notifications.InAppNotificationBannerItem
import com.example.data.notifications.SparkNotificationCategory
import com.example.data.notifications.SparkNotificationCenter
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalSparkAccent
import com.example.ui.theme.LocalSparkTokens
import com.example.util.SparkHaptics
import com.example.util.rememberIsReduceMotion
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/**
 * Step 11: Foreground iOS-style translucent glass notification banner host.
 *
 * - Slides down from top with spring physics (or fade when Reduce Motion is active).
 * - Swipe up to dismiss, tap to open the target item, auto-dismisses after ~4s.
 * - Strictly queued via [SparkNotificationCenter] so banners never stack.
 */
@Composable
fun InAppNotificationBannerHost(
    onOpenDeepLink: (String?) -> Unit,
    modifier: Modifier = Modifier
) {
    val activeBanner by SparkNotificationCenter.activeBanner.collectAsStateWithLifecycle()
    val reduceMotion = rememberIsReduceMotion()
    val context = LocalContext.current

    // Auto-dismiss ~4 seconds after the active banner appears
    LaunchedEffect(activeBanner?.id) {
        val current = activeBanner ?: return@LaunchedEffect
        delay(SparkNotificationCenter.AUTO_DISMISS_MS)
        SparkNotificationCenter.dismissActiveBanner(current.id)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        AnimatedContent(
            targetState = activeBanner,
            transitionSpec = {
                if (reduceMotion) {
                    fadeIn(tween(140)) togetherWith fadeOut(tween(120))
                } else {
                    (slideInVertically(
                        animationSpec = spring(
                            dampingRatio = 0.80f,
                            stiffness = Spring.StiffnessMediumLow
                        ),
                        initialOffsetY = { -it - 40 }
                    ) + fadeIn(tween(180))) togetherWith
                        (slideOutVertically(
                            animationSpec = tween(200),
                            targetOffsetY = { -it - 40 }
                        ) + fadeOut(tween(160)))
                }
            },
            label = "in_app_glass_notification_banner"
        ) { banner ->
            if (banner != null) {
                InAppNotificationBannerCard(
                    banner = banner,
                    onTap = {
                        SparkHaptics.tick(context)
                        val uri = banner.deepLinkUri
                        SparkNotificationCenter.dismissActiveBanner(banner.id)
                        onOpenDeepLink(uri)
                    },
                    onSwipeUpDismiss = {
                        SparkHaptics.tick(context)
                        SparkNotificationCenter.dismissActiveBanner(banner.id)
                    }
                )
            }
        }
    }
}

@Composable
private fun InAppNotificationBannerCard(
    banner: InAppNotificationBannerItem,
    onTap: () -> Unit,
    onSwipeUpDismiss: () -> Unit
) {
    val tokens = LocalSparkTokens.current
    val accent = LocalSparkAccent.current
    val hazeState = LocalHazeState.current
    val glassMode = rememberSparkGlassMode()
    val isDark = tokens.isDark

    var dragOffsetY by remember(banner.id) { mutableFloatStateOf(0f) }
    val animatedOffsetY by animateFloatAsState(
        targetValue = dragOffsetY,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 420f),
        label = "banner_drag_y"
    )

    val shape = RoundedCornerShape(24.dp)
    val glassTint = if (isDark) Color(0xCC111D35) else Color(0xE8FFFFFF)
    val fallbackBg = if (isDark) Color(0xF2101C34) else Color(0xFAFFFFFF)
    val borderColor = if (isDark) Color.White.copy(alpha = 0.16f) else Color(0xFFE5E5EA)
    val titleColor = if (isDark) Color.White else Color(0xFF111114)
    val bodyColor = if (isDark) Color.White.copy(alpha = 0.78f) else Color(0xFF545863)
    val categoryColor = accent.linkColor(isDark)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 520.dp)
            .offset { IntOffset(0, animatedOffsetY.roundToInt().coerceAtMost(18)) }
            .shadow(
                elevation = 14.dp,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = 0.14f),
                spotColor = Color.Black.copy(alpha = 0.18f)
            )
            .clip(shape)
            .then(
                if (glassMode && hazeState != null) {
                    Modifier.hazeEffect(
                        state = hazeState,
                        tintColor = glassTint,
                        level = GlassLevel.REGULAR,
                        blurRadius = 24.dp
                    )
                } else {
                    Modifier.background(fallbackBg, shape)
                }
            )
            .border(1.dp, borderColor, shape)
            .pointerInput(banner.id) {
                detectVerticalDragGestures(
                    onVerticalDrag = { _, dragAmount ->
                        // Allow smooth upward swipe; gentle rubber-band downward
                        dragOffsetY = (dragOffsetY + dragAmount).coerceIn(-180f, 18f)
                    },
                    onDragEnd = {
                        if (dragOffsetY < -48f) {
                            onSwipeUpDismiss()
                        } else {
                            dragOffsetY = 0f
                        }
                    },
                    onDragCancel = {
                        dragOffsetY = 0f
                    }
                )
            }
            .clickable(onClick = onTap)
            .padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 8.dp)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = "${banner.category.title}: ${banner.title}. ${banner.body}"
            }
            .testTag("in_app_notification_banner"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(accent.softFill(isDark)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = bannerCategoryIcon(banner.category),
                    contentDescription = null,
                    tint = categoryColor,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = banner.title,
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        lineHeight = 18.sp,
                        color = titleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = banner.category.title,
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 11.sp,
                        color = categoryColor
                    )
                }
                Text(
                    text = banner.body,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Normal,
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    color = bodyColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        // Subtle swipe-up affordance pill
        Box(
            modifier = Modifier
                .width(34.dp)
                .height(3.5.dp)
                .clip(CircleShape)
                .background(if (isDark) Color.White.copy(alpha = 0.28f) else Color(0xFFD1D1D6))
        )
    }
}

private fun bannerCategoryIcon(category: SparkNotificationCategory): ImageVector = when (category) {
    SparkNotificationCategory.SCHEDULES -> Icons.Outlined.Schedule
    SparkNotificationCategory.SPARK_AGENT -> Icons.Outlined.SmartToy
    SparkNotificationCategory.RESPONSES -> Icons.Outlined.ChatBubbleOutline
    SparkNotificationCategory.TASKS -> Icons.Outlined.Timer
    SparkNotificationCategory.PERSONALIZED_TIPS -> Icons.Outlined.Lightbulb
    SparkNotificationCategory.USAGE -> Icons.Outlined.Insights
    SparkNotificationCategory.PROJECTS -> Icons.Outlined.FolderOpen
}
