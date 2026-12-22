package com.example.util.update

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.example.util.SparkHaptics
import kotlinx.coroutines.delay

// Authentic iOS UIAlertController light design tokens
private val IosAlertSurface = Color(0xFAFFFFFF)
private val IosAlertBorder = Color(0xFFE5E5EA)
private val IosHairlineDivider = Color(0x4D3C3C43)
private val IosTitleBlack = Color(0xFF000000)
private val IosBodySubtitle = Color(0xFF3C3C43)
private val IosBlue = Color(0xFF007AFF)
private val IosBluePressedBg = Color(0x14007AFF)
private val IosBadgeBg = Color(0xFFEFF6FF)
private val BackdropScrim = Color(0x66000000)

/**
 * Host Composable that checks Firebase Remote Config & Google Play In-App Updates
 * asynchronously on app launch and resume, and manages the compact iOS App Update Alert,
 * Feature Announcements, and Short App Ads (on first open + every 5 minutes).
 */
@Composable
fun SparkRemoteUpdateHost(activity: Activity) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val activeUpdate by SparkAppUpdateController.activeUpdateDialog.collectAsStateWithLifecycle()
    val activeAnnouncement by SparkAppUpdateController.activeAnnouncementDialog.collectAsStateWithLifecycle()
    val activeShortAd by SparkAppUpdateController.activeShortAdDialog.collectAsStateWithLifecycle()
    val adIntervalMillis by SparkAppUpdateController.adIntervalMillis.collectAsStateWithLifecycle()

    var hasCompletedInitialCheck by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        // Wait for the splash-to-main shared element transition (360ms) to finish rendering
        // so MainActivity's SurfaceSyncGroup completes without contention.
        delay(450L)
        hasCompletedInitialCheck = true
        SparkAppUpdateController.checkForUpdates(activity)
    }

    // Periodic 5-minute Short Ad timer while the app is visible in the foreground
    LaunchedEffect(lifecycleOwner, adIntervalMillis) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val safeInterval = adIntervalMillis.coerceAtLeast(60_000L)
            while (true) {
                delay(safeInterval)
                SparkAppUpdateController.triggerPeriodicShortAd()
            }
        }
    }

    DisposableEffect(lifecycleOwner, activity) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && hasCompletedInitialCheck) {
                SparkAppUpdateController.checkForUpdates(activity)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val currentUpdate = activeUpdate
    val currentAnnouncement = activeAnnouncement
    val currentShortAd = activeShortAd

    if (currentUpdate != null) {
        AppUpdateDialog(
            model = currentUpdate,
            onUpdateClicked = {
                SparkHaptics.soft(activity)
                SparkAppUpdateController.onUpdateNowClicked(activity, currentUpdate)
            },
            onLaterClicked = {
                SparkHaptics.tick(activity)
                SparkAppUpdateController.dismissOptionalUpdate(activity)
            }
        )
    } else if (currentAnnouncement != null) {
        FeatureAnnouncementDialog(
            model = currentAnnouncement,
            onPrimaryClicked = {
                SparkHaptics.soft(activity)
                SparkAppUpdateController.onAnnouncementActionClicked(activity, currentAnnouncement)
            },
            onDismissClicked = {
                SparkHaptics.tick(activity)
                SparkAppUpdateController.dismissAnnouncement(activity, currentAnnouncement)
            }
        )
    } else if (currentShortAd != null) {
        SparkShortAdDialog(
            model = currentShortAd,
            onPrimaryClicked = {
                SparkHaptics.soft(activity)
                SparkAppUpdateController.onShortAdPrimaryClicked(activity, currentShortAd)
            },
            onDismissClicked = {
                SparkHaptics.tick(activity)
                SparkAppUpdateController.dismissShortAd()
            }
        )
    }
}

/**
 * Compact, authentic iOS System Alert (`UIAlertController`) style App Update Popup:
 * - Compact 274.dp width & 16.dp rounded corners
 * - Top bold title ("Update Available")
 * - Concise bulleted (`•`) description directly underneath
 * - Hairline iOS divider with two side-by-side buttons: "Later" | "Update Now"
 */
