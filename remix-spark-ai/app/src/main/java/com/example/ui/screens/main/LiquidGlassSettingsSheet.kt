package com.example.ui.screens.main

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.outlined.MotionPhotosOff
import androidx.compose.material.icons.outlined.Opacity
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.BuildConfig
import com.example.assistant.OverlaySelfTestReport
import com.example.assistant.OverlaySelfTestRunner
import com.example.ui.components.GlassSheet
import com.example.ui.components.OrbStyle
import com.example.ui.components.OrbView
import com.example.ui.screens.debug.ShapeGalleryScreen
import com.example.ui.theme.InterFont
import com.example.ui.theme.PlusJakartaSans
import com.example.ui.theme.ThemeMode
import com.example.util.LiquidGlassSettings
import com.example.util.SparkHaptics
import com.example.util.UiPrefs
import com.example.util.glassPress

/**
 * Settings Sheet for iOS Liquid Glass, Motion, and Haptics.
 * Uses GlassSheet in OverlayHost so AppContent blurs behind it while all sheet text,
 * icons, and controls remain 100% sharp and readable with Lite Glass ON or OFF.
 */
@Composable
fun LiquidGlassSettingsSheet(
    isOpen: Boolean,
    isGuest: Boolean,
    userDisplayName: String,
    userEmail: String,
    userPhotoUrl: String?,
    userInitial: String,
    onDismiss: () -> Unit,
    onSignInClick: () -> Unit
) {
    val context = LocalContext.current
    val uiPrefs by UiPrefs.stateFlow.collectAsState()
    val reduceMotion = uiPrefs.reduceMotion
    val liteGlass = uiPrefs.liteGlass
    val translucentBg = uiPrefs.translucentBackground
    val haptics = uiPrefs.haptics
    val themeMode = uiPrefs.themeMode
    val isDark = com.example.ui.theme.LocalSparkTokens.current.isDark

    val primaryText = if (isDark) Color(0xFFF5F5F7) else Color(0xFF111114)
    val secondaryText = if (isDark) Color(0xFF9A9AA3) else Color(0xFF6B6E76)
    val cardSurfaceBg = if (isDark) Color(0xFF1C1C20) else Color(0xFFF5F5F7)
    val cardBorderColor = if (isDark) Color(0xFF28282E) else Color(0xFFE6E6EB)

    val isBatterySaver = LiquidGlassSettings.isSystemBatterySaver(context)
    val isLowRam = LiquidGlassSettings.isLowRamDevice(context)

    GlassSheet(
        visible = isOpen,
        onDismiss = onDismiss,
        isLightTheme = !isDark,
        customBackgroundColor = if (isDark) Color(0xF2141417) else if (translucentBg) Color(0xF5FFFFFF) else Color.White,
        sheetId = "liquid_glass_settings_sheet",
        testTag = "liquid_glass_settings_sheet"
    ) {
        // Header Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OrbView(size = 32.dp, style = OrbStyle.CHAT)
                Column {
                    Text(
                        text = "Liquid Glass & Motion",
                        fontFamily = PlusJakartaSans,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = primaryText
                    )
                    Text(
                        text = "Adaptive 60fps tactile physics",
                        fontFamily = PlusJakartaSans,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.sp,
                        color = if (isDark) Color(0xFF7DD3FC) else Color(0xFF2563EB)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(if (isDark) Color.White.copy(alpha = 0.10f) else Color(0xFFF1F5F9))
                    .glassPress(onClick = onDismiss)
                    .testTag("close_liquid_glass_settings"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Close",
                    tint = primaryText,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        // Account / Guest Sync Banner (plain container inside GlassSheet — never nested GlassSurface)
        if (isGuest) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(cardSurfaceBg)
                    .border(1.dp, cardBorderColor, RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                    Text(
                        text = "Guest Session",
                        fontFamily = PlusJakartaSans,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.5.sp,
                        color = primaryText
                    )
                    Text(
                        text = "Sign in to sync preferences across devices",
                        fontFamily = PlusJakartaSans,
                        fontSize = 11.5.sp,
                        color = secondaryText
                    )
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            Brush.horizontalGradient(
                                listOf(Color(0xFF0284C7), Color(0xFF2563EB))
                            )
                        )
                        .glassPress(
                            onClick = {
                                onDismiss()
                                onSignInClick()
                            }
                        )
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Sign In",
                        fontFamily = PlusJakartaSans,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.5.sp,
                        color = Color.White
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(cardSurfaceBg)
                    .border(1.dp, cardBorderColor, RoundedCornerShape(16.dp))
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF0284C7)),
                    contentAlignment = Alignment.Center
                ) {
                    if (!userPhotoUrl.isNullOrBlank()) {
                        SubcomposeAsyncImage(
                            model = userPhotoUrl,
                            contentDescription = userDisplayName,
                            modifier = Modifier.fillMaxSize().clip(CircleShape)
                        )
                    } else {
                        Text(
                            text = userInitial,
                            fontFamily = PlusJakartaSans,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            fontSize = 15.sp
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = userDisplayName,
                        fontFamily = PlusJakartaSans,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        color = primaryText
                    )
                    Text(
                        text = userEmail,
                        fontFamily = PlusJakartaSans,
                        fontSize = 12.sp,
                        color = secondaryText
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // PART A: Appearance row with segmented control Light | Dark | System and note
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp)
                .testTag("settings_appearance_row"),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Appearance",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.5.sp,
                        color = primaryText
                    )
                    Text(
                        text = "Dark uses the blue theme for now",
                        fontFamily = InterFont,
                        fontSize = 12.sp,
                        color = secondaryText,
                        modifier = Modifier.testTag("settings_appearance_note")
                    )
                }
            }

            // Segmented control: Light | Dark | System
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFF1F5F9))
                    .border(1.dp, cardBorderColor, RoundedCornerShape(12.dp))
                    .padding(3.dp)
                    .testTag("settings_theme_segmented_control"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                ThemeMode.entries.forEach { mode ->
                    val isSelected = themeMode == mode
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize()
                            .clip(RoundedCornerShape(9.dp))
                            .background(
                                if (isSelected) {
                                    Brush.linearGradient(
                                        listOf(Color(0xFFE6EEFF), Color(0xFFCFE0FF))
                                    )
                                } else {
                                    Brush.linearGradient(
                                        listOf(Color.Transparent, Color.Transparent)
                                    )
                                }
                            )
                            .glassPress(
                                onClick = {
                                    if (themeMode != mode) {
                                        UiPrefs.setThemeMode(context, mode)
                                        SparkHaptics.tick(context)
                                    }
                                }
                            )
                            .testTag("theme_segment_${mode.storageKey}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = mode.label,
                            fontFamily = InterFont,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            fontSize = 13.sp,
                            color = if (isSelected) Color(0xFF1E3FAE) else primaryText.copy(alpha = 0.75f)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        // Unified Glass Surfaces Level: Off | Light (default) | Full
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp)
                .testTag("sheet_glass_surface_level_row"),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Outlined.Opacity,
                    contentDescription = null,
                    tint = com.example.ui.theme.LocalSparkAccent.current.linkColor(isDark),
                    modifier = Modifier.size(22.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Glass & blur",
                        fontFamily = PlusJakartaSans,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.5.sp,
                        color = primaryText
                    )
                    Text(
                        text = uiPrefs.glassSurfaceLevel.description,
                        fontFamily = PlusJakartaSans,
                        fontSize = 12.sp,
                        color = secondaryText
                    )
                }
            }

            com.example.ui.components.SparkSegmented(
                options = com.example.util.GlassSurfaceLevel.entries.map { it.label },
                selectedIndex = com.example.util.GlassSurfaceLevel.entries.indexOf(uiPrefs.glassSurfaceLevel).coerceAtLeast(1),
                onOptionSelected = { idx ->
                    val chosen = com.example.util.GlassSurfaceLevel.entries[idx]
                    UiPrefs.setGlassSurfaceLevel(context, chosen)
                    SparkHaptics.tick(context)
                },
                testTagPrefix = "sheet_glass_level"
            )
        }

        // Voice row in Performance & Features: "System voice" (default) and "Natural voice (coming soon)", disabled
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp)
                .testTag("sheet_voice_selection_row"),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Voice",
                fontFamily = PlusJakartaSans,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.5.sp,
                color = primaryText
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp)
                        .clip(RoundedCornerShape(50))
                        .background(if (isDark) Color(0xFF2563EB) else Color(0xFF0F172A))
                        .glassPress(onClick = {
                            UiPrefs.setVoiceType(context, "system")
                        })
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "System voice",
                        fontFamily = PlusJakartaSans,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.5.sp,
                        color = Color.White,
                        maxLines = 1
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1.35f)
                        .height(36.dp)
                        .clip(RoundedCornerShape(50))
                        .background(if (isDark) Color.White.copy(alpha = 0.06f) else Color(0xFFF1F5F9))
                        .border(1.dp, cardBorderColor, RoundedCornerShape(50))
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Natural voice (coming soon)",
                        fontFamily = PlusJakartaSans,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.sp,
                        color = secondaryText.copy(alpha = 0.65f),
                        maxLines = 1
                    )
                }
            }
        }

        // Unified Step 7 Animations row (replaces scattered Lite Glass / Reduce Motion / Haptics toggles)
        var showAnimationsSheet by remember { mutableStateOf(false) }
        val selectedMotionMode by com.example.ui.screens.customize.CustomizeMotionManager.selectedMode.collectAsState()
        val resolvedMotionTier = com.example.ui.screens.customize.rememberActiveCustomizeMotionTier()
        val currentMotionLevelLabel = if (selectedMotionMode == com.example.ui.screens.customize.CustomizeMotionMode.AUTO) {
            "Auto (${resolvedMotionTier.label})"
        } else {
            selectedMotionMode.label
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(if (isDark) Color.White.copy(alpha = 0.05f) else Color.Black.copy(alpha = 0.04f))
                .glassPress(
                    pressedScale = 0.97f,
                    onClick = {
                        SparkHaptics.tick(context)
                        showAnimationsSheet = true
                    }
                )
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .testTag("liquid_glass_animations_row"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Outlined.MotionPhotosOff,
                    contentDescription = null,
                    tint = Color(0xFF38BDF8),
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = "Animations",
                    fontFamily = PlusJakartaSans,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.5.sp,
                    color = primaryText
                )
            }
            Text(
                text = "$currentMotionLevelLabel ›",
                fontFamily = PlusJakartaSans,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                color = secondaryText
            )
        }

        if (showAnimationsSheet) {
            com.example.ui.screens.customize.CustomizeMotionSettingsSheet(
                onDismiss = { showAnimationsSheet = false }
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Hardware Diagnostics Panel
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color.White.copy(alpha = 0.05f))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Speed,
                    contentDescription = null,
                    tint = Color(0xFF4ADE80),
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "Target: 60 FPS Layer",
                    fontFamily = PlusJakartaSans,
                    fontSize = 11.5.sp,
                    color = Color.White.copy(alpha = 0.78f)
                )
            }

            Text(
                text = if (isBatterySaver) "Battery Saver: ON" else if (isLowRam) "Low RAM Mode" else "Optimal Hardware",
                fontFamily = PlusJakartaSans,
                fontSize = 11.sp,
                color = if (isBatterySaver || isLowRam) Color(0xFFFBBF24) else Color(0xFF38BDF8)
            )
        }

        // Debug-only "Overlay self-test" row that shows and dismisses ComposeOverlayHost 20 times
        if (BuildConfig.DEBUG) {
            Spacer(modifier = Modifier.height(10.dp))
            var selfTestReport by remember { mutableStateOf<OverlaySelfTestReport?>(null) }
            var selfTestProgress by remember { mutableIntStateOf(0) }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.05f))
                    .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .testTag("settings_overlay_self_test_row"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                    Text(
                        text = "Overlay self-test",
                        fontFamily = PlusJakartaSans,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.5.sp,
                        color = Color.White
                    )
                    val statusLine = when {
                        selfTestReport != null -> {
                            val r = selfTestReport!!
                            if (r.passed) {
                                "PASS (${r.completedCycles}/${r.totalCycles}) • 4 owners verified • detached"
                            } else {
                                "FAIL (${r.completedCycles}/${r.totalCycles}): ${r.failureMessage ?: "Error"}"
                            }
                        }
                        selfTestProgress > 0 -> "Running $selfTestProgress/20..."
                        else -> "Show & dismiss ComposeOverlayHost 20 times"
                    }
                    Text(
                        text = statusLine,
                        fontFamily = PlusJakartaSans,
                        fontSize = 11.5.sp,
                        color = when {
                            selfTestReport?.passed == true -> Color(0xFF4ADE80)
                            selfTestReport != null -> Color(0xFFF87171)
                            else -> Color.White.copy(alpha = 0.65f)
                        }
                    )
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF38BDF8).copy(alpha = 0.20f))
                        .border(1.dp, Color(0xFF38BDF8).copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                        .glassPress(
                            onClick = {
                                SparkHaptics.tick(context)
                                selfTestProgress = 0
                                selfTestReport = OverlaySelfTestRunner.runSelfTestCycles(
                                    context = context,
                                    cycles = 20,
                                    onCycleProgress = { cycle -> selfTestProgress = cycle }
                                )
                            }
                        )
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .testTag("settings_overlay_self_test_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Run 20x",
                        fontFamily = PlusJakartaSans,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        color = Color(0xFF38BDF8)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            var showShapeGallery by remember { mutableStateOf(false) }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.05f))
                    .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .testTag("settings_shape_gallery_row"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                    Text(
                        text = "Shape Gallery & Inspector",
                        fontFamily = PlusJakartaSans,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.5.sp,
                        color = Color.White
                    )
                    Text(
                        text = "Inspect corners, leaks & 1.5dp red outline at 3 sizes",
                        fontFamily = PlusJakartaSans,
                        fontSize = 11.5.sp,
                        color = Color(0xFF94A3B8)
                    )
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF38BDF8).copy(alpha = 0.20f))
                        .border(1.dp, Color(0xFF38BDF8).copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                        .glassPress(
                            onClick = {
                                SparkHaptics.tick(context)
                                showShapeGallery = true
                            }
                        )
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .testTag("open_shape_gallery_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Inspect",
                        fontFamily = PlusJakartaSans,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        color = Color(0xFF38BDF8)
                    )
                }
            }

            if (showShapeGallery) {
                Dialog(
                    onDismissRequest = { showShapeGallery = false },
                    properties = DialogProperties(usePlatformDefaultWidth = false)
                ) {
                    ShapeGalleryScreen(onDismiss = { showShapeGallery = false })
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
    }
}
