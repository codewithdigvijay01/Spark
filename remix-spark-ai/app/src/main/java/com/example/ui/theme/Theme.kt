package com.example.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.example.util.UiPrefs

/**
 * PART A: ThemeMode — Light (default), Dark, System.
 * Saved in DataStore via UiPrefs, applied instantly with a 350ms crossfade, no restart.
 */
enum class ThemeMode(val storageKey: String, val label: String) {
    LIGHT("light", "Light"),
    DARK("dark", "Dark"),
    SYSTEM("system", "System");

    companion object {
        fun fromKey(key: String?): ThemeMode =
            entries.firstOrNull { it.storageKey.equals(key, ignoreCase = true) } ?: LIGHT
    }
}

/**
 * PART A: Sealed token structure that holds Light and Dark (blue) now,
 * and is extensible for a third palette (DarkBlack) later.
 */
@Immutable
sealed class SparkTokens(
    val id: String,
    val isDark: Boolean,
    val bg: Color,
    val bgEnd: Color,
    val glass: Color,
    val glassBorder: Color,
    val hairline: Color,
    val text: Color,
    val secondary: Color,
    val tertiary: Color,
    val accentStart: Color,
    val accentEnd: Color,
    val tintStart: Color,
    val tintEnd: Color,
    val tintIcon: Color,
    val star: Color,
    val danger: Color,
    val crescentInner: Color,
    val crescentOuter: Color,
    val crescentEdgeArc: Color,
    val shadowColor: Color
) {
    val bgStart: Color
        get() = bg

    val bgGradient: Brush
        get() = Brush.verticalGradient(listOf(bg, bgEnd))

    val accentGradient: Brush
        get() = Brush.linearGradient(listOf(accentStart, accentEnd))

    val userBubbleStart: Color
        get() = SparkStyle.Coral

    val userBubbleEnd: Color
        get() = SparkStyle.CoralText

    val userBubbleText: Color
        get() = Color.White

    val userBubbleGradient: Brush
        get() = Brush.linearGradient(listOf(userBubbleStart, userBubbleEnd))

    val tintGradient: Brush
        get() = Brush.linearGradient(listOf(tintStart, tintEnd))

    // Spark Design System 2.0 solid surface tokens (unified bg-app #F6F4EF light / deep graphite dark)
    val iosBackground: Color
        get() = if (isDark) SparkStyle.Night else SparkStyle.Ivory

    val iosSecondarySurface: Color
        get() = if (isDark) SparkStyle.NightTint else SparkStyle.Tint

    val iosPrimaryText: Color
        get() = if (isDark) SparkStyle.Snow else SparkStyle.Ink

    val iosSecondaryText: Color
        get() = if (isDark) SparkStyle.Mist else SparkStyle.Muted

    val iosBorders: Color
        get() = if (isDark) SparkStyle.NightLine else SparkStyle.Line

    val iosInputBackground: Color
        get() = if (isDark) SparkStyle.Charcoal else SparkStyle.Paper

    val iosSubtleShadow: Color
        get() = if (isDark) Color(0x40000000) else Color(0x14000000)

    val iosActiveIcon: Color
        get() = if (isDark) SparkStyle.Snow else SparkStyle.Ink

    val iosFocusBorder: Color
        get() = if (isDark) Color(0xFF424654) else Color(0x2E141416)

    data object Light : SparkTokens(
        id = "light",
        isDark = false,
        bg = SparkStyle.Ivory,
        bgEnd = SparkStyle.Ivory,
        glass = SparkStyle.Paper,
        glassBorder = SparkStyle.Line,
        hairline = SparkStyle.Line,
        text = SparkStyle.Ink,
        secondary = SparkStyle.Muted,
        tertiary = Color(0xFF7D808A),
        accentStart = SparkStyle.CoralText,
        accentEnd = SparkStyle.Coral,
        tintStart = SparkStyle.Tint,
        tintEnd = SparkStyle.TintPressed,
        tintIcon = SparkStyle.Ink,
        star = Color(0xFFF59E0B),
        danger = Color(0xFFFF3B30),
        crescentInner = SparkStyle.Tint,
        crescentOuter = SparkStyle.Paper,
        crescentEdgeArc = SparkStyle.Paper,
        shadowColor = Color(0x14000000)
    )

    /**
     * Legacy identifier kept for binary/source compatibility; mapped to pure neutral OLED Dark
     * so no screen ever reverts to the old blue theme.
     */
    data object DarkBlue : SparkTokens(
        id = "dark_black",
        isDark = true,
        bg = Color(0xFF000000),
        bgEnd = Color(0xFF000000),
        glass = Color(0xFF141417),
        glassBorder = Color(0xFF242428),
        hairline = Color(0xFF242428),
        text = Color(0xFFF5F5F7),
        secondary = Color(0xFF9A9AA3),
        tertiary = Color(0xFF6B6B73),
        accentStart = SparkStyle.Apricot,
        accentEnd = SparkStyle.Coral,
        tintStart = Color(0xFF1C1C20),
        tintEnd = Color(0xFF141417),
        tintIcon = Color(0xFFF5F5F7),
        star = Color(0xFFF7C948),
        danger = Color(0xFFFF453A),
        crescentInner = Color(0xFF0C0C0E),
        crescentOuter = Color(0xFF000000),
        crescentEdgeArc = Color(0x1FFFFFFF),
        shadowColor = Color(0xFF000000)
    )

    /**
     * Pure OLED Dark Mode palette:
     * - Pure black #000000 canvas
     * - Neutral obsidian/charcoal elevated cards (#141417 / #1C1C20)
     * - Subtle hairline dividers (#242428 / white 10%)
     * - High-contrast crisp text (#F5F5F7) and neutral muted gray (#9A9AA3)
     */
    data object DarkBlack : SparkTokens(
        id = "dark_black",
        isDark = true,
        bg = Color(0xFF000000),
        bgEnd = Color(0xFF000000),
        glass = Color(0xFF141417),
        glassBorder = Color(0xFF242428),
        hairline = Color(0xFF242428),
        text = Color(0xFFF5F5F7),
        secondary = Color(0xFF9A9AA3),
        tertiary = Color(0xFF6B6B73),
        accentStart = SparkStyle.Apricot,
        accentEnd = SparkStyle.Coral,
        tintStart = Color(0xFF1C1C20),
        tintEnd = Color(0xFF141417),
        tintIcon = Color(0xFFF5F5F7),
        star = Color(0xFFF7C948),
        danger = Color(0xFFFF453A),
        crescentInner = Color(0xFF0C0C0E),
        crescentOuter = Color(0xFF000000),
        crescentEdgeArc = Color(0x1FFFFFFF),
        shadowColor = Color(0xFF000000)
    )

    /**
     * Animated snapshot of tokens used during the 350ms theme crossfade.
     */
    class Animated(
        id: String,
        isDark: Boolean,
        bg: Color,
        bgEnd: Color,
        glass: Color,
        glassBorder: Color,
        hairline: Color,
        text: Color,
        secondary: Color,
        tertiary: Color,
        accentStart: Color,
        accentEnd: Color,
        tintStart: Color,
        tintEnd: Color,
        tintIcon: Color,
        star: Color,
        danger: Color,
        crescentInner: Color,
        crescentOuter: Color,
        crescentEdgeArc: Color,
        shadowColor: Color,
        val darkProgress: Float = if (isDark) 1f else 0f
    ) : SparkTokens(
        id = id,
        isDark = isDark,
        bg = bg,
        bgEnd = bgEnd,
        glass = glass,
        glassBorder = glassBorder,
        hairline = hairline,
        text = text,
        secondary = secondary,
        tertiary = tertiary,
        accentStart = accentStart,
        accentEnd = accentEnd,
        tintStart = tintStart,
        tintEnd = tintEnd,
        tintIcon = tintIcon,
        star = star,
        danger = danger,
        crescentInner = crescentInner,
        crescentOuter = crescentOuter,
        crescentEdgeArc = crescentEdgeArc,
        shadowColor = shadowColor
    )

    companion object {
        fun forMode(mode: ThemeMode, isSystemDark: Boolean): SparkTokens {
            val useDark = when (mode) {
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
                ThemeMode.SYSTEM -> isSystemDark
            }
            return if (useDark) DarkBlack else Light
        }
    }
}

