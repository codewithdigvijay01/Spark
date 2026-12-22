package com.example.ui.screens.customize

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.InterFont
import com.example.util.SparkHaptics

/**
 * Pure Light iOS-inspired design tokens shared across Customize hub & detail screens.
 */
object CustomizeColors {
    val MainBg = Color(0xFFFFFFFF)
    val GroupedBg = Color(0xFFF5F5F7)
    val CardBg = Color(0xFFFFFFFF)
    val PrimaryText = Color(0xFF111111)
    val SecondaryText = Color(0xFF737780)
    val ChevronTint = Color(0xFFC7C7CC)
    val HairlineBorder = Color(0xFFE5E5EA)
    val SparkBlue = Color(0xFF007AFF)

    // Distinct full-colour 24dp vector icon tints per Customize row
    val IconPlugins = Color(0xFF5856D6)
    val IconMemory = Color(0xFFFF2D55)
    val IconPersonality = Color(0xFFFF9500)
    val IconModes = Color(0xFF2563EB)
    val IconEmailCalendar = Color(0xFF007AFF)
    val IconContacts = Color(0xFF30B0C7)
    val IconWallet = Color(0xFF34C759)
    val IconPasswords = Color(0xFF5E5CE6)
    val IconLocation = Color(0xFF00C7BE)
    val IconVoice = Color(0xFFAF52DE)
    val IconPhoneControl = Color(0xFF34C759)
    val IconActivityPrivacy = Color(0xFF0F766E)
    val IconMotion = Color(0xFF6366F1)
}

/**
 * Alias palette object used by Step 6 motion, Spark Modes, and Activity & Privacy components.
 */
object CustomizePalette {
    val Background = CustomizeColors.GroupedBg
    val CardSurface = CustomizeColors.CardBg
    val CardBorder = CustomizeColors.HairlineBorder
    val Divider = CustomizeColors.HairlineBorder
    val PrimaryText = CustomizeColors.PrimaryText
    val SecondaryText = CustomizeColors.SecondaryText
    val ChevronTint = CustomizeColors.ChevronTint
    val AccentBlue = CustomizeColors.SparkBlue
}

/**
 * Feature flags gating Customize hub rows.
 */
object CustomizeFeatureFlags {
    const val ENABLE_PLUGINS = true
    const val ENABLE_MEMORY = true
    const val ENABLE_PERSONALITY = true
    const val ENABLE_MODES = true
    const val ENABLE_ASSISTANT_VOICE = true
    const val ENABLE_EMAIL_CALENDAR = true
    const val ENABLE_CONTACTS = true
    const val ENABLE_WALLET = true
    const val ENABLE_PASSWORDS = true
    const val ENABLE_LOCATION = true
    const val ENABLE_PHONE_CONTROL = true
    const val ENABLE_ACTIVITY_PRIVACY = true
    const val ENABLE_MOTION = true
}

/**
 * Rounded iOS-style white card (`24.dp` radius, hairline border, soft shadow) for custom content blocks.
 */
@Composable
fun CustomizeGroupCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(24.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .customizeUltraSpecular3DTilt()
            .shadow(
                elevation = 2.dp,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = 0.04f),
                spotColor = Color.Black.copy(alpha = 0.06f)
            )
            .clip(shape)
            .background(CustomizeColors.CardBg, shape)
            .border(0.75.dp, CustomizeColors.HairlineBorder, shape),
        content = content
    )
}

/**
 * Rounded iOS-style white card (`28.dp` radius, hairline border, soft shadow) that renders
 * hairline dividers (`#E5E5EA`) strictly between visible rows.
 */
@Composable
fun CustomizeCard(
    modifier: Modifier = Modifier,
    rows: List<(@Composable () -> Unit)?> = emptyList()
) {
    val visibleRows = rows.filterNotNull()
    if (visibleRows.isEmpty()) return

    val shape = RoundedCornerShape(28.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .customizeUltraSpecular3DTilt()
            .shadow(
                elevation = 2.dp,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = 0.04f),
                spotColor = Color.Black.copy(alpha = 0.06f)
            )
            .clip(shape)
            .background(CustomizeColors.CardBg, shape)
            .border(0.75.dp, CustomizeColors.HairlineBorder, shape)
    ) {
        visibleRows.forEachIndexed { index, rowContent ->
            rowContent()
            if (index < visibleRows.lastIndex) {
                HorizontalDivider(
                    modifier = Modifier.padding(start = 56.dp, end = 16.dp),
                    thickness = 0.75.dp,
                    color = CustomizeColors.HairlineBorder
                )
            }
        }
    }
}

/**
 * Reusable Pure Light navigation row inside a [CustomizeCard].
 * Features:
 * - 24dp full-colour vector icon with overshoot pop (`customizeIconOvershootPop`) and shared-element morph trigger
 * - Title + right-aligned `SlideCrossfadeValueText` (rolls numeric counts up and crossfades status strings)
 * - Minimum 48dp touch height and 0.97 spring press scale via `graphicsLayer`
 */
