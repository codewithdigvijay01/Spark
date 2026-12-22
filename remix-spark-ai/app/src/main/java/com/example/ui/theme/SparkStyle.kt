package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Shared foundation for Material, the legacy token adapter and new Spark surfaces. */
object SparkStyle {
    val Ivory = Color(0xFFFBFBFC)
    val Paper = Color.White
    val Tint = Color(0xFFF0F0F2)
    val TintPressed = Color(0xFFE7E7EA)
    val Line = Color(0xFFEAEAED)
    val Ink = Color(0xFF17171A)
    val Muted = Color(0xFF64646B)
    val Coral = Color(0xFFE7653D)
    val CoralText = Color(0xFFAA4022)
    val Night = Color(0xFF141416)
    val Charcoal = Color(0xFF1F2127)
    val NightTint = Color(0xFF2A2B30)
    val NightLine = Color(0xFF35363A)
    val Snow = Color(0xFFF6F4EF)
    val Mist = Color(0xFFB4B3B2)
    val Apricot = Color(0xFFFF986D)
    val pageInset = 19.dp
    val icon = 23.dp
    val touch = 48.dp
    val panel = RoundedCornerShape(23.dp)
    val pill = RoundedCornerShape(50)
    val title = TextStyle(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.45).sp)
    val row = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.25).sp)
    val hint = TextStyle(fontSize = 13.sp, lineHeight = 18.sp)
    const val moveMs = 190
}
val SparkTokens.brand get() = if (isDark) SparkStyle.Apricot else SparkStyle.Coral
val SparkTokens.accentInk get() = if (isDark) SparkStyle.Apricot else SparkStyle.CoralText
