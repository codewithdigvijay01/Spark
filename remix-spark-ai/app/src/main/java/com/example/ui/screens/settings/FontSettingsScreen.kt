package com.example.ui.screens.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.LocalSparkAccent
import com.example.ui.theme.LocalSparkTokens
import com.example.ui.theme.SparkFontChoice
import com.example.ui.theme.SparkTokens
import com.example.ui.theme.SparkTypographyConfig
import com.example.ui.theme.SparkTypographyStore
import com.example.ui.theme.SparkWeightPreference
import com.example.util.SparkHaptics
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Dedicated Font & Typography Settings screen inside Settings.
 * Supports:
 * - Font family selector (Spark Sans default + Inter + Plus Jakarta Sans + Outfit + System)
 * - Live UI preview & Live Chat Output preview (English + Devanagari Hindi + Code block)
 * - 5 independent persisted typography profiles:
 *   1. Application UI
 *   2. Chat user messages
 *   3. AI response content
 *   4. Headings & section labels
 *   5. Code blocks
 * - Weight preference & restrained oblique visual accents toggle
 * - Reset to Default action
 */
@Composable
fun FontSettingsScreen(
    tokens: SparkTokens = LocalSparkTokens.current,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val accent = LocalSparkAccent.current
    val config by SparkTypographyStore.config.collectAsState()
    var showResetBanner by remember { mutableStateOf(false) }

    val bgColor = if (tokens.isDark) Color(0xFF000000) else Color(0xFFF6F7F9)
    val cardColor = if (tokens.isDark) Color(0xFF141417) else Color(0xFFFFFFFF)
    val surfaceMuted = if (tokens.isDark) Color(0xFF1C1C22) else Color(0xFFF2F3F6)
    val borderColor = if (tokens.isDark) Color(0xFF26262E) else Color(0xFFE6E6EC)
    val accentColor = accent.fillColor(tokens.isDark)
    val onAccentColor = accent.onFillColor(tokens.isDark)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(bgColor)
            .statusBarsPadding()
            .testTag("font_settings_screen")
    ) {
        // Top Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = {
                        SparkHaptics.tick(context)
                        onBack()
                    },
                    modifier = Modifier.testTag("font_settings_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Back",
                        tint = tokens.text
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Column {
                    Text(
                        text = "Font & Typography",
                        style = config.sectionHeading,
                        color = tokens.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = config.fontChoice.displayName,
                        style = config.uiSecondary,
                        color = tokens.secondary
                    )
                }
            }

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(100.dp))
                    .background(surfaceMuted)
                    .border(1.dp, borderColor, RoundedCornerShape(100.dp))
                    .clickable {
                        SparkHaptics.tick(context)
                        SparkTypographyStore.resetToDefault(context)
                        showResetBanner = true
                    }
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .testTag("font_settings_reset_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.RestartAlt,
                    contentDescription = "Reset typography defaults",
                    tint = tokens.text,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "Reset",
                    style = config.uiLabel,
                    color = tokens.text
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 6.dp,
                bottom = 110.dp
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (showResetBanner) {
                item(key = "reset_banner") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(accentColor.copy(alpha = if (tokens.isDark) 0.16f else 0.10f))
                            .border(1.dp, accentColor.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                            .testTag("font_settings_reset_confirmation"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Restored Spark Sans defaults across all 5 typography profiles.",
                            style = config.uiSecondary,
                            color = tokens.text,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "Dismiss",
                            style = config.uiLabel,
                            color = accentColor,
                            modifier = Modifier
                                .clickable { showResetBanner = false }
                                .padding(start = 10.dp)
                        )
                    }
                }
            }

            // 1. Live Chat Output Preview (English + Hindi + Code)
            item(key = "chat_preview") {
                FontSectionHeader("CHAT OUTPUT PREVIEW", config, tokens)
                Spacer(modifier = Modifier.height(8.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(cardColor)
                        .border(1.dp, borderColor, RoundedCornerShape(20.dp))
                        .padding(16.dp)
                        .testTag("font_preview_chat_card"),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Simulated User Bubble
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.CenterEnd
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(18.dp))
                                .background(if (tokens.isDark) Color(0xFF23252C) else Color(0xFFF1F2F6))
                                .padding(horizontal = 14.dp, vertical = 9.dp)
                        ) {
                            Text(
                                text = "Explain Kotlin Flow in brief · हिंदी में एक लाइन भी जोड़ो",
                                style = config.userMessage,
                                color = tokens.text
                            )
                        }
                    }

                    // Simulated AI Response with Heading + Compact Body + Hindi + Code Block
                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text(
                            text = "Asynchronous Streams with Flow",
                            style = config.sectionHeading,
                            color = tokens.text
                        )
                        Text(
                            text = "Kotlin Flow emits values sequentially without blocking threads. यह डेटा को सुरक्षित और स्मूथ तरीके से अपडेट करता है।",
                            style = config.aiResponseBody,
                            color = tokens.text
                        )
                        Text(
                            text = "Secondary metadata · Compact reading cadence (${formatSp(config.aiResponseSizeSp)})",
                            style = config.aiResponseSecondary,
                            color = tokens.secondary
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (tokens.isDark) Color(0xFF0D0E12) else Color(0xFFF6F7FA))
                                .border(1.dp, borderColor, RoundedCornerShape(12.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = "val updates = flow { emit(\"Spark Sans\") }",
                                style = config.codeBlock,
                                color = if (tokens.isDark) Color(0xFFE5EAF5) else Color(0xFF151821)
                            )
                        }
                    }
                }
            }

            // 2. Live UI Preview
            item(key = "ui_preview") {
                FontSectionHeader("INTERFACE PREVIEW", config, tokens)
                Spacer(modifier = Modifier.height(8.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(cardColor)
                        .border(1.dp, borderColor, RoundedCornerShape(20.dp))
                        .padding(16.dp)
                        .testTag("font_preview_ui_card"),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Main Heading Sample",
                        style = config.mainHeading,
                        color = tokens.text
                    )
                    Text(
                        text = "Refined upright UI typography for buttons, lists, and navigation.",
                        style = config.uiBody,
                        color = tokens.text
                    )
                    Text(
                        text = "Subtle visual accent line for calm moments",
                        style = config.accentSubtitle,
                        color = tokens.secondary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(100.dp))
                                .background(accentColor)
                                .padding(horizontal = 14.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = "Primary Action",
                                style = config.uiLabel,
                                color = onAccentColor
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(100.dp))
                                .background(surfaceMuted)
                                .border(1.dp, borderColor, RoundedCornerShape(100.dp))
                                .padding(horizontal = 14.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = "Secondary Pill",
                                style = config.uiLabel,
                                color = tokens.text
                            )
                        }
                    }
                }
            }

            // 3. Font Family Selector
            item(key = "font_family_selector") {
                FontSectionHeader("FONT FAMILY", config, tokens)
                Spacer(modifier = Modifier.height(8.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(cardColor)
                        .border(1.dp, borderColor, RoundedCornerShape(20.dp))
                ) {
                    SparkFontChoice.entries.forEachIndexed { index, choice ->
                        val isSelected = config.fontChoice == choice
                        val rowBg by animateColorAsState(
                            targetValue = if (isSelected) {
                                accentColor.copy(alpha = if (tokens.isDark) 0.14f else 0.08f)
                            } else {
                                Color.Transparent
                            },
                            animationSpec = tween(180),
                            label = "font_row_bg_${choice.storageKey}"
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(rowBg)
                                .clickable {
                                    SparkHaptics.tick(context)
                                    SparkTypographyStore.setFontChoice(context, choice)
                                    showResetBanner = false
                                }
                                .padding(horizontal = 16.dp, vertical = 14.dp)
                                .testTag("font_family_option_${choice.storageKey}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = choice.displayName,
                                        fontFamily = choice.resolveFontFamily(),
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 16.sp,
                                        color = tokens.text
                                    )
                                    if (choice == SparkFontChoice.SPARK_SANS) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(accentColor.copy(alpha = 0.14f))
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = "Default",
                                                style = config.uiLabel,
                                                fontSize = 11.sp,
                                                color = accentColor
                                            )
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = choice.subtitle,
                                    fontFamily = choice.resolveFontFamily(),
                                    fontSize = 13.sp,
                                    color = tokens.secondary
                                )
                                Text(
                                    text = choice.licenseNote,
                                    style = config.uiLabel,
                                    fontSize = 11.sp,
                                    color = tokens.tertiary
                                )
                            }
                            if (isSelected) {
                                Box(
                                    modifier = Modifier
                                        .size(26.dp)
                                        .clip(CircleShape)
                                        .background(accentColor),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Check,
                                        contentDescription = "Selected",
                                        tint = onAccentColor,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                        if (index < SparkFontChoice.entries.lastIndex) {
                            HorizontalDivider(
                                thickness = 0.6.dp,
                                color = borderColor,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                        }
                    }
                }
            }

            // 4. Weight & Style Preferences
            item(key = "weight_and_accent_style") {
                FontSectionHeader("WEIGHT & STYLING", config, tokens)
                Spacer(modifier = Modifier.height(8.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(cardColor)
                        .border(1.dp, borderColor, RoundedCornerShape(20.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = "Reading weight",
                        style = config.uiBody,
                        fontWeight = FontWeight.SemiBold,
                        color = tokens.text
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SparkWeightPreference.entries.forEach { weightPref ->
                            val selected = config.weightPreference == weightPref
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (selected) accentColor else surfaceMuted)
                                    .border(
                                        1.dp,
                                        if (selected) accentColor else borderColor,
                                        RoundedCornerShape(14.dp)
                                    )
                                    .clickable {
                                        SparkHaptics.tick(context)
                                        SparkTypographyStore.setWeightPreference(context, weightPref)
                                        showResetBanner = false
                                    }
                                    .padding(vertical = 12.dp)
                                    .testTag("font_weight_option_${weightPref.storageKey}"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = weightPref.label,
                                    fontFamily = config.primaryFontFamily,
                                    fontWeight = weightPref.emphasisWeight,
                                    fontSize = 14.sp,
                                    color = if (selected) onAccentColor else tokens.text
                                )
                            }
                        }
                    }

                    HorizontalDivider(thickness = 0.6.dp, color = borderColor)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(
                                text = "Subtle oblique accents",
                                style = config.uiBody,
                                fontWeight = FontWeight.Medium,
                                color = tokens.text
                            )
                            Text(
                                text = "Keeps all reading text upright; applies restrained oblique only to subtle quotes & micro-captions.",
                                style = config.uiSecondary,
                                color = tokens.secondary
                            )
                        }
                        Switch(
                            checked = config.subtleObliqueAccents,
                            onCheckedChange = { enabled ->
                                SparkHaptics.tick(context)
                                SparkTypographyStore.setSubtleObliqueAccents(context, enabled)
                                showResetBanner = false
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = onAccentColor,
                                checkedTrackColor = accentColor
                            ),
                            modifier = Modifier.testTag("font_oblique_accents_switch")
                        )
                    }
                }
            }

            // 5. Independent Typography Size Profiles (All 5 Profiles)
            item(key = "independent_profiles") {
                FontSectionHeader("INDEPENDENT TYPOGRAPHY PROFILES", config, tokens)
                Spacer(modifier = Modifier.height(8.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(cardColor)
                        .border(1.dp, borderColor, RoundedCornerShape(20.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    TypographyProfileSlider(
                        title = "1. Application UI",
                        subtitle = "Navigation, labels, settings, and sidebar",
                        valueLabel = formatSp(config.uiBodySizeSp),
                        value = config.uiBodySizeSp,
                        valueRange = SparkTypographyConfig.MIN_UI_BODY_SP..SparkTypographyConfig.MAX_UI_BODY_SP,
                        accentColor = accentColor,
                        tokens = tokens,
                        config = config,
                        sliderTag = "font_slider_ui_size",
                        onValueChange = {
                            SparkTypographyStore.setUiBodySize(context, roundHalf(it))
                            showResetBanner = false
                        }
                    )

                    HorizontalDivider(thickness = 0.6.dp, color = borderColor)

                    TypographyProfileSlider(
                        title = "2. Chat User Messages",
                        subtitle = "Your outgoing prompts and message bubbles",
                        valueLabel = formatSp(config.userMessageSizeSp),
                        value = config.userMessageSizeSp,
                        valueRange = SparkTypographyConfig.MIN_CHAT_SP..SparkTypographyConfig.MAX_CHAT_SP,
                        accentColor = accentColor,
                        tokens = tokens,
                        config = config,
                        sliderTag = "font_slider_user_message_size",
                        onValueChange = {
                            SparkTypographyStore.setUserMessageSize(context, roundHalf(it))
                            showResetBanner = false
                        }
                    )

                    HorizontalDivider(thickness = 0.6.dp, color = borderColor)

                    TypographyProfileSlider(
                        title = "3. AI Response Content",
                        subtitle = "Compact, balanced paragraphs and lists (default 15.5sp)",
                        valueLabel = formatSp(config.aiResponseSizeSp),
                        value = config.aiResponseSizeSp,
                        valueRange = SparkTypographyConfig.MIN_CHAT_SP..SparkTypographyConfig.MAX_CHAT_SP,
                        accentColor = accentColor,
                        tokens = tokens,
                        config = config,
                        sliderTag = "font_slider_ai_response_size",
                        onValueChange = {
                            SparkTypographyStore.setAiResponseSize(context, roundHalf(it))
                            showResetBanner = false
                        }
                    )

                    HorizontalDivider(thickness = 0.6.dp, color = borderColor)

                    TypographyProfileSlider(
                        title = "4. Headings & Section Labels",
                        subtitle = "Section ${formatSp(config.sectionHeadingSizeSp)} · Main ${formatSp(config.mainHeadingSizeSp)}",
                        valueLabel = "${(config.headingScale * 100f).roundToInt()}%",
                        value = config.headingScale,
                        valueRange = SparkTypographyConfig.MIN_HEADING_SCALE..SparkTypographyConfig.MAX_HEADING_SCALE,
                        accentColor = accentColor,
                        tokens = tokens,
                        config = config,
                        sliderTag = "font_slider_heading_scale",
                        onValueChange = {
                            SparkTypographyStore.setHeadingScale(context, (it * 50f).roundToInt() / 50f)
                            showResetBanner = false
                        }
                    )

                    HorizontalDivider(thickness = 0.6.dp, color = borderColor)

                    TypographyProfileSlider(
                        title = "5. Code Blocks",
                        subtitle = "JetBrains Mono monospace typography",
                        valueLabel = formatSp(config.codeSizeSp),
                        value = config.codeSizeSp,
                        valueRange = SparkTypographyConfig.MIN_CODE_SP..SparkTypographyConfig.MAX_CODE_SP,
                        accentColor = accentColor,
                        tokens = tokens,
                        config = config,
                        sliderTag = "font_slider_code_size",
                        onValueChange = {
                            SparkTypographyStore.setCodeSize(context, roundHalf(it))
                            showResetBanner = false
                        }
                    )
                }
            }

            // Footer License Transparency Note
            item(key = "font_license_note") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp)
                        .navigationBarsPadding(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.TextFields,
                        contentDescription = null,
                        tint = tokens.tertiary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Spark Sans pairs DM Sans with Noto Sans Devanagari, and JetBrains Mono for code — all bundled locally under SIL OFL 1.1 with Android system font scaling support.",
                        style = config.uiLabel,
                        fontStyle = FontStyle.Normal,
                        color = tokens.tertiary
                    )
                }
            }
        }
    }
}