@Composable
fun CustomizeRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    valueText: String? = null,
    valueColor: Color = CustomizeColors.SecondaryText,
    showChevron: Boolean = true,
    enabled: Boolean = true,
    staggerIndex: Int = 0,
    testTag: String? = null
) {
    val context = LocalContext.current
    val tier = rememberResolvedCustomizeMotionTier()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val pressScale by animateFloatAsState(
        targetValue = if (isPressed && enabled && tier != ResolvedMotionTier.OFF) 0.97f else 1.0f,
        animationSpec = if (tier == ResolvedMotionTier.OFF) {
            tween(0)
        } else {
            CustomizeMotionSpec.snappySpring()
        },
        label = "customize_row_press_scale"
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .customizeUltraShaderRipple()
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
                alpha = if (enabled) 1f else 0.48f
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                onClick = {
                    SparkHaptics.tick(context)
                    if (testTag != null) {
                        CustomizeMotionManager.recordRowTapForSharedMorph(testTag)
                    }
                    onClick()
                }
            )
            .padding(horizontal = 18.dp, vertical = 14.dp)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = if (!valueText.isNullOrBlank()) "$title, $valueText" else title
            }
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier
                .size(24.dp)
                .customizeIconOvershootPop(index = staggerIndex, itemKey = testTag)
        )

        Spacer(modifier = Modifier.width(14.dp))

        Text(
            text = title,
            style = TextStyle(
                fontFamily = InterFont,
                fontWeight = FontWeight.Medium,
                fontSize = 16.sp,
                lineHeight = 20.sp,
                color = CustomizeColors.PrimaryText
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )

        if (!valueText.isNullOrBlank()) {
            Spacer(modifier = Modifier.width(8.dp))
            SlideCrossfadeValueText(
                text = valueText,
                color = valueColor,
                fontSizeSp = 15,
                fontWeight = FontWeight.Normal
            )
        }

        if (showChevron) {
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = CustomizeColors.ChevronTint,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/**
 * Reusable Pure Light settings row with optional leading 24dp icon, title, subtitle, and
 * Step 6A [StretchGlassSwitch] (glass-capsule thumb stretches on press and follows the finger).
 */
@Composable
fun SparkSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    iconTint: Color = CustomizeColors.PrimaryText,
    enabled: Boolean = true,
    testTag: String? = null
) {
    val context = LocalContext.current
    val tier = rememberResolvedCustomizeMotionTier()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val pressScale by animateFloatAsState(
        targetValue = if (isPressed && enabled && tier != ResolvedMotionTier.OFF) 0.985f else 1.0f,
        animationSpec = if (tier == ResolvedMotionTier.OFF) tween(0) else spring(dampingRatio = 0.76f, stiffness = 520f),
        label = "spark_switch_row_scale"
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .customizeUltraShaderRipple()
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
                alpha = if (enabled) 1f else 0.48f
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                onClick = {
                    SparkHaptics.tick(context)
                    onCheckedChange(!checked)
                }
            )
            .padding(horizontal = 18.dp, vertical = 12.dp)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(14.dp))
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = TextStyle(
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 16.sp,
                    lineHeight = 20.sp,
                    color = CustomizeColors.PrimaryText
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = TextStyle(
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Normal,
                        fontSize = 13.sp,
                        lineHeight = 17.sp,
                        color = CustomizeColors.SecondaryText
                    )
                )
            }
        }

        StretchGlassSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            testTag = testTag?.let { "${it}_switch" }
        )
    }
}

/**
 * Reusable Pure Light top header summary card for Customize detail sub-screens.
 * Uses [CustomizeMorphingHeaderIcon] so the tapped row icon shared-element-morphs into the detail header.
 */
@Composable
fun DetailHeaderCard(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    statusLabel: String? = null,
    statusTint: Color = CustomizeColors.SecondaryText,
    footerContent: (@Composable ColumnScope.() -> Unit)? = null
) {
    val shape = RoundedCornerShape(28.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = 2.dp,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = 0.04f),
                spotColor = Color.Black.copy(alpha = 0.06f)
            )
            .clip(shape)
            .background(CustomizeColors.CardBg, shape)
            .border(0.75.dp, CustomizeColors.HairlineBorder, shape)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CustomizeMorphingHeaderIcon(
                icon = icon,
                tint = iconTint,
                containerColor = iconTint.copy(alpha = 0.12f),
                size = 48.dp,
                iconSize = 24.dp
            )

            Spacer(modifier = Modifier.width(14.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = title,
                    style = TextStyle(
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        lineHeight = 22.sp,
                        color = CustomizeColors.PrimaryText
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!statusLabel.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(statusTint.copy(alpha = 0.12f))
                            .padding(horizontal = 10.dp, vertical = 3.dp)
                    ) {
                        SlideCrossfadeValueText(
                            text = statusLabel,
                            color = statusTint,
                            fontSizeSp = 12,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        Text(
            text = description,
            style = TextStyle(
                fontFamily = InterFont,
                fontWeight = FontWeight.Normal,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                color = CustomizeColors.SecondaryText
            )
        )

        if (footerContent != null) {
            Spacer(modifier = Modifier.height(2.dp))
            footerContent()
        }
    }
}
