package com.example.ui.screens.settings

import com.example.ui.theme.SparkStyle
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.GlassLevel
import com.example.ui.components.GlassPopover
import com.example.ui.components.LocalHazeState
import com.example.ui.components.SparkSwitch
import com.example.ui.components.hazeEffect
import com.example.ui.components.rememberSparkGlassMode
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalSparkAccent
import com.example.ui.theme.LocalSparkTokens
import com.example.ui.theme.SparkAccent
import com.example.ui.theme.SparkTokens
import com.example.ui.theme.ThemeMode
import com.example.util.SparkHaptics
import com.example.util.glassPress

internal object SettingsPalette {
    val LightPageBg = SparkStyle.Ivory
    val LightCardBg = SparkStyle.Paper
    val LightBorder = SparkStyle.Line
    val LightTitle = SparkStyle.Ink
    val LightSecondary = SparkStyle.Muted
    val LightChevron = SparkStyle.Muted.copy(alpha = .65f)
    val DangerRed = Color(0xFFFF3B30)
}

@Composable
internal fun settingsPageModifier(
    tokens: SparkTokens,
    modifier: Modifier = Modifier
): Modifier {
    return if (tokens.isDark) {
        modifier.background(tokens.bgGradient)
    } else {
        modifier.background(SettingsPalette.LightPageBg)
    }
}

@Composable
internal fun SettingsSectionCaption(
    title: String,
    tokens: SparkTokens,
    modifier: Modifier = Modifier
) {
    Text(
        text = title,
        fontFamily = InterFont,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        color = if (tokens.isDark) tokens.secondary else SettingsPalette.LightSecondary,
        modifier = modifier.semantics { heading() }.padding(start = 8.dp, bottom = 8.dp)
    )
}

@Composable
internal fun SettingsCard(
    tokens: SparkTokens,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = SparkStyle.panel
    val cardBg = if (tokens.isDark) SparkStyle.Charcoal else SettingsPalette.LightCardBg
    val borderColor = if (tokens.isDark) SparkStyle.NightLine else SettingsPalette.LightBorder
    Column(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = if (tokens.isDark) 8.dp else 2.dp,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = if (tokens.isDark) 0.25f else 0.04f),
                spotColor = Color.Black.copy(alpha = if (tokens.isDark) 0.30f else 0.06f)
            )
            .clip(shape)
            .background(cardBg, shape)
            .border(1.dp, borderColor, shape),
        content = content
    )
}

@Composable
internal fun SettingsHairlineDivider(
    tokens: SparkTokens,
    indentStartDp: Int = 56
) {
    HorizontalDivider(
        modifier = Modifier.padding(start = indentStartDp.dp, end = 16.dp),
        thickness = 0.75.dp,
        color = if (tokens.isDark) Color.White.copy(alpha = 0.12f) else SettingsPalette.LightBorder
    )
}

