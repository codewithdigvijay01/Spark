package com.example.ui.theme

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * 10 curated live accent colours for Spark AI (Step 8).
 * - Black is default (`#0B0B0F` in Light, `#FFFFFF` with `#0B0B0F` foreground in Dark).
 * - Lime and Yellow use high-contrast dark text (`#0B0B0F`).
 * - Legacy keys `"monochrome"` -> BLACK, `"indigo"` -> PURPLE.
 */
enum class SparkAccent(
    val storageKey: String,
    val label: String,
    val lightFill: Color,
    val lightOnFill: Color,
    val darkFill: Color,
    val darkOnFill: Color,
    val lightLink: Color = lightFill,
    val darkLink: Color = darkFill
) {
    BLUE(
        storageKey = "blue",
        label = "Blue",
        lightFill = Color(0xFF007AFF),
        lightOnFill = Color.White,
        darkFill = Color(0xFF0A84FF),
        darkOnFill = Color.White
    ),
    CYAN(
        storageKey = "cyan",
        label = "Cyan",
        lightFill = Color(0xFF0891B2),
        lightOnFill = Color.White,
        darkFill = Color(0xFF22D3EE),
        darkOnFill = Color(0xFF0B0B0F)
    ),
    GREEN(
        storageKey = "green",
        label = "Green",
        lightFill = Color(0xFF16A34A),
        lightOnFill = Color.White,
        darkFill = Color(0xFF30D158),
        darkOnFill = Color(0xFF0B0B0F)
    ),
    LIME(
        storageKey = "lime",
        label = "Lime",
        lightFill = Color(0xFF84CC16),
        lightOnFill = Color(0xFF0B0B0F),
        darkFill = Color(0xFFA3E635),
        darkOnFill = Color(0xFF0B0B0F),
        lightLink = Color(0xFF4D7C0F),
        darkLink = Color(0xFFA3E635)
    ),
    YELLOW(
        storageKey = "yellow",
        label = "Yellow",
        lightFill = Color(0xFFFACC15),
        lightOnFill = Color(0xFF0B0B0F),
        darkFill = Color(0xFFFFD60A),
        darkOnFill = Color(0xFF0B0B0F),
        lightLink = Color(0xFFA16207),
        darkLink = Color(0xFFFFD60A)
    ),
    ORANGE(
        storageKey = "orange",
        label = "Orange",
        lightFill = Color(0xFFEA580C),
        lightOnFill = Color.White,
        darkFill = Color(0xFFFF9F0A),
        darkOnFill = Color(0xFF0B0B0F)
    ),
    PINK(
        storageKey = "pink",
        label = "Pink",
        lightFill = Color(0xFFEC4899),
        lightOnFill = Color.White,
        darkFill = Color(0xFFFF375F),
        darkOnFill = Color.White
    ),
    MAGENTA(
        storageKey = "magenta",
        label = "Magenta",
        lightFill = Color(0xFFD946EF),
        lightOnFill = Color.White,
        darkFill = Color(0xFFE879F9),
        darkOnFill = Color(0xFF0B0B0F)
    ),
    PURPLE(
        storageKey = "purple",
        label = "Purple",
        lightFill = Color(0xFF7C3AED),
        lightOnFill = Color.White,
        darkFill = Color(0xFFA855F7),
        darkOnFill = Color.White
    ),
    BLACK(
        storageKey = "black",
        label = "Black",
        lightFill = Color(0xFF0B0B0F),
        lightOnFill = Color.White,
        darkFill = Color.White,
        darkOnFill = Color(0xFF0B0B0F),
        lightLink = Color(0xFF0B0B0F),
        darkLink = Color.White
    );

    fun fillColor(isDark: Boolean): Color = if (isDark) darkFill else lightFill

    fun onFillColor(isDark: Boolean): Color = if (isDark) darkOnFill else lightOnFill

    fun linkColor(isDark: Boolean): Color = if (isDark) darkLink else lightLink

    fun swatchColor(isDark: Boolean): Color = fillColor(isDark)

    fun softFill(isDark: Boolean): Color = fillColor(isDark).copy(alpha = if (isDark) 0.22f else 0.12f)

    companion object {
        val DEFAULT: SparkAccent = BLACK

        fun fromKey(raw: String?): SparkAccent {
            return when (raw?.trim()?.lowercase()) {
                "blue" -> BLUE
                "cyan" -> CYAN
                "green" -> GREEN
                "lime" -> LIME
                "yellow" -> YELLOW
                "orange" -> ORANGE
                "pink" -> PINK
                "magenta" -> MAGENTA
                "purple", "indigo" -> PURPLE
                "black", "monochrome", null, "" -> BLACK
                else -> BLACK
            }
        }
    }
}

val LocalSparkAccent = compositionLocalOf { SparkAccent.DEFAULT }
