package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.agent.InlineAgentTaskState
import com.example.data.ultrapro.BrowserSessionState
import com.example.data.ultrapro.BrowserSessionStatus
import com.example.data.ultrapro.DataAnalysisReport
import com.example.data.ultrapro.DataChartSpec
import com.example.data.ultrapro.ProjectGuardianReport
import com.example.data.ultrapro.RequirementStatus
import com.example.data.ultrapro.SparkEvaluationReport
import com.example.data.ultrapro.SparkSpecMap
import com.example.data.ultrapro.TimeMachineTraceSummary
import com.example.ui.theme.InterFont
import java.util.Locale

/**
 * Compact, progressive-disclosure inline UI sections for the 10 Ultra Pro capabilities.
 * Rendered directly inside [SparkInlineAgentCard] with solid surfaces, 48dp minimum interactive
 * targets, and all detail drawers collapsed by default to keep the chat stream clean.
 */
@Composable
fun SparkUltraProInlineSections(
    task: InlineAgentTaskState,
    cardBorder: Color,
    subtleSurfaceBg: Color,
    textPrimary: Color,
    textSecondary: Color,
    accentColor: Color,
    emerald: Color,
    amber: Color,
    onBrowserTakeover: () -> Unit = {},
    onBrowserResume: () -> Unit = {},
    onReplaySafeSteps: () -> Unit = {},
    onCopyBugReport: () -> Unit = {}
) {
    val hasAnyMetaChip = task.modelRoutingDecision != null ||
        task.invokedSkill != null ||
        !task.connectorSummary.isNullOrBlank()

    if (hasAnyMetaChip) {
        HorizontalDivider(thickness = 0.75.dp, color = cardBorder)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 7.dp)
                .testTag("ultra_pro_meta_strip"),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            task.modelRoutingDecision?.let { route ->
                val modeTag = when {
                    route.skippedUnnecessaryModelCall -> "Local"
                    route.honoredUserLock -> "Locked"
                    else -> "Auto"
                }
                CompactInlineBadge(
                    icon = Icons.Outlined.Memory,
                    label = "${route.selectedSparkModel.displayName} · $modeTag",
                    bg = subtleSurfaceBg,
                    tint = accentColor,
                    textColor = textPrimary,
                    modifier = Modifier.testTag("ultra_pro_model_chip")
                )
            }
            task.invokedSkill?.let { skill ->
                CompactInlineBadge(
                    icon = Icons.Outlined.AutoAwesome,
                    label = "Skill: ${skill.name} v${skill.version}",
                    bg = subtleSurfaceBg,
                    tint = if (skill.validatedForReuse) emerald else amber,
                    textColor = textPrimary,
                    modifier = Modifier.testTag("ultra_pro_skill_chip")
                )
            }
            if (!task.connectorSummary.isNullOrBlank()) {
                CompactInlineBadge(
                    icon = Icons.Outlined.Extension,
                    label = "Connector Fabric",
                    bg = subtleSurfaceBg,
                    tint = accentColor,
                    textColor = textPrimary,
                    modifier = Modifier.testTag("ultra_pro_connector_chip")
                )
            }
        }
    }

    task.specMap?.takeIf { it.requirements.isNotEmpty() }?.let { spec ->
        HorizontalDivider(thickness = 0.75.dp, color = cardBorder)
        SpecIntelligenceInlineSection(
            taskId = task.taskId,
            spec = spec,
            subtleSurfaceBg = subtleSurfaceBg,
            textPrimary = textPrimary,
            textSecondary = textSecondary,
            emerald = emerald,
            amber = amber
        )
    }

    task.browserSession?.let { session ->
        HorizontalDivider(thickness = 0.75.dp, color = cardBorder)
        ComputerOperatorInlineSection(
            taskId = task.taskId,
            session = session,
            subtleSurfaceBg = subtleSurfaceBg,
            textPrimary = textPrimary,
            textSecondary = textSecondary,
            accentColor = accentColor,
            emerald = emerald,
            amber = amber,
            onTakeover = onBrowserTakeover,
            onResume = onBrowserResume
        )
    }

    task.projectGuardianReport?.let { guardian ->
        HorizontalDivider(thickness = 0.75.dp, color = cardBorder)
        ProjectGuardianInlineSection(
            taskId = task.taskId,
            report = guardian,
            subtleSurfaceBg = subtleSurfaceBg,
            textPrimary = textPrimary,
            textSecondary = textSecondary,
            emerald = emerald,
            amber = amber
        )
    }

    task.dataAnalysisReport?.let { dataReport ->
        HorizontalDivider(thickness = 0.75.dp, color = cardBorder)
        DataIntelligenceInlineSection(
            taskId = task.taskId,
            report = dataReport,
            cardBorder = cardBorder,
            subtleSurfaceBg = subtleSurfaceBg,
            textPrimary = textPrimary,
            textSecondary = textSecondary,
            accentColor = accentColor,
            emerald = emerald
        )
    }

    task.evaluationReport?.let { evalReport ->
        HorizontalDivider(thickness = 0.75.dp, color = cardBorder)
        EvaluationLabInlineSection(
            taskId = task.taskId,
            report = evalReport,
            subtleSurfaceBg = subtleSurfaceBg,
            textPrimary = textPrimary,
            textSecondary = textSecondary,
            emerald = emerald,
            amber = amber
        )
    }

    task.timeMachineSummary?.takeIf { it.eventCount > 0 }?.let { tm ->
        HorizontalDivider(thickness = 0.75.dp, color = cardBorder)
        TimeMachineInlineSection(
            taskId = task.taskId,
            summary = tm,
            subtleSurfaceBg = subtleSurfaceBg,
            textPrimary = textPrimary,
            textSecondary = textSecondary,
            accentColor = accentColor,
            onReplaySafeSteps = onReplaySafeSteps,
            onCopyBugReport = onCopyBugReport
        )
    }
}