@Composable
fun AppUpdateDialog(
    model: AppUpdateUiModel,
    onUpdateClicked: () -> Unit,
    onLaterClicked: () -> Unit
) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        visible = true
    }

    val displayTitle = remember(model.title, model.isMandatory) {
        val raw = model.title.trim()
        when {
            raw.isEmpty() -> if (model.isMandatory) "Update Required" else "Update Available"
            raw.equals("A New Update Is Available", ignoreCase = true) -> "Update Available"
            else -> raw
        }
    }

    val compactBulletDescription = remember(model.message, model.releaseNotes) {
        buildCompactBulletDescription(
            message = model.message,
            releaseNotes = model.releaseNotes
        )
    }

    BackHandler(enabled = true) {
        if (!model.isMandatory) {
            onLaterClicked()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(100f)
            .background(BackdropScrim)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {
                    if (!model.isMandatory) {
                        onLaterClicked()
                    }
                }
            )
            .padding(horizontal = 32.dp)
            .testTag("app_update_dialog_backdrop"),
        contentAlignment = Alignment.Center
    ) {
            AnimatedVisibility(
                visible = visible,
                enter = fadeIn(tween(180)) + scaleIn(
                    initialScale = 1.08f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMedium
                    )
                ),
                exit = fadeOut(tween(140)) + scaleOut(targetScale = 0.95f, animationSpec = tween(140))
            ) {
                Surface(
                    modifier = Modifier
                        .widthIn(min = 260.dp, max = 276.dp)
                        .fillMaxWidth()
                        .shadow(
                            elevation = 20.dp,
                            shape = RoundedCornerShape(16.dp),
                            ambientColor = Color.Black.copy(alpha = 0.16f),
                            spotColor = Color.Black.copy(alpha = 0.20f)
                        )
                        .clip(RoundedCornerShape(16.dp))
                        .border(0.5.dp, IosAlertBorder, RoundedCornerShape(16.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { /* Consume clicks inside alert */ }
                        )
                        .testTag("app_update_dialog_card"),
                    shape = RoundedCornerShape(16.dp),
                    color = IosAlertSurface
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // Top Title + Compact Bullet Description
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 15.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = displayTitle,
                                color = IosTitleBlack,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center,
                                lineHeight = 22.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("app_update_title")
                            )

                            Spacer(modifier = Modifier.height(6.dp))

                            Text(
                                text = compactBulletDescription,
                                color = IosBodySubtitle,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Normal,
                                textAlign = TextAlign.Start,
                                lineHeight = 17.sp,
                                maxLines = 5,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp)
                                    .testTag("app_update_message")
                            )
                        }

                        // iOS Horizontal Hairline Divider
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(0.5.dp)
                                .background(IosHairlineDivider)
                        )

                        // Bottom iOS Action Bar (44.dp)
                        if (!model.isMandatory) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(44.dp)
                                    .height(IntrinsicSize.Min),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IosAlertActionCell(
                                    text = "Later",
                                    fontWeight = FontWeight.Normal,
                                    onClick = onLaterClicked,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .testTag("app_update_later_button")
                                )

                                // iOS Vertical Hairline Divider
                                Box(
                                    modifier = Modifier
                                        .width(0.5.dp)
                                        .fillMaxHeight()
                                        .background(IosHairlineDivider)
                                )

                                IosAlertActionCell(
                                    text = model.buttonText.ifBlank { "Update Now" },
                                    fontWeight = FontWeight.SemiBold,
                                    onClick = onUpdateClicked,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .testTag("app_update_primary_button")
                                )
                            }
                        } else {
                            IosAlertActionCell(
                                text = model.buttonText.ifBlank { "Update Now" },
                                fontWeight = FontWeight.SemiBold,
                                onClick = onUpdateClicked,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(44.dp)
                                    .testTag("app_update_primary_button")
                            )
                        }
                    }
                }
            }
    }
}

/**
 * Formats the update message + release notes into a short, clean `•` bulleted description
 * suitable for a compact iOS alert.
 */
private fun buildCompactBulletDescription(
    message: String,
    releaseNotes: String
): String {
    val cleanNotes = releaseNotes
        .lines()
        .map { it.trim().removePrefix("•").removePrefix("-").removePrefix("*").trim() }
        .filter { it.isNotEmpty() }
        .take(3)

    val cleanMessage = message.trim()

    return when {
        cleanNotes.isNotEmpty() -> {
            val shortHeader = if (cleanMessage.isNotEmpty() && cleanMessage.length <= 58) {
                "$cleanMessage\n"
            } else {
                ""
            }
            shortHeader + cleanNotes.joinToString("\n") { "• $it" }
        }
        cleanMessage.isNotEmpty() -> {
            val parts = cleanMessage
                .split(".", "\n")
                .map { it.trim().removePrefix("•").trim() }
                .filter { it.isNotEmpty() }
                .take(3)
            if (parts.size > 1) {
                parts.joinToString("\n") { "• $it" }
            } else {
                "• $cleanMessage"
            }
        }
        else -> "• Faster performance & bug fixes\n• Update now for the latest features"
    }
}

/**
 * Compact iOS-inspired Remote Feature Release Announcement Alert.
 */