val LocalSparkTokens = compositionLocalOf<SparkTokens> { SparkTokens.Light }
val LocalThemeMode = compositionLocalOf { ThemeMode.LIGHT }

/**
 * Resolves the target SparkTokens from ThemeMode and animates every color with a 350ms crossfade.
 */
@Composable
fun rememberAnimatedSparkTokens(
    targetTokens: SparkTokens
): SparkTokens.Animated {
    val spec = tween<Color>(durationMillis = 350, easing = FastOutSlowInEasing)
    val floatSpec = tween<Float>(durationMillis = 350, easing = FastOutSlowInEasing)

    val bg by animateColorAsState(targetTokens.bg, spec, label = "tok_bg")
    val bgEnd by animateColorAsState(targetTokens.bgEnd, spec, label = "tok_bg_end")
    val glass by animateColorAsState(targetTokens.glass, spec, label = "tok_glass")
    val glassBorder by animateColorAsState(targetTokens.glassBorder, spec, label = "tok_glass_border")
    val hairline by animateColorAsState(targetTokens.hairline, spec, label = "tok_hairline")
    val text by animateColorAsState(targetTokens.text, spec, label = "tok_text")
    val secondary by animateColorAsState(targetTokens.secondary, spec, label = "tok_secondary")
    val tertiary by animateColorAsState(targetTokens.tertiary, spec, label = "tok_tertiary")
    val accentStart by animateColorAsState(targetTokens.accentStart, spec, label = "tok_accent_start")
    val accentEnd by animateColorAsState(targetTokens.accentEnd, spec, label = "tok_accent_end")
    val tintStart by animateColorAsState(targetTokens.tintStart, spec, label = "tok_tint_start")
    val tintEnd by animateColorAsState(targetTokens.tintEnd, spec, label = "tok_tint_end")
    val tintIcon by animateColorAsState(targetTokens.tintIcon, spec, label = "tok_tint_icon")
    val star by animateColorAsState(targetTokens.star, spec, label = "tok_star")
    val danger by animateColorAsState(targetTokens.danger, spec, label = "tok_danger")
    val crescentInner by animateColorAsState(targetTokens.crescentInner, spec, label = "tok_crescent_in")
    val crescentOuter by animateColorAsState(targetTokens.crescentOuter, spec, label = "tok_crescent_out")
    val crescentEdgeArc by animateColorAsState(targetTokens.crescentEdgeArc, spec, label = "tok_crescent_arc")
    val shadowColor by animateColorAsState(targetTokens.shadowColor, spec, label = "tok_shadow")
    val darkProgress by animateFloatAsState(
        targetValue = if (targetTokens.isDark) 1f else 0f,
        animationSpec = floatSpec,
        label = "tok_dark_progress"
    )

    return remember(
        targetTokens.id,
        targetTokens.isDark,
        bg,
        bgEnd,
        glass,
        glassBorder,
        hairline,
        text,
        secondary,
        tertiary,
        accentStart,
        accentEnd,
        tintStart,
        tintEnd,
        tintIcon,
        star,
        danger,
        crescentInner,
        crescentOuter,
        crescentEdgeArc,
        shadowColor,
        darkProgress
    ) {
        SparkTokens.Animated(
            id = targetTokens.id,
            isDark = targetTokens.isDark,
            bg = bg,
            bgEnd = bgEnd,
            glass = glass,
            glassBorder = glassBorder,
            hairline = hairline,
            text = text,
            secondary = secondary,
            tertiary = tertiary,
            accentStart = accentStart,
            accentEnd = accentEnd,
            tintStart = tintStart,
            tintEnd = tintEnd,
            tintIcon = tintIcon,
            star = star,
            danger = danger,
            crescentInner = crescentInner,
            crescentOuter = crescentOuter,
            crescentEdgeArc = crescentEdgeArc,
            shadowColor = shadowColor,
            darkProgress = darkProgress
        )
    }
}

