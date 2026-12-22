package com.example.ui.screens.main.output

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.RadioButtonChecked
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.data.chat.output.AskGroupType
import com.example.data.chat.output.ForkOption
import com.example.data.chat.output.SparkAskPayload
import com.example.data.chat.output.SparkForkPayload
import com.example.data.chat.output.SparkOutputAnalytics
import com.example.data.chat.output.SparkStructuredReplyCodec
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalSparkTokens
import com.example.util.SparkHaptics

/**
 * F7 — Ask Card (`chat_output_v1`):
 * - 24dp radius card with numbered question groups.
 * - Supports radios (SINGLE), checkboxes (MULTI), short pills (PILLS), and inline "Other…".
 * - NEVER pre-selects silently; offers explicit "Recommended" tags + one-tap "Use recommended".
 * - Sticky "Continue →" inside card (disabled until required groups answered) + "Skip — Spark decide kare".
 * - Collapses after submit into summary chips with `Edit`, sending hidden `[ask_answer id=...]` tag.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SparkAskBlock(
    payload: SparkAskPayload,
    onSendStructuredReply: (visible: String, wire: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalSparkTokens.current
    val context = LocalContext.current

    // Strictly empty initial state — NEVER silently pre-select options
    val singleSelections = remember(payload.id) { mutableStateMapOf<String, String>() }
    val multiSelections = remember(payload.id) { mutableStateMapOf<String, Set<String>>() }
    val otherInputs = remember(payload.id) { mutableStateMapOf<String, String>() }
    val otherEnabled = remember(payload.id) { mutableStateMapOf<String, Boolean>() }

    var isSubmitted by remember(payload.id) { mutableStateOf(false) }
    var submittedSummary by remember(payload.id) { mutableStateOf<Map<String, String>>(emptyMap()) }
    var wasSkipped by remember(payload.id) { mutableStateOf(false) }

    LaunchedEffect(payload.id) {
        SparkOutputAnalytics.log("block_rendered", "type" to "ask", "groups" to payload.groups.size.toString())
    }

    val cardBg = if (tokens.isDark) Color(0xFF0E0E11) else Color(0xFFFFFFFF)
    val subBg = if (tokens.isDark) Color(0xFF16161C) else Color(0xFFF6F7FA)
    val borderColor = if (tokens.isDark) Color(0xFF26262F) else Color(0xFFE5E7EC)
    val primaryText = if (tokens.isDark) Color(0xFFF5F6FA) else Color(0xFF111216)
    val secondaryText = if (tokens.isDark) Color(0xFF9CA3AF) else Color(0xFF5F636E)
    val accentBlue = if (tokens.isDark) Color(0xFF5AC8FA) else Color(0xFF007AFF)

    fun resolvedAnswerFor(groupKey: String, groupType: AskGroupType): String {
        val otherText = if (otherEnabled[groupKey] == true || groupType == AskGroupType.TEXT) {
            otherInputs[groupKey]?.trim().orEmpty()
        } else {
            ""
        }
        return when (groupType) {
            AskGroupType.TEXT -> otherText
            AskGroupType.MULTI -> {
                val base = multiSelections[groupKey].orEmpty().toMutableList()
                if (otherText.isNotBlank()) base.add(otherText)
                base.joinToString(", ")
            }
            AskGroupType.SINGLE, AskGroupType.PILLS -> {
                if (otherEnabled[groupKey] == true && otherText.isNotBlank()) otherText
                else singleSelections[groupKey].orEmpty()
            }
        }
    }

    val allRequiredAnswered = payload.groups.all { g ->
        !g.required || resolvedAnswerFor(g.key, g.type).isNotBlank()
    }
    val hasAnyRecommended = payload.groups.any { !it.recommended.isNullOrBlank() }

    // Collapsed summary state after submit
    if (isSubmitted) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(subBg)
                .border(1.dp, borderColor, RoundedCornerShape(20.dp))
                .padding(14.dp)
                .testTag("spark_ask_collapsed_${payload.id}"),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Outlined.Check, contentDescription = null, tint = Color(0xFF10B981), modifier = Modifier.size(16.dp))
                    Text(
                        text = if (wasSkipped) "Spark decided for you" else payload.title,
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = primaryText
                    )
                }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(cardBg)
                        .border(0.75.dp, borderColor, RoundedCornerShape(999.dp))
                        .clickable {
                            SparkHaptics.tick(context)
                            isSubmitted = false
                        }
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Outlined.Edit, contentDescription = "Edit answers", tint = accentBlue, modifier = Modifier.size(13.dp))
                    Text("Edit", fontFamily = InterFont, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = accentBlue)
                }
            }
            if (!wasSkipped && submittedSummary.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    submittedSummary.forEach { (k, v) ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(cardBg)
                                .border(0.75.dp, borderColor, RoundedCornerShape(999.dp))
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = "$k: $v",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = 12.sp,
                                color = primaryText
                            )
                        }
                    }
                }
            }
        }
        return
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(cardBg)
            .border(1.dp, borderColor, RoundedCornerShape(24.dp))
            .padding(16.dp)
            .testTag("spark_ask_card_${payload.id}"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Card header + optional "Use recommended" shortcut
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = payload.title,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = primaryText
                )
                if (!payload.subtitle.isNullOrBlank()) {
                    Text(
                        text = payload.subtitle,
                        fontFamily = InterFont,
                        fontSize = 12.5.sp,
                        color = secondaryText
                    )
                }
            }
            if (hasAnyRecommended) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(accentBlue.copy(alpha = 0.14f))
                        .clickable {
                            SparkHaptics.tick(context)
                            payload.groups.forEach { g ->
                                val rec = g.recommended
                                if (!rec.isNullOrBlank()) {
                                    otherEnabled[g.key] = false
                                    if (g.type == AskGroupType.MULTI) {
                                        multiSelections[g.key] = setOf(rec)
                                    } else {
                                        singleSelections[g.key] = rec
                                    }
                                }
                            }
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .testTag("ask_use_recommended_btn"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = accentBlue, modifier = Modifier.size(13.dp))
                    Text("Use recommended", fontFamily = InterFont, fontWeight = FontWeight.SemiBold, fontSize = 11.5.sp, color = accentBlue)
                }
            }
        }

        // Numbered question groups
        payload.groups.forEachIndexed { idx, group ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "${idx + 1}. ${group.label}",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = primaryText
                    )
                    if (!group.required) {
                        Text("(Optional)", fontFamily = InterFont, fontSize = 11.5.sp, color = secondaryText)
                    }
                }

                if (group.type == AskGroupType.TEXT) {
                    val isMultiline = group.multiline
                    BasicTextField(
                        value = otherInputs[group.key].orEmpty(),
                        onValueChange = { otherInputs[group.key] = it },
                        singleLine = !isMultiline,
                        minLines = if (isMultiline) 3 else 1,
                        maxLines = if (isMultiline) 6 else 1,
                        textStyle = TextStyle(fontFamily = InterFont, fontSize = 14.sp, color = primaryText),
                        cursorBrush = SolidColor(accentBlue),
                        decorationBox = { inner ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = if (isMultiline) 96.dp else 48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(subBg)
                                    .border(1.dp, if (!otherInputs[group.key].isNullOrBlank()) accentBlue else borderColor, RoundedCornerShape(12.dp))
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                                contentAlignment = if (isMultiline) Alignment.TopStart else Alignment.CenterStart
                            ) {
                                if (otherInputs[group.key].isNullOrEmpty()) {
                                    Text(
                                        text = group.placeholder?.takeIf { it.isNotBlank() } ?: "Type your answer…",
                                        fontFamily = InterFont,
                                        fontSize = 13.5.sp,
                                        color = secondaryText
                                    )
                                }
                                inner()
                            }
                        }
                    )
                } else if (group.type == AskGroupType.PILLS) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        group.options.forEach { opt ->
                            val selected = singleSelections[group.key] == opt && otherEnabled[group.key] != true
                            val isRec = group.recommended.equals(opt, ignoreCase = true)
                            Row(
                                modifier = Modifier
                                    .heightIn(min = 40.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (selected) accentBlue else subBg)
                                    .border(1.dp, if (selected) accentBlue else borderColor, RoundedCornerShape(999.dp))
                                    .clickable {
                                        SparkHaptics.tick(context)
                                        otherEnabled[group.key] = false
                                        singleSelections[group.key] = opt
                                    }
                                    .padding(horizontal = 13.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = opt,
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                    color = if (selected) Color.White else primaryText
                                )
                                if (isRec) {
                                    Text(
                                        text = "Rec",
                                        fontFamily = InterFont,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 10.sp,
                                        color = if (selected) Color.White.copy(alpha = 0.9f) else accentBlue
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        group.options.forEach { opt ->
                            val isMulti = group.type == AskGroupType.MULTI
                            val selected = if (isMulti) {
                                multiSelections[group.key].orEmpty().contains(opt)
                            } else {
                                singleSelections[group.key] == opt && otherEnabled[group.key] != true
                            }
                            val isRec = group.recommended.equals(opt, ignoreCase = true)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 46.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (selected) accentBlue.copy(alpha = if (tokens.isDark) 0.16f else 0.09f) else subBg)
                                    .border(
                                        width = if (selected) 1.25.dp else 0.75.dp,
                                        color = if (selected) accentBlue else borderColor,
                                        shape = RoundedCornerShape(14.dp)
                                    )
                                    .clickable {
                                        SparkHaptics.tick(context)
                                        if (isMulti) {
                                            val curr = multiSelections[group.key].orEmpty().toMutableSet()
                                            if (!curr.add(opt)) curr.remove(opt)
                                            multiSelections[group.key] = curr
                                        } else {
                                            otherEnabled[group.key] = false
                                            singleSelections[group.key] = opt
                                        }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = when {
                                        isMulti && selected -> Icons.Outlined.CheckBox
                                        isMulti -> Icons.Outlined.CheckBoxOutlineBlank
                                        selected -> Icons.Outlined.RadioButtonChecked
                                        else -> Icons.Outlined.RadioButtonUnchecked
                                    },
                                    contentDescription = null,
                                    tint = if (selected) accentBlue else secondaryText,
                                    modifier = Modifier.size(19.dp)
                                )
                                val optHint = group.optionHints[opt]
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = opt,
                                        fontFamily = InterFont,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        fontSize = 14.sp,
                                        color = primaryText
                                    )
                                    if (!optHint.isNullOrBlank()) {
                                        Text(
                                            text = optHint,
                                            fontFamily = InterFont,
                                            fontSize = 12.sp,
                                            color = secondaryText
                                        )
                                    }
                                }
                                if (isRec) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(accentBlue.copy(alpha = 0.14f))
                                            .padding(horizontal = 7.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = "Recommended",
                                            fontFamily = InterFont,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 10.5.sp,
                                            color = accentBlue
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (group.allowOther) {
                    val isOtherOn = otherEnabled[group.key] == true
                    if (!isOtherOn) {
                        Text(
                            text = "+ Other…",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.5.sp,
                            color = secondaryText,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { otherEnabled[group.key] = true }
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                        )
                    } else {
                        BasicTextField(
                            value = otherInputs[group.key].orEmpty(),
                            onValueChange = { otherInputs[group.key] = it },
                            textStyle = TextStyle(fontFamily = InterFont, fontSize = 13.5.sp, color = primaryText),
                            cursorBrush = SolidColor(accentBlue),
                            decorationBox = { inner ->
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(subBg)
                                        .border(1.dp, accentBlue, RoundedCornerShape(12.dp))
                                        .padding(horizontal = 12.dp, vertical = 10.dp)
                                ) {
                                    if (otherInputs[group.key].isNullOrEmpty()) {
                                        Text("Type your own preference…", fontFamily = InterFont, fontSize = 13.5.sp, color = secondaryText)
                                    }
                                    inner()
                                }
                            }
                        )
                    }
                }
            }
        }

        HorizontalDivider(color = borderColor, thickness = 0.75.dp)

        // Sticky inside-card Footer: Continue -> (disabled until required answered) + Skip
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (allRequiredAnswered) accentBlue else subBg)
                    .clickable(enabled = allRequiredAnswered) {
                        SparkHaptics.tick(context)
                        val answers = linkedMapOf<String, String>()
                        payload.groups.forEach { g ->
                            val ans = resolvedAnswerFor(g.key, g.type)
                            if (ans.isNotBlank()) answers[g.label] = ans
                        }
                        val wireAnswers = linkedMapOf<String, String>()
                        payload.groups.forEach { g ->
                            val ans = resolvedAnswerFor(g.key, g.type)
                            if (ans.isNotBlank()) wireAnswers[g.key] = ans
                        }
                        submittedSummary = answers
                        wasSkipped = false
                        isSubmitted = true
                        SparkOutputAnalytics.log("ask_submitted", "id" to payload.id, "skipped" to "false")
                        val (vis, wire) = SparkStructuredReplyCodec.buildAskReply(payload.id, wireAnswers, skipped = false)
                        onSendStructuredReply(vis, wire)
                    }
                    .testTag("ask_continue_button"),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = payload.submitLabel,
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.5.sp,
                        color = if (allRequiredAnswered) Color.White else secondaryText
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                        contentDescription = null,
                        tint = if (allRequiredAnswered) Color.White else secondaryText,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable {
                        SparkHaptics.tick(context)
                        wasSkipped = true
                        isSubmitted = true
                        SparkOutputAnalytics.log("ask_submitted", "id" to payload.id, "skipped" to "true")
                        val (vis, wire) = SparkStructuredReplyCodec.buildAskReply(payload.id, emptyMap(), skipped = true)
                        onSendStructuredReply(vis, wire)
                    }
                    .testTag("ask_skip_button"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = payload.skipLabel,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = secondaryText
                )
            }
        }
    }
}

/**
 * F8 — Fork Card (`chat_output_v1`):
 * - 2–3 direction cards in a HorizontalPager with edge peek.
 * - Title + meaning + optional mini preview (<=160dp + "See full") + optional "Why this one?" sheet.
 * - Actions: "Ye wala", "Dono dikhao", "Kuch aur…".
 * - Collapses into "Chosen: …" chip with `Switch` for branch switching. Non-blocking.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun SparkForkBlock(
    payload: SparkForkPayload,
    onSendStructuredReply: (visible: String, wire: String) -> Unit,
    onFocusComposerWithPrompt: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val tokens = LocalSparkTokens.current
    val context = LocalContext.current
    val pagerState = rememberPagerState(pageCount = { payload.options.size })

    var chosenOption by remember(payload.id) { mutableStateOf<ForkOption?>(null) }
    var chosenSpecialLabel by remember(payload.id) { mutableStateOf<String?>(null) }
    var fullPreviewOption by remember { mutableStateOf<ForkOption?>(null) }
    var whySheetOption by remember { mutableStateOf<ForkOption?>(null) }

    LaunchedEffect(payload.id) {
        SparkOutputAnalytics.log("block_rendered", "type" to "fork", "options" to payload.options.size.toString())
    }

    val cardBg = if (tokens.isDark) Color(0xFF0E0E11) else Color(0xFFFFFFFF)
    val subBg = if (tokens.isDark) Color(0xFF16161C) else Color(0xFFF6F7FA)
    val borderColor = if (tokens.isDark) Color(0xFF26262F) else Color(0xFFE5E7EC)
    val primaryText = if (tokens.isDark) Color(0xFFF5F6FA) else Color(0xFF111216)
    val secondaryText = if (tokens.isDark) Color(0xFF9CA3AF) else Color(0xFF5F636E)
    val accentBlue = if (tokens.isDark) Color(0xFF5AC8FA) else Color(0xFF007AFF)

    if (chosenOption != null || chosenSpecialLabel != null) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(subBg)
                .border(1.dp, borderColor, RoundedCornerShape(16.dp))
                .padding(horizontal = 14.dp, vertical = 11.dp)
                .testTag("spark_fork_collapsed_${payload.id}"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Outlined.Check, contentDescription = null, tint = Color(0xFF10B981), modifier = Modifier.size(16.dp))
                Text(
                    text = "Chosen: ${chosenOption?.title ?: chosenSpecialLabel.orEmpty()}",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.5.sp,
                    color = primaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(cardBg)
                    .border(0.75.dp, borderColor, RoundedCornerShape(999.dp))
                    .clickable {
                        SparkHaptics.tick(context)
                        chosenOption = null
                        chosenSpecialLabel = null
                    }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(Icons.Outlined.SwapHoriz, contentDescription = "Switch choice", tint = accentBlue, modifier = Modifier.size(14.dp))
                Text("Switch", fontFamily = InterFont, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = accentBlue)
            }
        }
        return
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("spark_fork_block_${payload.id}"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = payload.title,
                fontFamily = InterFont,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = primaryText
            )
            Text(
                text = "${pagerState.currentPage + 1}/${payload.options.size}",
                fontFamily = InterFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                color = secondaryText
            )
        }

        HorizontalPager(
            state = pagerState,
            contentPadding = PaddingValues(end = 28.dp),
            pageSpacing = 10.dp,
            modifier = Modifier.fillMaxWidth()
        ) { page ->
            val opt = payload.options[page]
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(cardBg)
                    .border(1.dp, borderColor, RoundedCornerShape(22.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = opt.title,
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.5.sp,
                        color = primaryText,
                        modifier = Modifier.weight(1f)
                    )
                    if (!opt.badge.isNullOrBlank()) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(accentBlue.copy(alpha = 0.14f))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(opt.badge, fontFamily = InterFont, fontWeight = FontWeight.SemiBold, fontSize = 10.5.sp, color = accentBlue)
                        }
                    }
                }

                if (opt.summary.isNotBlank()) {
                    Text(
                        text = opt.summary,
                        fontFamily = InterFont,
                        fontSize = 13.5.sp,
                        lineHeight = 19.sp,
                        color = secondaryText
                    )
                }

                if (!opt.preview.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 140.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(subBg)
                            .border(0.75.dp, borderColor, RoundedCornerShape(12.dp))
                            .padding(10.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = opt.preview,
                                fontFamily = InterFont,
                                fontSize = 12.5.sp,
                                lineHeight = 17.5.sp,
                                color = primaryText,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "See full",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.5.sp,
                                color = accentBlue,
                                modifier = Modifier.clickable { fullPreviewOption = opt }
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 42.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(accentBlue)
                            .clickable {
                                SparkHaptics.tick(context)
                                chosenOption = opt
                                SparkOutputAnalytics.log("fork_chosen", "id" to payload.id, "choice" to opt.id)
                                val (vis, wire) = SparkStructuredReplyCodec.buildForkReply(payload.id, "Ye wala: ${opt.title}", opt.id)
                                onSendStructuredReply(vis, wire)
                            }
                            .testTag("fork_choose_${opt.id}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Ye wala", fontFamily = InterFont, fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = Color.White)
                    }

                    if (!opt.why.isNullOrBlank()) {
                        Box(
                            modifier = Modifier
                                .heightIn(min = 42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(subBg)
                                .border(0.75.dp, borderColor, RoundedCornerShape(12.dp))
                                .clickable { whySheetOption = opt }
                                .padding(horizontal = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(Icons.Outlined.HelpOutline, contentDescription = "Why this one", tint = secondaryText, modifier = Modifier.size(15.dp))
                                Text("Why?", fontFamily = InterFont, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = primaryText)
                            }
                        }
                    }
                }
            }
        }

        // Secondary actions row: "Dono dikhao" + "Kuch aur…"
        if (payload.allowBoth || payload.allowOther) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (payload.allowBoth) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(subBg)
                            .border(0.75.dp, borderColor, RoundedCornerShape(999.dp))
                            .clickable {
                                SparkHaptics.tick(context)
                                chosenSpecialLabel = "Dono dikhao"
                                SparkOutputAnalytics.log("fork_chosen", "id" to payload.id, "choice" to "both")
                                val (vis, wire) = SparkStructuredReplyCodec.buildForkReply(payload.id, "Dono dikhao", "both")
                                onSendStructuredReply(vis, wire)
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Text("Dono dikhao", fontFamily = InterFont, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, color = primaryText)
                    }
                }

                if (payload.allowOther) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(subBg)
                            .border(0.75.dp, borderColor, RoundedCornerShape(999.dp))
                            .clickable {
                                SparkHaptics.tick(context)
                                if (onFocusComposerWithPrompt != null) {
                                    onFocusComposerWithPrompt("Kuch aur: ")
                                } else {
                                    chosenSpecialLabel = "Kuch aur…"
                                    val (vis, wire) = SparkStructuredReplyCodec.buildForkReply(payload.id, "Kuch aur options dikhao", "other")
                                    onSendStructuredReply(vis, wire)
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Text("Kuch aur…", fontFamily = InterFont, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, color = secondaryText)
                    }
                }
            }
        }
    }

    fullPreviewOption?.let { opt ->
        Dialog(onDismissRequest = { fullPreviewOption = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(cardBg)
                    .border(1.dp, borderColor, RoundedCornerShape(22.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(opt.title, fontFamily = InterFont, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = primaryText)
                    Box(modifier = Modifier.size(32.dp).clip(CircleShape).clickable { fullPreviewOption = null }, contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.Close, contentDescription = "Close", tint = secondaryText, modifier = Modifier.size(16.dp))
                    }
                }
                Box(modifier = Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                    Text(opt.preview.orEmpty(), fontFamily = InterFont, fontSize = 13.5.sp, lineHeight = 20.sp, color = primaryText)
                }
            }
        }
    }

    whySheetOption?.let { opt ->
        ModalBottomSheet(onDismissRequest = { whySheetOption = null }, containerColor = cardBg) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Why ${opt.title}?", fontFamily = InterFont, fontWeight = FontWeight.Bold, fontSize = 17.sp, color = primaryText)
                Text(opt.why.orEmpty(), fontFamily = InterFont, fontSize = 14.sp, lineHeight = 21.sp, color = secondaryText)
                Spacer(modifier = Modifier.height(10.dp))
            }
        }
    }
}