@Composable
fun FeatureAnnouncementDialog(
    model: FeatureAnnouncementUiModel,
    onPrimaryClicked: () -> Unit,
    onDismissClicked: () -> Unit
) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        visible = true
    }

    val bulletBody = remember(model.message, model.releaseNotes) {
        buildCompactBulletDescription(model.message, model.releaseNotes)
    }

    BackHandler(enabled = true) {
        onDismissClicked()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(100f)
            .background(BackdropScrim)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismissClicked
            )
            .padding(horizontal = 32.dp)
            .testTag("feature_announcement_backdrop"),
        contentAlignment = Alignment.Center
    ) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(180)) + scaleIn(initialScale = 1.08f, animationSpec = tween(180)),
            exit = fadeOut(tween(140)) + scaleOut(targetScale = 0.95f, animationSpec = tween(140))
        ) {
            Surface(
                modifier = Modifier
                    .widthIn(min = 260.dp, max = 276.dp)
                    .fillMaxWidth()
                    .shadow(20.dp, RoundedCornerShape(16.dp))
                    .clip(RoundedCornerShape(16.dp))
                    .border(0.5.dp, IosAlertBorder, RoundedCornerShape(16.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .testTag("feature_announcement_card"),
                shape = RoundedCornerShape(16.dp),
                color = IosAlertSurface
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 15.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = model.title,
                            color = IosTitleBlack,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                            lineHeight = 22.sp
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = bulletBody,
                            color = IosBodySubtitle,
                            fontSize = 13.sp,
                            textAlign = TextAlign.Start,
                            lineHeight = 17.sp,
                            maxLines = 5,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(0.5.dp)
                            .background(IosHairlineDivider)
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IosAlertActionCell(
                            text = "Later",
                            fontWeight = FontWeight.Normal,
                            onClick = onDismissClicked,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .testTag("feature_announcement_close_button")
                        )

                        Box(
                            modifier = Modifier
                                .width(0.5.dp)
                                .fillMaxHeight()
                                .background(IosHairlineDivider)
                        )

                        IosAlertActionCell(
                            text = model.buttonText.ifBlank { "Got It" },
                            fontWeight = FontWeight.SemiBold,
                            onClick = onPrimaryClicked,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .testTag("feature_announcement_primary_button")
                        )
                    }
                }
            }
        }
    }
}

/**
 * Compact iOS-styled Short App Ad Dialog:
 * - Shows on first App Open and every 5 minutes
 * - Short 3-second skip countdown + two iOS action buttons ("Later" / "Skip" & primary CTA)
 */
@Composable
fun SparkShortAdDialog(
    model: ShortAdUiModel,
    onPrimaryClicked: () -> Unit,
    onDismissClicked: () -> Unit
) {
    var visible by remember { mutableStateOf(false) }
    var remainingSeconds by remember(model.id) { mutableIntStateOf(model.skipSeconds.coerceIn(1, 5)) }

    LaunchedEffect(model.id) {
        visible = true
        while (remainingSeconds > 0) {
            delay(1_000L)
            remainingSeconds--
        }
    }

    val canSkip = remainingSeconds <= 0

    BackHandler(enabled = true) {
        if (canSkip) {
            onDismissClicked()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(100f)
            .background(BackdropScrim)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {
                    if (canSkip) {
                        onDismissClicked()
                    }
                }
            )
            .padding(horizontal = 32.dp)
            .testTag("short_ad_dialog_backdrop"),
        contentAlignment = Alignment.Center
    ) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(180)) + scaleIn(initialScale = 1.06f, animationSpec = tween(180)),
            exit = fadeOut(tween(140)) + scaleOut(targetScale = 0.95f, animationSpec = tween(140))
        ) {
            Surface(
                modifier = Modifier
                    .widthIn(min = 260.dp, max = 278.dp)
                    .fillMaxWidth()
                    .shadow(20.dp, RoundedCornerShape(16.dp))
                    .clip(RoundedCornerShape(16.dp))
                    .border(0.5.dp, IosAlertBorder, RoundedCornerShape(16.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .testTag("short_ad_dialog_card"),
                shape = RoundedCornerShape(16.dp),
                color = IosAlertSurface
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // Top compact Ad tag + countdown badge
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(IosBadgeBg)
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = model.badgeText,
                                    color = IosBlue,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = 0.3.sp
                                )
                            }

                            Text(
                                text = if (canSkip) "Ready to skip" else "Skip in ${remainingSeconds}s",
                                color = IosBodySubtitle.copy(alpha = 0.72f),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Text(
                            text = model.title,
                            color = IosTitleBlack,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                            lineHeight = 22.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = buildCompactBulletDescription("", model.descriptionBullets),
                            color = IosBodySubtitle,
                            fontSize = 13.sp,
                            textAlign = TextAlign.Start,
                            lineHeight = 17.sp,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(0.5.dp)
                            .background(IosHairlineDivider)
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IosAlertActionCell(
                            text = if (canSkip) "Skip" else "Wait ${remainingSeconds}s",
                            fontWeight = FontWeight.Normal,
                            enabled = canSkip,
                            onClick = onDismissClicked,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .testTag("short_ad_skip_button")
                        )

                        Box(
                            modifier = Modifier
                                .width(0.5.dp)
                                .fillMaxHeight()
                                .background(IosHairlineDivider)
                        )

                        IosAlertActionCell(
                            text = model.buttonText,
                            fontWeight = FontWeight.SemiBold,
                            onClick = onPrimaryClicked,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .testTag("short_ad_primary_button")
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun IosAlertActionCell(
    text: String,
    fontWeight: FontWeight,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) 0.97f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "ios_alert_btn_scale"
    )

    Box(
        modifier = modifier
            .scale(scale)
            .background(if (isPressed && enabled) IosBluePressedBg else Color.Transparent)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = if (enabled) IosBlue else IosBodySubtitle.copy(alpha = 0.42f),
            fontSize = 16.sp,
            fontWeight = fontWeight,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}