@Composable
private fun CompactInlineBadge(
    icon: ImageVector,
    label: String,
    bg: Color,
    tint: Color,
    textColor: Color,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(13.dp)
        )
        Text(
            text = label,
            fontFamily = InterFont,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun CollapsibleInlineHeader(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    expanded: Boolean,
    textPrimary: Color,
    textSecondary: Color,
    headerTag: String,
    onToggle: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clickable(onClick = onToggle)
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag(headerTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = title,
            tint = iconTint,
            modifier = Modifier.size(16.dp)
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = title,
                fontFamily = InterFont,
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp,
                color = textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                fontFamily = InterFont,
                fontSize = 11.sp,
                color = textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
            contentDescription = if (expanded) "Collapse $title" else "Expand $title",
            tint = textSecondary,
            modifier = Modifier.size(17.dp)
        )
    }
}

@Composable
private fun SpecIntelligenceInlineSection(
    taskId: String,
    spec: SparkSpecMap,
    subtleSurfaceBg: Color,
    textPrimary: Color,
    textSecondary: Color,
    emerald: Color,
    amber: Color
) {
    var expanded by remember(taskId) { mutableStateOf(false) }
    val issueCount = spec.contradictions.size + spec.duplicateInstructions.size + spec.missingRequirements.size
    val subtitle = "${spec.requirements.size} req(s) · ${spec.coveragePercent}% coverage" +
        if (issueCount > 0) " · $issueCount note(s)" else ""

    Column(modifier = Modifier.fillMaxWidth()) {
        CollapsibleInlineHeader(
            icon = Icons.Outlined.Checklist,
            iconTint = if (spec.coveragePercent == 100 && spec.contradictions.isEmpty()) emerald else amber,
            title = "Spec Map",
            subtitle = subtitle,
            expanded = expanded,
            textPrimary = textPrimary,
            textSecondary = textSecondary,
            headerTag = "ultra_pro_spec_header",
            onToggle = { expanded = !expanded }
        )
        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, bottom = 10.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(subtleSurfaceBg)
                    .padding(10.dp)
                    .testTag("ultra_pro_spec_body"),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                spec.requirements.take(8).forEach { req ->
                    val statusTint = when (req.status) {
                        RequirementStatus.VERIFIED, RequirementStatus.IMPLEMENTED -> emerald
                        RequirementStatus.BLOCKED -> MaterialTheme.colorScheme.error
                        else -> textSecondary
                    }
                    Text(
                        text = "${req.id} [${req.status.label}] · ${req.description}",
                        fontFamily = InterFont,
                        fontSize = 11.5.sp,
                        color = textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (req.mappedFiles.isNotEmpty()) {
                        Text(
                            text = "Files: ${req.mappedFiles.take(3).joinToString(", ")}",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.5.sp,
                            color = statusTint
                        )
                    }
                }
                spec.contradictions.forEach { finding ->
                    Text(
                        text = "Conflict: ${finding.summary}",
                        fontFamily = InterFont,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

@Composable
private fun ComputerOperatorInlineSection(
    taskId: String,
    session: BrowserSessionState,
    subtleSurfaceBg: Color,
    textPrimary: Color,
    textSecondary: Color,
    accentColor: Color,
    emerald: Color,
    amber: Color,
    onTakeover: () -> Unit,
    onResume: () -> Unit
) {
    var expanded by remember(taskId) { mutableStateOf(false) }
    val statusTint = when (session.status) {
        BrowserSessionStatus.COMPLETED -> emerald
        BrowserSessionStatus.AWAITING_HUMAN_TAKEOVER, BrowserSessionStatus.AWAITING_APPROVAL -> amber
        BrowserSessionStatus.BLOCKED, BrowserSessionStatus.FAILED, BrowserSessionStatus.TIMED_OUT -> MaterialTheme.colorScheme.error
        else -> accentColor
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        CollapsibleInlineHeader(
            icon = Icons.Outlined.Language,
            iconTint = statusTint,
            title = "Browser Operator · ${session.status.label}",
            subtitle = session.pageStructure?.title ?: session.currentUrl,
            expanded = expanded,
            textPrimary = textPrimary,
            textSecondary = textSecondary,
            headerTag = "ultra_pro_browser_header",
            onToggle = { expanded = !expanded }
        )
        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, bottom = 10.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(subtleSurfaceBg)
                    .padding(10.dp)
                    .testTag("ultra_pro_browser_body"),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = session.currentUrl,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.5.sp,
                    color = textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                session.pageStructure?.let { ps ->
                    Text(
                        text = "DOM: ${ps.headings.size} headings · ${ps.buttons.size} buttons · ${ps.forms.size} forms · ${ps.links.size} links",
                        fontFamily = InterFont,
                        fontSize = 11.5.sp,
                        color = textPrimary
                    )
                }
                session.humanTakeoverReason?.let { reason ->
                    Text(
                        text = reason,
                        fontFamily = InterFont,
                        fontSize = 11.5.sp,
                        color = amber
                    )
                }
                session.actionLogs.takeLast(4).forEach { log ->
                    Text(
                        text = "• ${log.actionType.name}: ${log.detail}",
                        fontFamily = InterFont,
                        fontSize = 11.sp,
                        color = textSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (session.status == BrowserSessionStatus.AWAITING_HUMAN_TAKEOVER) {
                        Button(
                            onClick = onResume,
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("ultra_pro_browser_resume_btn"),
                            colors = ButtonDefaults.buttonColors(containerColor = accentColor)
                        ) {
                            Text("Resume agent", fontSize = 12.5.sp)
                        }
                    } else {
                        OutlinedButton(
                            onClick = onTakeover,
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("ultra_pro_browser_takeover_btn")
                        ) {
                            Text("Take over browser", fontSize = 12.5.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProjectGuardianInlineSection(
    taskId: String,
    report: ProjectGuardianReport,
    subtleSurfaceBg: Color,
    textPrimary: Color,
    textSecondary: Color,
    emerald: Color,
    amber: Color
) {
    var expanded by remember(taskId) { mutableStateOf(false) }
    val subtitle = if (report.releaseReady) {
        "Release verified · ${report.impactLevel.label}"
    } else {
        "Review required · ${report.securityAdvisories.size} advisory · ${report.regressionAlerts.size} alert(s)"
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        CollapsibleInlineHeader(
            icon = Icons.Outlined.VerifiedUser,
            iconTint = if (report.releaseReady) emerald else amber,
            title = "Project Guardian",
            subtitle = subtitle,
            expanded = expanded,
            textPrimary = textPrimary,
            textSecondary = textSecondary,
            headerTag = "ultra_pro_guardian_header",
            onToggle = { expanded = !expanded }
        )
        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, bottom = 10.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(subtleSurfaceBg)
                    .padding(10.dp)
                    .testTag("ultra_pro_guardian_body"),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = report.releaseVerificationSummary,
                    fontFamily = InterFont,
                    fontSize = 11.5.sp,
                    color = textPrimary
                )
                if (report.skippedFullRebuild) {
                    Text(
                        text = "Skipped full rebuild for trivial edit.",
                        fontFamily = InterFont,
                        fontSize = 11.sp,
                        color = emerald
                    )
                }
                if (report.unusedPackages.isNotEmpty()) {
                    Text(
                        text = "Unused packages: ${report.unusedPackages.joinToString(", ")}",
                        fontFamily = InterFont,
                        fontSize = 11.sp,
                        color = amber
                    )
                }
                report.securityAdvisories.forEach { adv ->
                    Text(
                        text = "Advisory (${adv.packageName}@${adv.detectedVersion}): ${adv.advisorySummary}",
                        fontFamily = InterFont,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

@Composable
private fun DataIntelligenceInlineSection(
    taskId: String,
    report: DataAnalysisReport,
    cardBorder: Color,
    subtleSurfaceBg: Color,
    textPrimary: Color,
    textSecondary: Color,
    accentColor: Color,
    emerald: Color
) {
    var expanded by remember(taskId) { mutableStateOf(false) }
    val subtitle = "${report.format.label} · ${report.rowsLoadedInMemory} row(s) · ${report.columns.size} col(s)"

    Column(modifier = Modifier.fillMaxWidth()) {
        CollapsibleInlineHeader(
            icon = Icons.Outlined.Analytics,
            iconTint = accentColor,
            title = "Data Lab · ${report.datasetName}",
            subtitle = subtitle,
            expanded = expanded,
            textPrimary = textPrimary,
            textSecondary = textSecondary,
            headerTag = "ultra_pro_data_header",
            onToggle = { expanded = !expanded }
        )
        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, bottom = 10.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(subtleSurfaceBg)
                    .padding(10.dp)
                    .testTag("ultra_pro_data_body"),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                report.trend?.let { trend ->
                    Text(
                        text = trend.summary,
                        fontFamily = InterFont,
                        fontSize = 11.5.sp,
                        color = emerald
                    )
                }
                report.chartSpec?.takeIf { it.points.isNotEmpty() }?.let { chart ->
                    InlineDataChartCanvas(
                        spec = chart,
                        barColor = accentColor,
                        gridColor = cardBorder,
                        textPrimary = textPrimary,
                        textSecondary = textSecondary
                    )
                }
                if (report.columns.isNotEmpty() && report.cleanedPreviewRows.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .clip(RoundedCornerShape(8.dp))
                            .border(0.75.dp, cardBorder, RoundedCornerShape(8.dp))
                            .padding(8.dp)
                            .testTag("ultra_pro_data_table"),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            report.columns.take(6).forEach { col ->
                                Text(
                                    text = col,
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 11.sp,
                                    color = textPrimary,
                                    modifier = Modifier.width(84.dp),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        report.cleanedPreviewRows.take(5).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                report.columns.take(6).indices.forEach { idx ->
                                    Text(
                                        text = row.getOrElse(idx) { "" },
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.5.sp,
                                        color = textSecondary,
                                        modifier = Modifier.width(84.dp),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
                report.sqlResult?.let { sql ->
                    Text(
                        text = sql.error ?: "SQL returned ${sql.rowCount} row(s)",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = if (sql.error == null) textPrimary else MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

@Composable
private fun InlineDataChartCanvas(
    spec: DataChartSpec,
    barColor: Color,
    gridColor: Color,
    textPrimary: Color,
    textSecondary: Color
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("ultra_pro_data_chart"),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = spec.title,
            fontFamily = InterFont,
            fontWeight = FontWeight.Medium,
            fontSize = 11.5.sp,
            color = textPrimary
        )
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(110.dp)
        ) {
            val pts = spec.points.take(10)
            if (pts.isEmpty()) return@Canvas
            val maxVal = (pts.maxOfOrNull { it.value } ?: 1.0).coerceAtLeast(0.0001)
            val minVal = (pts.minOfOrNull { it.value } ?: 0.0).coerceAtMost(0.0)
            val range = (maxVal - minVal).coerceAtLeast(0.0001)

            drawLine(
                color = gridColor,
                start = Offset(0f, size.height - 2f),
                end = Offset(size.width, size.height - 2f),
                strokeWidth = 1.5f
            )

            if (spec.variant.equals("line", ignoreCase = true) && pts.size >= 2) {
                val path = Path()
                val stepX = size.width / (pts.size - 1).coerceAtLeast(1)
                pts.forEachIndexed { idx, pt ->
                    val x = idx * stepX
                    val y = size.height - (((pt.value - minVal) / range).toFloat() * (size.height - 16f)) - 8f
                    if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(path = path, color = barColor, style = Stroke(width = 3f, cap = StrokeCap.Round))
            } else {
                val slotWidth = size.width / pts.size
                val barW = (slotWidth * 0.62f).coerceAtLeast(6f)
                pts.forEachIndexed { idx, pt ->
                    val ratio = ((pt.value - minVal) / range).toFloat().coerceIn(0.04f, 1f)
                    val h = ratio * (size.height - 12f)
                    val left = idx * slotWidth + (slotWidth - barW) / 2f
                    drawRoundRect(
                        color = barColor,
                        topLeft = Offset(left, size.height - h - 2f),
                        size = Size(barW, h),
                        cornerRadius = CornerRadius(6f, 6f)
                    )
                }
            }
        }
        Text(
            text = "${spec.xLabel} vs ${spec.yLabel} (${spec.points.size} points)",
            fontFamily = InterFont,
            fontSize = 10.5.sp,
            color = textSecondary
        )
    }
}

@Composable
private fun EvaluationLabInlineSection(
    taskId: String,
    report: SparkEvaluationReport,
    subtleSurfaceBg: Color,
    textPrimary: Color,
    textSecondary: Color,
    emerald: Color,
    amber: Color
) {
    var expanded by remember(taskId) { mutableStateOf(false) }
    val subtitle = "${report.passedCases}/${report.totalCases} passed (${report.passRatePercent}%) · ${report.totalLatencyMs}ms"

    Column(modifier = Modifier.fillMaxWidth()) {
        CollapsibleInlineHeader(
            icon = Icons.Outlined.Science,
            iconTint = if (report.passedCases == report.totalCases) emerald else amber,
            title = "Evaluation Lab",
            subtitle = subtitle,
            expanded = expanded,
            textPrimary = textPrimary,
            textSecondary = textSecondary,
            headerTag = "ultra_pro_eval_header",
            onToggle = { expanded = !expanded }
        )
        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, bottom = 10.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(subtleSurfaceBg)
                    .padding(10.dp)
                    .testTag("ultra_pro_eval_body"),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                report.caseResults.forEach { c ->
                    Text(
                        text = "${if (c.passed) "PASS" else "FAIL"} · ${c.dimension.label} (${c.measuredLatencyMs}ms)",
                        fontFamily = InterFont,
                        fontSize = 11.5.sp,
                        color = if (c.passed) emerald else MaterialTheme.colorScheme.error
                    )
                }
                if (report.modelComparison.isNotEmpty()) {
                    Text(
                        text = "Cost est.: ${String.format(Locale.US, "$%.5f", report.totalEstimatedCostUsd)}",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.5.sp,
                        color = textSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun TimeMachineInlineSection(
    taskId: String,
    summary: TimeMachineTraceSummary,
    subtleSurfaceBg: Color,
    textPrimary: Color,
    textSecondary: Color,
    accentColor: Color,
    onReplaySafeSteps: () -> Unit,
    onCopyBugReport: () -> Unit
) {
    var expanded by remember(taskId) { mutableStateOf(false) }
    val subtitle = "${summary.eventCount} event(s) · ${summary.checkpointCount} checkpoint(s) · ${summary.totalDurationMs}ms"

    Column(modifier = Modifier.fillMaxWidth()) {
        CollapsibleInlineHeader(
            icon = Icons.Outlined.History,
            iconTint = accentColor,
            title = "Time Machine Trace",
            subtitle = subtitle,
            expanded = expanded,
            textPrimary = textPrimary,
            textSecondary = textSecondary,
            headerTag = "ultra_pro_tm_header",
            onToggle = { expanded = !expanded }
        )
        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, bottom = 10.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(subtleSurfaceBg)
                    .padding(10.dp)
                    .testTag("ultra_pro_tm_body"),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                summary.recentEvents.takeLast(6).forEach { ev ->
                    Text(
                        text = "[${ev.kind.name}] ${ev.title} (${ev.durationMs}ms)",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.5.sp,
                        color = textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onReplaySafeSteps,
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("ultra_pro_tm_replay_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Replay,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text("Replay safe", fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = onCopyBugReport,
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("ultra_pro_tm_bug_report_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.BugReport,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text("Bug report", fontSize = 12.sp)
                    }
                }
            }
        }
    }
}