@Composable
internal fun SettingsNavRow(
    icon: ImageVector,
    title: String,
    tokens: SparkTokens,
    modifier: Modifier = Modifier,
    valueText: String? = null,
    subtitle: String? = null,
    iconTint: Color? = null,
    titleColor: Color? = null,
    showChevron: Boolean = true,
    rowKey: String? = null,
    highlightedRowKey: String? = null,
    testTag: String? = null,
    trailingSwatch: Color? = null,
    onClick: (() -> Unit)? = null
) {
    val stacked = LocalDensity.current.fontScale > 1.08f || (valueText?.length ?: 0) > 12 || title.length > 16
    val context = LocalContext.current
    val accent = LocalSparkAccent.current
    val isHighlighted = rowKey != null && rowKey == highlightedRowKey
    val highlightBg by animateColorAsState(
        targetValue = if (isHighlighted) accent.softFill(tokens.isDark) else Color.Transparent,
        animationSpec = tween(durationMillis = 280),
        label = "settings_row_highlight"
    )
    val resolvedIconTint = iconTint ?: if (tokens.isDark) Color.White else SettingsPalette.LightTitle
    val resolvedTitleColor = titleColor ?: if (tokens.isDark) Color.White else SettingsPalette.LightTitle
    val resolvedSecondary = if (tokens.isDark) tokens.secondary else SettingsPalette.LightSecondary
    val resolvedChevron = if (tokens.isDark) tokens.tertiary else SettingsPalette.LightChevron

    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 60.dp)
            .background(highlightBg)
            .then(if (onClick == null) Modifier else Modifier.glassPress(
                pressedScale = .985f,
                onClick = { SparkHaptics.tick(context); onClick() }
            ))
            .padding(horizontal = 16.dp, vertical = 13.dp)
            .semantics(mergeDescendants = true) {
                if (onClick != null) role = Role.Button
                contentDescription = listOfNotNull(title, valueText, subtitle).joinToString(", ")
            }
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = resolvedIconTint,
            modifier = Modifier.size(SparkStyle.icon)
        )

        Spacer(modifier = Modifier.width(14.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                fontFamily = InterFont,
                fontWeight = FontWeight.Medium,
                fontSize = 16.sp,
                lineHeight = 20.sp,
                color = resolvedTitleColor
            )
            if (stacked && !valueText.isNullOrBlank()) {
                Text(valueText, style = SparkStyle.hint, color = resolvedSecondary)
            }
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Normal,
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    color = resolvedSecondary
                )
            }
        }

        if (trailingSwatch != null) {
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(14.dp)
                    .clip(CircleShape)
                    .background(trailingSwatch)
                    .border(
                        width = 0.75.dp,
                        color = if (tokens.isDark) Color.White.copy(alpha = 0.35f) else Color.Black.copy(alpha = 0.16f),
                        shape = CircleShape
                    )
            )
        }

        if (!stacked && !valueText.isNullOrBlank()) {
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = valueText,
                fontFamily = InterFont,
                fontWeight = FontWeight.Normal,
                fontSize = 14.5.sp,
                color = resolvedSecondary
            )
        }

        if (showChevron && onClick != null) {
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = resolvedChevron,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
internal fun SettingsToggleRow(
    icon: ImageVector,
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tokens: SparkTokens,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    enabled: Boolean = true,
    rowKey: String? = null,
    highlightedRowKey: String? = null,
    rowTestTag: String? = null,
    switchTestTag: String? = null
) {
    val context = LocalContext.current
    val accent = LocalSparkAccent.current
    val isHighlighted = rowKey != null && rowKey == highlightedRowKey
    val highlightBg by animateColorAsState(
        targetValue = if (isHighlighted) accent.softFill(tokens.isDark) else Color.Transparent,
        animationSpec = tween(durationMillis = 280),
        label = "settings_toggle_highlight"
    )
    val resolvedIconTint = if (tokens.isDark) Color.White else SettingsPalette.LightTitle
    val resolvedTitleColor = if (tokens.isDark) Color.White else SettingsPalette.LightTitle
    val resolvedSecondary = if (tokens.isDark) tokens.secondary else SettingsPalette.LightSecondary

    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 60.dp)
            .background(highlightBg)
            .clickable(enabled = enabled) {
                SparkHaptics.tick(context)
                onCheckedChange(!checked)
            }
            .padding(horizontal = 18.dp, vertical = 12.dp)
            .then(if (rowTestTag != null) Modifier.testTag(rowTestTag) else Modifier),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = resolvedIconTint.copy(alpha = if (enabled) 1f else 0.45f),
            modifier = Modifier.size(24.dp)
        )

        Spacer(modifier = Modifier.width(14.dp))

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                fontFamily = InterFont,
                fontWeight = FontWeight.Medium,
                fontSize = 16.sp,
                lineHeight = 20.sp,
                color = resolvedTitleColor.copy(alpha = if (enabled) 1f else 0.45f)
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Normal,
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    color = resolvedSecondary
                )
            }
        }

        SparkSwitch(
            checked = checked,
            onCheckedChange = {
                SparkHaptics.tick(context)
                onCheckedChange(it)
            },
            enabled = enabled,
            modifier = if (switchTestTag != null) Modifier.testTag(switchTestTag) else Modifier
        )
    }
}

