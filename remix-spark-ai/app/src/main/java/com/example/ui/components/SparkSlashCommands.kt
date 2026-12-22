package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.InterFont

data class SlashCommand(
    val command: String,
    val label: String,
    val description: String,
    val icon: ImageVector
)

val AVAILABLE_SLASH_COMMANDS = listOf(
    SlashCommand("/think", "Deep Think", "Show step-by-step reasoning", Icons.Default.Psychology),
    SlashCommand("/memory", "Memory Vault", "Access neural profile memories", Icons.Default.AutoAwesome),
    SlashCommand("/canvas", "Live Canvas", "Render code into sandbox preview", Icons.Default.Code),
    SlashCommand("/quiz", "Practice Quiz", "Generate study questions with answers", Icons.Default.Quiz),
    SlashCommand("/research", "Deep Research", "Conduct comprehensive multi-source report", Icons.Default.Search),
    SlashCommand("/export", "Export Document", "Format as structured printable report", Icons.Default.Download)
)

@Composable
fun SparkSlashCommandBar(
    currentQuery: String,
    onSelectCommand: (SlashCommand) -> Unit,
    modifier: Modifier = Modifier,
    isDark: Boolean = false
) {
    val isSlashActive = currentQuery.startsWith("/") && !currentQuery.contains(" ")

    AnimatedVisibility(
        visible = isSlashActive,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier
    ) {
        val queryFilter = currentQuery.removePrefix("/").lowercase()
        val filtered = AVAILABLE_SLASH_COMMANDS.filter {
            it.command.contains(queryFilter) || it.label.lowercase().contains(queryFilter)
        }

        if (filtered.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (isDark) Color(0xF2141417) else Color(0xFFFFFFFF),
                shadowElevation = 8.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    filtered.forEach { cmd ->
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isDark) Color(0xFF222227) else Color(0xFFF5F5F7))
                                .clickable { onSelectCommand(cmd) }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = cmd.icon,
                                contentDescription = null,
                                tint = Color(0xFF3B82F6),
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Column {
                                Text(
                                    text = cmd.command,
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = if (isDark) Color.White else Color(0xFF0F172A)
                                )
                                Text(
                                    text = cmd.label,
                                    fontFamily = InterFont,
                                    fontSize = 10.sp,
                                    color = if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