private val SparkDarkColorScheme = darkColorScheme(
    primary = SparkStyle.Apricot,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF1C1C20),
    onPrimaryContainer = Color(0xFFF5F5F7),
    secondary = Color(0xFF8E8E93),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF141417),
    onSecondaryContainer = Color(0xFFF5F5F7),
    tertiary = Color(0xFF38BDF8),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFF141417),
    onTertiaryContainer = Color(0xFFE5E7EB),
    background = Color(0xFF000000),
    onBackground = Color(0xFFF5F5F7),
    surface = Color(0xFF000000),
    onSurface = Color(0xFFF5F5F7),
    surfaceVariant = Color(0xFF141417),
    onSurfaceVariant = Color(0xFF9A9AA3),
    surfaceTint = Color(0xFF141417),
    outline = Color(0xFF2C2C32),
    outlineVariant = Color(0xFF242428)
)

private val SparkLightColorScheme = lightColorScheme(
    primary = SparkStyle.CoralText,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE6D9),
    onPrimaryContainer = Color(0xFF762A15),
    secondary = Color(0xFF6B6E76),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFF5F5F7),
    onSecondaryContainer = Color(0xFF111114),
    tertiary = Color(0xFF0891B2),
    onTertiary = Color.White,
    background = SparkStyle.Ivory,
    onBackground = SparkStyle.Ink,
    surface = SparkStyle.Paper,
    onSurface = SparkStyle.Ink,
    surfaceVariant = SparkStyle.Tint,
    onSurfaceVariant = SparkStyle.Muted,
    surfaceTint = SparkStyle.Tint,
    outline = Color(0xFFD8D8DF),
    outlineVariant = SparkStyle.Line
)