@Composable
internal fun SettingsSubHeader(
    title: String,
    tokens: SparkTokens,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val buttonBg = if (tokens.isDark) Color.White.copy(alpha = 0.12f) else SettingsPalette.LightCardBg
    val buttonBorder = if (tokens.isDark) Color.White.copy(alpha = 0.18f) else SettingsPalette.LightBorder
    val titleColor = if (tokens.isDark) Color.White else SettingsPalette.LightTitle

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp)
            .padding(horizontal = 16.dp)
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                .glassPress(
                    pressedScale = 0.94f,
                    onClick = {
                        SparkHaptics.tick(context)
                        onBack()
                    }
                )
                .testTag("settings_sub_back_button"),
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .shadow(
                        elevation = if (tokens.isDark) 4.dp else 2.dp,
                        shape = CircleShape,
                        ambientColor = Color.Black.copy(alpha = 0.06f),
                        spotColor = Color.Black.copy(alpha = 0.08f)
                    )
                    .clip(CircleShape)
                    .background(buttonBg, CircleShape)
                    .border(1.dp, buttonBorder, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = titleColor,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Text(
            text = title,
            fontFamily = InterFont,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            lineHeight = 22.sp,
            letterSpacing = (-0.25).sp,
            color = titleColor,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 56.dp)
                .testTag("settings_sub_title")
        )
    }
}

/**
 * Floating "Search settings" glass pill docked above the bottom bar on the root Settings screen,
 * paired with a live grouped results card when the user enters a query.
 */
@Composable
internal fun FloatingSearchSettingsOverlay(
    query: String,
    onQueryChange: (String) -> Unit,
    results: List<SettingsSearchEntry>,
    tokens: SparkTokens,
    onSelectResult: (SettingsSearchEntry) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val hazeState = LocalHazeState.current
    val glassMode = rememberSparkGlassMode()
    val accent = LocalSparkAccent.current
    val pillTint = if (tokens.isDark) Color(0xEB141417) else Color(0xEBFFFFFF)
    val pillBorder = if (tokens.isDark) Color(0xFF26262B) else SettingsPalette.LightBorder
    val primaryText = if (tokens.isDark) Color(0xFFF5F5F7) else SettingsPalette.LightTitle
    val secondaryText = if (tokens.isDark) tokens.secondary else SettingsPalette.LightSecondary

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = com.example.ui.theme.SparkStyle.pageInset),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (query.isNotBlank()) {
            val resultsShape = RoundedCornerShape(24.dp)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(max = 280.dp)
                    .shadow(
                        elevation = 10.dp,
                        shape = resultsShape,
                        ambientColor = Color.Black.copy(alpha = 0.12f),
                        spotColor = Color.Black.copy(alpha = 0.14f)
                    )
                    .clip(resultsShape)
                    .then(
                        if (glassMode) {
                            Modifier.hazeEffect(
                                state = hazeState,
                                tintColor = pillTint,
                                level = GlassLevel.REGULAR,
                                blurRadius = 24.dp
                            )
                        } else {
                            Modifier.background(if (tokens.isDark) Color(0xF5141417) else Color(0xFAFFFFFF))
                        }
                    )
                    .border(1.dp, pillBorder, resultsShape)
                    .testTag("settings_search_results_card")
            ) {
                if (results.isEmpty()) {
                    Text(
                        text = "No matching settings for \"$query\"",
                        fontFamily = InterFont,
                        fontSize = 14.sp,
                        color = secondaryText,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 20.dp),
                        textAlign = TextAlign.Center
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(results, key = { it.id }) { entry ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 54.dp)
                                    .clickable {
                                        SparkHaptics.tick(context)
                                        onSelectResult(entry)
                                    }
                                    .padding(horizontal = 18.dp, vertical = 10.dp)
                                    .testTag("search_result_${entry.id}"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = entry.sectionLabel.uppercase(),
                                        fontFamily = InterFont,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 11.sp,
                                        letterSpacing = 0.5.sp,
                                        color = accent.linkColor(tokens.isDark)
                                    )
                                    Text(
                                        text = entry.title,
                                        fontFamily = InterFont,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 15.sp,
                                        color = primaryText
                                    )
                                }
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = secondaryText,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            HorizontalDivider(
                                thickness = 0.75.dp,
                                color = pillBorder.copy(alpha = 0.6f)
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
        }

        Box(Modifier.testTag("floating_search_settings_pill")) {
            com.example.ui.components.SparkSearchField(
                query, onQueryChange, com.example.util.sparkStrings().searchSettingsPlaceholder,
                inputTag = "search_settings_input", clearTag = "search_settings_clear"
            )
        }
    }
}