@Composable
private fun FontSectionHeader(
    title: String,
    config: SparkTypographyConfig,
    tokens: SparkTokens
) {
    Text(
        text = title,
        style = config.sectionLabel,
        color = tokens.secondary,
        modifier = Modifier.padding(horizontal = 4.dp)
    )
}

@Composable
private fun TypographyProfileSlider(
    title: String,
    subtitle: String,
    valueLabel: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    accentColor: Color,
    tokens: SparkTokens,
    config: SparkTypographyConfig,
    sliderTag: String,
    onValueChange: (Float) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                Text(
                    text = title,
                    style = config.uiBody,
                    fontWeight = FontWeight.SemiBold,
                    color = tokens.text
                )
                Text(
                    text = subtitle,
                    style = config.uiSecondary,
                    color = tokens.secondary
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(accentColor.copy(alpha = if (tokens.isDark) 0.16f else 0.10f))
                    .padding(horizontal = 9.dp, vertical = 4.dp)
            ) {
                Text(
                    text = valueLabel,
                    style = config.uiLabel,
                    color = accentColor
                )
            }
        }

        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = accentColor,
                activeTrackColor = accentColor,
                inactiveTrackColor = tokens.hairline
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag(sliderTag)
        )
    }
}

private fun roundHalf(v: Float): Float = (v * 2f).roundToInt() / 2f

private fun formatSp(v: Float): String {
    return if (v % 1f == 0f) {
        "${v.toInt()}sp"
    } else {
        String.format(Locale.US, "%.1fsp", v)
    }
}