/**
 * SparkTheme: Provides LocalSparkTokens (with 350ms animated crossfade) and LocalThemeMode
 * while preserving MaterialTheme for all existing screens.
 */
@Composable
fun SparkTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    LaunchedEffect(context) {
        UiPrefs.init(context)
        SparkTypographyStore.init(context)
    }
    val uiPrefs by UiPrefs.stateFlow.collectAsState()
    val typographyConfig by SparkTypographyStore.config.collectAsState()
    val themeMode = uiPrefs.themeMode
    val isSystemDark = isSystemInDarkTheme()
    val targetSparkTokens = SparkTokens.forMode(themeMode, isSystemDark)
    val animatedTokens = rememberAnimatedSparkTokens(targetSparkTokens)
    val activeAccent = remember(uiPrefs.accentStyle) {
        SparkAccent.fromKey(uiPrefs.accentStyle)
    }
    val dynamicTypography = remember(typographyConfig) {
        typographyConfig.toMaterialTypography()
    }

    val colorScheme = if (targetSparkTokens.isDark || darkTheme) SparkDarkColorScheme else SparkLightColorScheme

    CompositionLocalProvider(
        LocalThemeMode provides themeMode,
        LocalSparkTokens provides animatedTokens,
        LocalSparkAccent provides activeAccent,
        LocalSparkTypography provides typographyConfig
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = dynamicTypography,
            shapes = Shapes,
            content = content
        )
    }
}

// Backwards-compatible alias for template references
@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = false,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    SparkTheme(darkTheme = darkTheme, content = content)
}