/**
 * Anchored popover for Appearance: System | Light (default) | Dark (Blue dark theme).
 * Never offers a separate "Black" theme option.
 */
@Composable
internal fun AppearancePopover(
    visible: Boolean,
    anchorBounds: IntRect?,
    currentMode: ThemeMode,
    isDark: Boolean,
    onSelect: (ThemeMode) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val accent = LocalSparkAccent.current
    val primaryText = if (isDark) Color.White else SettingsPalette.LightTitle
    val checkColor = accent.linkColor(isDark)

    GlassPopover(
        visible = visible,
        onDismiss = onDismiss,
        popoverId = "settings_appearance_popover",
        anchorBounds = anchorBounds,
        preferAbove = false,
        width = 210.dp,
        isLightTheme = !isDark,
        testTag = "settings_appearance_popover"
    ) {
        ThemeMode.entries.forEachIndexed { idx, mode ->
            val selected = mode == currentMode
            val icon = when (mode) {
                ThemeMode.SYSTEM -> Icons.Outlined.PhoneAndroid
                ThemeMode.LIGHT -> Icons.Outlined.LightMode
                ThemeMode.DARK -> Icons.Outlined.DarkMode
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable {
                        SparkHaptics.tick(context)
                        onSelect(mode)
                        onDismiss()
                    }
                    .padding(horizontal = 12.dp, vertical = 11.dp)
                    .testTag("appearance_option_${mode.storageKey}"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = primaryText,
                    modifier = Modifier.size(19.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = mode.label,
                    fontFamily = InterFont,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    fontSize = 15.sp,
                    color = primaryText,
                    modifier = Modifier.weight(1f)
                )
                if (selected) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "Selected",
                        tint = checkColor,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            if (idx < ThemeMode.entries.lastIndex) {
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = if (isDark) Color.White.copy(alpha = 0.10f) else SettingsPalette.LightBorder
                )
            }
        }
    }
}

/**
 * Anchored popover for the 10 Spark Accent Colours (dot + name + check).
 */
@Composable
internal fun AccentColourPopover(
    visible: Boolean,
    anchorBounds: IntRect?,
    currentAccent: SparkAccent,
    isDark: Boolean,
    onSelect: (SparkAccent) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val primaryText = if (isDark) Color.White else SettingsPalette.LightTitle
    val checkColor = currentAccent.linkColor(isDark)

    GlassPopover(
        visible = visible,
        onDismiss = onDismiss,
        popoverId = "settings_accent_popover",
        anchorBounds = anchorBounds,
        preferAbove = false,
        width = 232.dp,
        isLightTheme = !isDark,
        testTag = "settings_accent_popover"
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 360.dp)
        ) {
            SparkAccent.entries.forEachIndexed { idx, option ->
                val selected = option == currentAccent
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            SparkHaptics.tick(context)
                            onSelect(option)
                            onDismiss()
                        }
                        .padding(horizontal = 12.dp, vertical = 9.dp)
                        .testTag("accent_option_${option.storageKey}"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(option.swatchColor(isDark))
                            .border(
                                width = 0.75.dp,
                                color = if (isDark) Color.White.copy(alpha = 0.35f) else Color.Black.copy(alpha = 0.18f),
                                shape = CircleShape
                            )
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = option.label,
                        fontFamily = InterFont,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        fontSize = 15.sp,
                        color = primaryText,
                        modifier = Modifier.weight(1f)
                    )
                    if (selected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Selected",
                            tint = checkColor,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                if (idx < SparkAccent.entries.lastIndex) {
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = if (isDark) Color.White.copy(alpha = 0.08f) else SettingsPalette.LightBorder.copy(alpha = 0.7f)
                    )
                }
            }
        }
    }
}
