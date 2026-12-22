package com.example.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

// ====================================================================
// Core Theme Palette (User Specified)
// ====================================================================

// Pure OLED Black & Neutral Charcoal Surface Hierarchy
val BlackNavyVoid = Color(0xFF000000)      // Pure OLED black background
val BlackNavySurface = Color(0xFF0D0D0F)   // Base dark surface
val BlackNavyCard = Color(0xFF141417)      // Elevated dark card container
val BlackNavyElevated = Color(0xFF1E1E22)  // Dialog / elevated dark sheet
val BlackNavyBorder = Color(0xFF242428)    // Subtle structural hairline

// Refined Accents
val SparkBlue = Color(0xFF007AFF)          // Primary Spark Blue
val SparkPurple = Color(0xFF8B5CF6)        // Secondary Violet
val CyanGlow = Color(0xFF0A84FF)           // Dark-mode Spark Blue
val CyanGlowBright = Color(0xFF60A5FA)     // Highlight blue
val CyanGlowSubtle = Color(0x240A84FF)     // Soft subtle accent tint

// Functional Typography Colors
val TextWhite = Color(0xFFF5F5F7)          // High-contrast primary text
val TextMuted = Color(0xFF9A9AA3)          // Readable secondary body text
val TextFaint = Color(0xFF6B6B73)          // Muted labels and timestamps

// Glassmorphism Material Tokens (Neutral Frosted)
val GlassNavyBackground = Color(0xCC141417)  // Frosted translucent charcoal
val GlassCyanBorder = Color(0x24FFFFFF)      // Crisp neutral specular border
val GlassPurpleBorder = Color(0x28FFFFFF)    // Secondary neutral specular border
val GlassWhiteHighlight = Color(0x1AFFFFFF)  // Top-edge light reflection

// Glowing Gradients
val BluePurpleGlowGradient = Brush.linearGradient(
    colors = listOf(
        SparkBlue,    // Blue #3B82F6
        Color(0xFF7C3AED),
        SparkPurple   // Purple #A855F7
    )
)

val CyanBlueGlowGradient = Brush.linearGradient(
    colors = listOf(
        CyanGlow,
        SparkBlue
    )
)

val CyanAmbientGlow = Brush.radialGradient(
    colors = listOf(
        Color(0x3D22D3EE),
        Color(0x1A3B82F6),
        Color(0x00000000)
    )
)

// ====================================================================
// Backward-Compatibility Aliases
// ====================================================================
val VoidBlack = BlackNavyVoid
val DeepNavy = BlackNavySurface
val NavySurface = BlackNavyCard
val NavySurfaceElevated = BlackNavyElevated
val DarkNavyBorder = BlackNavyBorder
val NeonBlue = SparkBlue
val NeonPurple = SparkPurple
val NeonCyan = CyanGlow
val ElectricBlue = CyanGlow
val GlowViolet = SparkPurple
val TextPrimary = TextWhite
val TextSecondary = TextMuted
val TextTertiary = TextFaint
val GlassBackground = GlassNavyBackground
val GlassBorder = GlassCyanBorder
val SparkGlowGradient = BluePurpleGlowGradient
val SparkAmbientGlow = CyanAmbientGlow
