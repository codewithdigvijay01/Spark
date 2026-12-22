package com.example.ui.screens.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.outlined.Animation
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.AutoAwesomeMotion
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.BlurOn
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Cake
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.ManageSearch
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.assistant.AssistantPreferences
import com.example.data.account.OwnerContextProvider
import com.example.data.customize.VoiceSettingsRepository
import com.example.data.space.SpaceSearchEngine
import com.example.ui.components.GlassPopover
import com.example.ui.components.GlassSheet
import com.example.ui.components.SparkSegmented
import com.example.ui.components.SparkSwitch
import com.example.ui.screens.customize.AnimationsCategorySwitchesSection
import com.example.ui.screens.customize.CustomizeMotionManager
import com.example.ui.screens.customize.CustomizeMotionMode
import com.example.ui.screens.customize.DetentStepSliderWithBubble
import com.example.ui.screens.customize.DrawOnCheckmarkBadge
import com.example.ui.screens.customize.ResolvedMotionTier
import com.example.ui.screens.customize.SlideCrossfadeValueText
import com.example.ui.screens.customize.StretchGlassSwitch
import com.example.ui.screens.customize.UltraAuroraHeaderMesh
import com.example.ui.screens.customize.UltraHapticChoreography
import com.example.ui.screens.customize.customizeUltraSpecular3DTilt
import com.example.ui.screens.customize.lightTap
import com.example.ui.screens.customize.rememberResolvedCustomizeMotionTier
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalSparkAccent
import com.example.ui.theme.SparkTokens
import com.example.util.GlassSurfaceLevel
import com.example.util.ResponseLength
import com.example.util.SparkAppLanguage
import com.example.util.SparkHaptics
import com.example.util.SparkLocaleManager
import com.example.util.UiPrefs
import com.example.util.UiPrefsState
import com.example.util.VisualAnswersMode
import com.example.util.glassPress
import com.example.util.sparkStrings
import com.example.voice.AudioOutputRoute
import com.example.voice.VoiceCatalog
import com.example.voice.VoicePreferences
import com.example.voice.VoiceToneOption
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

@Composable
internal fun GeneralSettingsScreen(
    tokens: SparkTokens,
    uiPrefs: UiPrefsState,
    highlightedRowKey: String?,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val accent = LocalSparkAccent.current
    val strings = sparkStrings()
    val appLanguage by SparkLocaleManager.languageFlow.collectAsState()
    val primaryText = if (tokens.isDark) Color.White else SettingsPalette.LightTitle
    val secondaryText = if (tokens.isDark) tokens.secondary else SettingsPalette.LightSecondary
    val fieldBg = if (tokens.isDark) Color.White.copy(alpha = 0.08f) else SettingsPalette.LightPageBg
    val fieldBorder = if (tokens.isDark) Color.White.copy(alpha = 0.14f) else SettingsPalette.LightBorder

    var nicknameDraft by remember(uiPrefs.nickname) { mutableStateOf(uiPrefs.nickname) }
    var exactAgeDraft by remember(uiPrefs.exactAgeYears) {
        mutableStateOf(uiPrefs.exactAgeYears?.toString().orEmpty())
    }
    var exactAgeError by remember { mutableStateOf<String?>(null) }

    var showLanguagePopover by remember { mutableStateOf(false) }
    var languageAnchor by remember { mutableStateOf<IntRect?>(null) }

    var showVisualPopover by remember { mutableStateOf(false) }
    var visualAnchor by remember { mutableStateOf<IntRect?>(null) }

    var showWhatSparkKnowsSheet by remember { mutableStateOf(false) }

    val visualValueLabel = when (uiPrefs.visualAnswersMode) {
        VisualAnswersMode.DEFAULT -> strings.visualAnswersDefault
        VisualAnswersMode.MINIMAL -> strings.visualAnswersMinimal
        VisualAnswersMode.RICH -> strings.visualAnswersRich
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = settingsPageModifier(tokens, Modifier.fillMaxSize())
                .verticalScroll(rememberScrollState())
                .statusBarsPadding()
                .navigationBarsPadding()
                .testTag("settings_screen_general"),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 580.dp)
            ) {
                Spacer(modifier = Modifier.height(8.dp))
                SettingsSubHeader(
                    title = strings.general,
                    tokens = tokens,
                    onBack = onBack
                )
                Spacer(modifier = Modifier.height(16.dp))

                Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                    // 1. Identity & Language
                    SettingsSectionCaption(strings.profileAndIdentitySection, tokens)
                    SettingsCard(tokens) {
                        // Nickname field
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 14.dp)
                                .testTag("general_row_nickname"),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Badge,
                                    contentDescription = null,
                                    tint = primaryText,
                                    modifier = Modifier.size(24.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = strings.nicknameTitle,
                                        fontFamily = InterFont,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 16.sp,
                                        color = primaryText
                                    )
                                    Text(
                                        text = strings.nicknameSubtitle,
                                        fontFamily = InterFont,
                                        fontSize = 13.sp,
                                        color = secondaryText
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 46.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(fieldBg)
                                        .border(1.dp, fieldBorder, RoundedCornerShape(14.dp))
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    if (nicknameDraft.isEmpty()) {
                                        Text(
                                            text = strings.nicknamePlaceholder,
                                            fontFamily = InterFont,
                                            fontSize = 14.5.sp,
                                            color = secondaryText
                                        )
                                    }
                                    BasicTextField(
                                        value = nicknameDraft,
                                        onValueChange = { nicknameDraft = it.take(32) },
                                        singleLine = true,
                                        textStyle = TextStyle(
                                            fontFamily = InterFont,
                                            fontSize = 14.5.sp,
                                            color = primaryText
                                        ),
                                        cursorBrush = SolidColor(accent.linkColor(tokens.isDark)),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("general_nickname_input")
                                    )
                                }
                                val dirty = nicknameDraft.trim() != uiPrefs.nickname.trim()
                                Box(
                                    modifier = Modifier
                                        .defaultMinSize(minWidth = 68.dp, minHeight = 46.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(
                                            if (dirty) accent.fillColor(tokens.isDark)
                                            else fieldBg
                                        )
                                        .glassPress {
                                            SparkHaptics.tick(context)
                                            UiPrefs.setNickname(context, nicknameDraft.trim())
                                        }
                                        .padding(horizontal = 14.dp)
                                        .testTag("general_nickname_save"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = strings.save,
                                        fontFamily = InterFont,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp,
                                        color = if (dirty) accent.onFillColor(tokens.isDark) else secondaryText
                                    )
                                }
                            }
                        }

                        SettingsHairlineDivider(tokens)

                        // App Language (English / Hindi only)
                        SettingsNavRow(
                            icon = Icons.Outlined.Translate,
                            title = strings.appLanguageTitle,
                            subtitle = strings.appLanguageSubtitle,
                            valueText = appLanguage.nativeLabel,
                            rowKey = "general_app_language",
                            highlightedRowKey = highlightedRowKey,
                            testTag = "general_row_app_language",
                            tokens = tokens,
                            modifier = Modifier.onGloballyPositioned { coords ->
                                val b = coords.boundsInWindow()
                                languageAnchor = IntRect(
                                    b.left.roundToInt(),
                                    b.top.roundToInt(),
                                    b.right.roundToInt(),
                                    b.bottom.roundToInt()
                                )
                            },
                            onClick = { showLanguagePopover = true }
                        )

                        SettingsHairlineDivider(tokens)

                        // What Spark knows about you (read-only)
                        SettingsNavRow(
                            icon = Icons.Outlined.PersonOutline,
                            title = strings.whatSparkKnowsTitle,
                            subtitle = strings.whatSparkKnowsSubtitle,
                            rowKey = "general_what_spark_knows",
                            highlightedRowKey = highlightedRowKey,
                            testTag = "general_row_what_spark_knows",
                            tokens = tokens,
                            onClick = { showWhatSparkKnowsSheet = true }
                        )

                        SettingsHairlineDivider(tokens)

                        // Share exact age with Spark (default OFF)
                        SettingsToggleRow(
                            icon = Icons.Outlined.Cake,
                            title = strings.shareExactAgeTitle,
                            subtitle = strings.shareExactAgeSubtitle,
                            checked = uiPrefs.shareExactAge,
                            onCheckedChange = { enabled ->
                                UiPrefs.setShareExactAge(context, enabled)
                                if (!enabled) exactAgeError = null
                            },
                            tokens = tokens,
                            rowKey = "general_share_exact_age",
                            highlightedRowKey = highlightedRowKey,
                            rowTestTag = "general_row_share_exact_age",
                            switchTestTag = "switch_share_exact_age"
                        )

                        if (uiPrefs.shareExactAge) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 56.dp, end = 18.dp, bottom = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .defaultMinSize(minHeight = 44.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(fieldBg)
                                            .border(1.dp, fieldBorder, RoundedCornerShape(12.dp))
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        contentAlignment = Alignment.CenterStart
                                    ) {
                                        if (exactAgeDraft.isEmpty()) {
                                            Text(
                                                text = strings.exactAgeInputLabel,
                                                fontFamily = InterFont,
                                                fontSize = 13.5.sp,
                                                color = secondaryText
                                            )
                                        }
                                        BasicTextField(
                                            value = exactAgeDraft,
                                            onValueChange = { raw ->
                                                exactAgeDraft = raw.filter { it.isDigit() }.take(3)
                                                exactAgeError = null
                                            },
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            textStyle = TextStyle(
                                                fontFamily = InterFont,
                                                fontSize = 14.sp,
                                                color = primaryText
                                            ),
                                            cursorBrush = SolidColor(accent.linkColor(tokens.isDark)),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("general_exact_age_input")
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .defaultMinSize(minWidth = 64.dp, minHeight = 44.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(accent.fillColor(tokens.isDark))
                                            .glassPress {
                                                val parsed = exactAgeDraft.toIntOrNull()
                                                if (parsed != null && parsed in 13..120) {
                                                    SparkHaptics.tick(context)
                                                    UiPrefs.setExactAgeYears(context, parsed)
                                                    exactAgeError = null
                                                } else {
                                                    exactAgeError = if (appLanguage == SparkAppLanguage.HINDI) {
                                                        "कृपया 13 से 120 के बीच आयु दर्ज करें।"
                                                    } else {
                                                        "Enter an age between 13 and 120."
                                                    }
                                                }
                                            }
                                            .padding(horizontal = 12.dp)
                                            .testTag("general_exact_age_save"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = strings.save,
                                            fontFamily = InterFont,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.5.sp,
                                            color = accent.onFillColor(tokens.isDark)
                                        )
                                    }
                                }
                                if (exactAgeError != null) {
                                    Text(
                                        text = exactAgeError!!,
                                        fontFamily = InterFont,
                                        fontSize = 12.sp,
                                        color = SettingsPalette.DangerRed
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(22.dp))

                    // 2. Answers & Home
                    SettingsSectionCaption(strings.answersAndSpeedSection, tokens)
                    SettingsCard(tokens) {
                        SettingsNavRow(
                            icon = Icons.Outlined.PhotoLibrary,
                            title = strings.visualAnswersTitle,
                            subtitle = when (uiPrefs.visualAnswersMode) {
                                VisualAnswersMode.DEFAULT -> strings.visualAnswersDefaultDesc
                                VisualAnswersMode.MINIMAL -> strings.visualAnswersMinimalDesc
                                VisualAnswersMode.RICH -> strings.visualAnswersRichDesc
                            },
                            valueText = visualValueLabel,
                            rowKey = "general_visual_responses",
                            highlightedRowKey = highlightedRowKey,
                            testTag = "general_row_visual_responses",
                            tokens = tokens,
                            modifier = Modifier.onGloballyPositioned { coords ->
                                val b = coords.boundsInWindow()
                                visualAnchor = IntRect(
                                    b.left.roundToInt(),
                                    b.top.roundToInt(),
                                    b.right.roundToInt(),
                                    b.bottom.roundToInt()
                                )
                            },
                            onClick = { showVisualPopover = true }
                        )
                        SettingsHairlineDivider(tokens)
                        SettingsToggleRow(
                            icon = Icons.Outlined.Bolt,
                            title = strings.fastAnswersTitle,
                            subtitle = strings.fastAnswersSubtitle,
                            checked = uiPrefs.fastAnswersEnabled,
                            onCheckedChange = { UiPrefs.setFastAnswersEnabled(context, it) },
                            tokens = tokens,
                            rowKey = "general_fast_answers",
                            highlightedRowKey = highlightedRowKey,
                            rowTestTag = "general_row_fast_answers",
                            switchTestTag = "switch_fast_answers"
                        )
                        SettingsHairlineDivider(tokens)
                        SettingsToggleRow(
                            icon = Icons.Outlined.Home,
                            title = strings.homepageSuggestionsTitle,
                            subtitle = strings.homepageSuggestionsSubtitle,
                            checked = uiPrefs.homepageSuggestionsEnabled,
                            onCheckedChange = { UiPrefs.setHomepageSuggestionsEnabled(context, it) },
                            tokens = tokens,
                            rowKey = "general_homepage_suggestions",
                            highlightedRowKey = highlightedRowKey,
                            rowTestTag = "general_row_homepage_suggestions",
                            switchTestTag = "switch_homepage_suggestions"
                        )
                        if (uiPrefs.homepageSuggestionsEnabled) {
                            SettingsHairlineDivider(tokens)
                            SettingsToggleRow(
                                icon = Icons.Outlined.School,
                                title = if (appLanguage == SparkAppLanguage.HINDI) "सीखें (Learn)" else "Learn",
                                subtitle = if (appLanguage == SparkAppLanguage.HINDI) "होम स्क्रीन पर सीखने का शॉर्टकट दिखाएं" else "Show Learn quick action on Chat Home",
                                checked = uiPrefs.homeQuickActionLearnEnabled,
                                onCheckedChange = { UiPrefs.setHomeQuickActionLearnEnabled(context, it) },
                                tokens = tokens,
                                rowKey = "general_home_quick_learn",
                                highlightedRowKey = highlightedRowKey,
                                rowTestTag = "general_row_home_quick_learn",
                                switchTestTag = "switch_home_quick_learn"
                            )
                            SettingsHairlineDivider(tokens)
                            SettingsToggleRow(
                                icon = Icons.Outlined.AutoAwesome,
                                title = "Spark Pro",
                                subtitle = if (appLanguage == SparkAppLanguage.HINDI) "होम स्क्रीन पर Spark Pro शॉर्टकट दिखाएं" else "Show Spark Pro quick action on Chat Home",
                                checked = uiPrefs.homeQuickActionSparkProEnabled,
                                onCheckedChange = { UiPrefs.setHomeQuickActionSparkProEnabled(context, it) },
                                tokens = tokens,
                                rowKey = "general_home_quick_spark_pro",
                                highlightedRowKey = highlightedRowKey,
                                rowTestTag = "general_row_home_quick_spark_pro",
                                switchTestTag = "switch_home_quick_spark_pro"
                            )
                            SettingsHairlineDivider(tokens)
                            SettingsToggleRow(
                                icon = Icons.Outlined.Language,
                                title = if (appLanguage == SparkAppLanguage.HINDI) "वेब खोज (Web Search)" else "Web Search",
                                subtitle = if (appLanguage == SparkAppLanguage.HINDI) "होम स्क्रीन पर वेब खोज शॉर्टकट दिखाएं" else "Show Web Search quick action on Chat Home",
                                checked = uiPrefs.homeQuickActionWebSearchEnabled,
                                onCheckedChange = { UiPrefs.setHomeQuickActionWebSearchEnabled(context, it) },
                                tokens = tokens,
                                rowKey = "general_home_quick_web_search",
                                highlightedRowKey = highlightedRowKey,
                                rowTestTag = "general_row_home_quick_web_search",
                                switchTestTag = "switch_home_quick_web_search"
                            )
                        }
                        SettingsHairlineDivider(tokens)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 14.dp)
                                .testTag("general_row_response_length"),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.ChatBubbleOutline,
                                    contentDescription = null,
                                    tint = primaryText,
                                    modifier = Modifier.size(24.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (appLanguage == SparkAppLanguage.HINDI) "डिफ़ॉल्ट उत्तर लंबाई" else "Default response length",
                                        fontFamily = InterFont,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 16.sp,
                                        color = primaryText
                                    )
                                    Text(
                                        text = uiPrefs.responseLength.description,
                                        fontFamily = InterFont,
                                        fontSize = 13.sp,
                                        color = secondaryText
                                    )
                                }
                            }

                            SparkSegmented(
                                options = ResponseLength.entries.map { it.label },
                                selectedIndex = ResponseLength.entries.indexOf(uiPrefs.responseLength).coerceAtLeast(1),
                                onOptionSelected = { idx ->
                                    UiPrefs.setResponseLength(context, ResponseLength.entries[idx])
                                    SparkHaptics.tick(context)
                                },
                                testTagPrefix = "general_response_length"
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(22.dp))

                    // 3. Search & Space
                    SettingsSectionCaption(strings.searchAndResearchSection, tokens)
                    SettingsCard(tokens) {
                        SettingsToggleRow(
                            icon = Icons.Outlined.Public,
                            title = strings.webSearchTitle,
                            subtitle = strings.webSearchSubtitle,
                            checked = uiPrefs.automaticWebResearch,
                            onCheckedChange = { UiPrefs.setAutomaticWebResearch(context, it) },
                            tokens = tokens,
                            rowKey = "general_web_research",
                            highlightedRowKey = highlightedRowKey,
                            rowTestTag = "general_row_web_research",
                            switchTestTag = "switch_automatic_web_research"
                        )
                        SettingsHairlineDivider(tokens)
                        // Sub-row: Deep research (Off / On)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 60.dp)
                                .padding(start = 34.dp, end = 18.dp, top = 12.dp, bottom = 12.dp)
                                .testTag("general_row_deep_research"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Science,
                                contentDescription = null,
                                tint = if (uiPrefs.automaticWebResearch) accent.linkColor(tokens.isDark) else secondaryText,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = strings.deepResearchTitle,
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 15.5.sp,
                                    color = if (uiPrefs.automaticWebResearch) primaryText else secondaryText
                                )
                                Text(
                                    text = strings.deepResearchSubtitle,
                                    fontFamily = InterFont,
                                    fontSize = 12.5.sp,
                                    lineHeight = 17.sp,
                                    color = secondaryText
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            SparkSwitch(
                                checked = uiPrefs.deepResearchEnabled && uiPrefs.automaticWebResearch,
                                onCheckedChange = { enabled ->
                                    if (enabled && !uiPrefs.automaticWebResearch) {
                                        UiPrefs.setAutomaticWebResearch(context, true)
                                    }
                                    UiPrefs.setDeepResearchEnabled(context, enabled)
                                },
                                modifier = Modifier.testTag("switch_deep_research")
                            )
                        }
                        SettingsHairlineDivider(tokens)
                        SettingsToggleRow(
                            icon = Icons.Outlined.Psychology,
                            title = if (appLanguage == SparkAppLanguage.HINDI) "रिसर्च गतिविधि दिखाएँ" else "Research Activity Visibility",
                            subtitle = if (appLanguage == SparkAppLanguage.HINDI) "लाइव खोज चरण और स्रोत दिखाएँ" else "Show live research progress & sources",
                            checked = uiPrefs.showResearchActivity,
                            onCheckedChange = { UiPrefs.setShowResearchActivity(context, it) },
                            tokens = tokens,
                            rowKey = "general_research_activity",
                            highlightedRowKey = highlightedRowKey,
                            rowTestTag = "general_row_research_activity",
                            switchTestTag = "switch_show_research_activity"
                        )
                        SettingsHairlineDivider(tokens)
                        // Space search (with New badge)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 64.dp)
                                .padding(horizontal = 18.dp, vertical = 12.dp)
                                .testTag("general_row_space_search"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ManageSearch,
                                contentDescription = null,
                                tint = primaryText,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = strings.spaceSearchTitle,
                                        fontFamily = InterFont,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 16.sp,
                                        color = primaryText
                                    )
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(accent.softFill(tokens.isDark))
                                            .padding(horizontal = 8.dp, vertical = 2.dp)
                                            .testTag("badge_space_search_new")
                                    ) {
                                        Text(
                                            text = strings.newBadge,
                                            fontFamily = InterFont,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 11.sp,
                                            color = accent.linkColor(tokens.isDark)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = strings.spaceSearchSubtitle,
                                    fontFamily = InterFont,
                                    fontSize = 13.sp,
                                    lineHeight = 17.sp,
                                    color = secondaryText
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            SparkSwitch(
                                checked = uiPrefs.spaceSearchEnabled,
                                onCheckedChange = { enabled ->
                                    UiPrefs.setSpaceSearchEnabled(context, enabled)
                                    if (enabled) {
                                        val uid = try {
                                            Firebase.auth.currentUser?.takeIf { !it.isAnonymous }?.uid
                                        } catch (_: Exception) {
                                            null
                                        } ?: "local_spark_user"
                                        scope.launch {
                                            SpaceSearchEngine.syncIncrementalForUser(context, uid)
                                        }
                                    }
                                },
                                modifier = Modifier.testTag("switch_space_search")
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(22.dp))

                    // 4. AI Tools
                    SettingsSectionCaption(strings.aiToolsSection, tokens)
                    SettingsCard(tokens) {
                        SettingsToggleRow(
                            icon = Icons.Outlined.AutoAwesome,
                            title = if (appLanguage == SparkAppLanguage.HINDI) "स्मार्ट इनपुट टूल्स" else "Smart Input Tools",
                            subtitle = if (appLanguage == SparkAppLanguage.HINDI) "प्रॉम्प्ट वैंड, लिंक रीडर, डॉक्यूमेंट चैट और वॉइस नोट" else "Prompt Wand, Link Reader, Document Chat & Voice Note",
                            checked = uiPrefs.smartInputToolsEnabled,
                            onCheckedChange = { UiPrefs.setSmartInputToolsEnabled(context, it) },
                            tokens = tokens,
                            rowKey = "general_smart_input",
                            highlightedRowKey = highlightedRowKey,
                            rowTestTag = "general_row_smart_input",
                            switchTestTag = "switch_smart_input_tools"
                        )
                        SettingsHairlineDivider(tokens)
                        SettingsToggleRow(
                            icon = Icons.Outlined.Description,
                            title = if (appLanguage == SparkAppLanguage.HINDI) "स्टडी टूल्स" else "Study Tools",
                            subtitle = if (appLanguage == SparkAppLanguage.HINDI) "स्टेप सॉल्वर, फ्लैशकार्ड्स, क्विज़, नोट्स और एग्ज़ाम मोड" else "Step Solver, Flashcards, Quiz, Study Notes & Exam Mode",
                            checked = uiPrefs.studyToolsEnabled,
                            onCheckedChange = { UiPrefs.setStudyToolsEnabled(context, it) },
                            tokens = tokens,
                            rowKey = "general_study_tools",
                            highlightedRowKey = highlightedRowKey,
                            rowTestTag = "general_row_study_tools",
                            switchTestTag = "switch_study_tools"
                        )
                        SettingsHairlineDivider(tokens)
                        SettingsToggleRow(
                            icon = Icons.Outlined.Tune,
                            title = if (appLanguage == SparkAppLanguage.HINDI) "मेरे टूल्स और गाइडेड टूल्स" else "My Tools & Guided Tools",
                            subtitle = if (appLanguage == SparkAppLanguage.HINDI) "गाइडेड टूल्स, कस्टम टूल बिल्डर और शेयरिंग" else "Guided tools, custom tool builder & sharing",
                            checked = uiPrefs.customToolsEnabled,
                            onCheckedChange = { UiPrefs.setCustomToolsEnabled(context, it) },
                            tokens = tokens,
                            rowKey = "general_custom_tools",
                            highlightedRowKey = highlightedRowKey,
                            rowTestTag = "general_row_custom_tools",
                            switchTestTag = "switch_custom_tools"
                        )
                    }
                }

                Spacer(modifier = Modifier.height(110.dp))
            }
        }

        // Anchored App Language Popover (English & Hindi ONLY)
        GlassPopover(
            visible = showLanguagePopover,
            onDismiss = { showLanguagePopover = false },
            popoverId = "general_app_language_popover",
            anchorBounds = languageAnchor,
            preferAbove = false,
            width = 210.dp,
            isLightTheme = !tokens.isDark,
            testTag = "general_app_language_popover"
        ) {
            SparkAppLanguage.entries.forEachIndexed { idx, lang ->
                val selected = lang == appLanguage
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            SparkHaptics.tick(context)
                            SparkLocaleManager.setLanguage(context, lang)
                            showLanguagePopover = false
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .testTag("language_option_${lang.tag}"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = lang.nativeLabel,
                            fontFamily = InterFont,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            fontSize = 15.sp,
                            color = primaryText
                        )
                        if (lang.nativeLabel != lang.englishName) {
                            Text(
                                text = lang.englishName,
                                fontFamily = InterFont,
                                fontSize = 12.sp,
                                color = secondaryText
                            )
                        }
                    }
                    if (selected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Selected",
                            tint = accent.linkColor(tokens.isDark),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                if (idx < SparkAppLanguage.entries.lastIndex) {
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = if (tokens.isDark) Color.White.copy(alpha = 0.10f) else SettingsPalette.LightBorder
                    )
                }
            }
        }

        // Anchored Visual Answers Popover (Default / Minimal / Rich)
        GlassPopover(
            visible = showVisualPopover,
            onDismiss = { showVisualPopover = false },
            popoverId = "general_visual_answers_popover",
            anchorBounds = visualAnchor,
            preferAbove = false,
            width = 250.dp,
            isLightTheme = !tokens.isDark,
            testTag = "general_visual_answers_popover"
        ) {
            VisualAnswersMode.entries.forEachIndexed { idx, mode ->
                val selected = mode == uiPrefs.visualAnswersMode
                val label = when (mode) {
                    VisualAnswersMode.DEFAULT -> strings.visualAnswersDefault
                    VisualAnswersMode.MINIMAL -> strings.visualAnswersMinimal
                    VisualAnswersMode.RICH -> strings.visualAnswersRich
                }
                val desc = when (mode) {
                    VisualAnswersMode.DEFAULT -> strings.visualAnswersDefaultDesc
                    VisualAnswersMode.MINIMAL -> strings.visualAnswersMinimalDesc
                    VisualAnswersMode.RICH -> strings.visualAnswersRichDesc
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 52.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            SparkHaptics.tick(context)
                            UiPrefs.setVisualAnswersMode(context, mode)
                            showVisualPopover = false
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .testTag("visual_answers_option_${mode.storageKey}"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = label,
                            fontFamily = InterFont,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            fontSize = 15.sp,
                            color = primaryText
                        )
                        Text(
                            text = desc,
                            fontFamily = InterFont,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            color = secondaryText
                        )
                    }
                    if (selected) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Selected",
                            tint = accent.linkColor(tokens.isDark),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                if (idx < VisualAnswersMode.entries.lastIndex) {
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = if (tokens.isDark) Color.White.copy(alpha = 0.10f) else SettingsPalette.LightBorder
                    )
                }
            }
        }

        // Read-only "What Spark knows about you" GlassSheet
        val ownerSnapshot = remember(
            showWhatSparkKnowsSheet,
            uiPrefs.nickname,
            uiPrefs.displayNameOverride,
            uiPrefs.shareExactAge,
            uiPrefs.exactAgeYears,
            appLanguage
        ) {
            OwnerContextProvider.build(context)
        }
        val summaryRows = remember(ownerSnapshot, appLanguage) {
            OwnerContextProvider.buildReadOnlySummaryRows(
                owner = ownerSnapshot,
                isHindi = appLanguage == SparkAppLanguage.HINDI
            )
        }
        GlassSheet(
            visible = showWhatSparkKnowsSheet,
            onDismiss = { showWhatSparkKnowsSheet = false },
            sheetId = "what_spark_knows_sheet",
            isLightTheme = !tokens.isDark,
            testTag = "what_spark_knows_sheet"
        ) {
            Text(
                text = strings.whatSparkKnowsTitle,
                fontFamily = InterFont,
                fontWeight = FontWeight.Bold,
                fontSize = 19.sp,
                color = primaryText
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = strings.whatSparkKnowsSubtitle,
                fontFamily = InterFont,
                fontSize = 13.5.sp,
                lineHeight = 19.sp,
                color = secondaryText
            )
            Spacer(modifier = Modifier.height(14.dp))
            SettingsCard(tokens) {
                summaryRows.forEachIndexed { idx, (label, value) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = label,
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 14.sp,
                            color = secondaryText
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = value,
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = primaryText
                        )
                    }
                    if (idx < summaryRows.lastIndex) {
                        SettingsHairlineDivider(tokens, indentStartDp = 16)
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(accent.fillColor(tokens.isDark))
                    .glassPress { showWhatSparkKnowsSheet = false }
                    .testTag("what_spark_knows_done"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = strings.done,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    color = accent.onFillColor(tokens.isDark)
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
internal fun NotificationsSettingsScreen(
    tokens: SparkTokens,
    uiPrefs: UiPrefsState,
    highlightedRowKey: String?,
    onBack: () -> Unit
) {
    NotificationsSettingsContent(
        tokens = tokens,
        uiPrefs = uiPrefs,
        highlightedRowKey = highlightedRowKey,
        onBack = onBack
    )
}

@Composable
internal fun VoiceSettingsScreen(
    tokens: SparkTokens,
    uiPrefs: UiPrefsState,
    highlightedRowKey: String?,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val voiceRepo = remember(context) { VoiceSettingsRepository(context) }

    LaunchedEffect(context) {
        VoiceSettingsRepository.initializeIfNeeded(context)
    }

    val voiceState by VoicePreferences.state.collectAsState()
    var startWithMic by remember { mutableStateOf(AssistantPreferences.isStartWithMicEnabled(context)) }
    var speakAnswers by remember { mutableStateOf(AssistantPreferences.isSpeakAnswersEnabled(context)) }
    var showVoicePicker by remember { mutableStateOf(false) }
    var showLanguagePicker by remember { mutableStateOf(false) }

    Column(
        modifier = settingsPageModifier(tokens, Modifier.fillMaxSize())
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("settings_screen_voice"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 580.dp)
        ) {
            Spacer(modifier = Modifier.height(8.dp))
            SettingsSubHeader(
                title = "Voice",
                tokens = tokens,
                onBack = onBack
            )
            Spacer(modifier = Modifier.height(16.dp))

            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                SettingsSectionCaption("SPARK VOICE & LANGUAGE", tokens)
                SettingsCard(tokens) {
                    SettingsNavRow(
                        icon = Icons.Outlined.RecordVoiceOver,
                        title = "Spark Voice",
                        valueText = voiceState.selectedVoice.displayName,
                        subtitle = voiceState.selectedVoice.languageBadge,
                        tokens = tokens,
                        rowKey = "voice_spark_voice",
                        highlightedRowKey = highlightedRowKey,
                        testTag = "voice_row_spark_voice",
                        onClick = { showVoicePicker = true }
                    )
                    SettingsHairlineDivider(tokens)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.GraphicEq,
                                contentDescription = null,
                                tint = if (tokens.isDark) Color.White else SettingsPalette.LightTitle,
                                modifier = Modifier.size(24.dp)
                            )
                            Text(
                                text = "Speaking tone",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = 16.sp,
                                color = if (tokens.isDark) Color.White else SettingsPalette.LightTitle
                            )
                        }
                        SparkSegmented(
                            options = VoiceToneOption.entries.map { it.label },
                            selectedIndex = VoiceToneOption.entries.indexOf(voiceState.selectedTone).coerceAtLeast(1),
                            onOptionSelected = { idx ->
                                val tone = VoiceToneOption.entries[idx]
                                SparkHaptics.tick(context)
                                scope.launch {
                                    voiceRepo.saveVoiceSettings(
                                        voiceId = voiceState.selectedVoiceId,
                                        toneId = tone.id,
                                        languageId = voiceState.selectedLanguageId
                                    )
                                }
                            },
                            testTagPrefix = "voice_tone"
                        )
                    }
                    SettingsHairlineDivider(tokens)
                    SettingsNavRow(
                        icon = Icons.Outlined.Translate,
                        title = "Spoken language",
                        valueText = voiceState.selectedLanguage.label,
                        tokens = tokens,
                        testTag = "voice_row_language",
                        onClick = { showLanguagePicker = true }
                    )
                    SettingsHairlineDivider(tokens)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 14.dp)
                            .testTag("voice_row_style"),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                                contentDescription = null,
                                tint = if (tokens.isDark) Color.White else SettingsPalette.LightTitle,
                                modifier = Modifier.size(24.dp)
                            )
                            Text(
                                text = "Voice synthesis engine",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = 16.sp,
                                color = if (tokens.isDark) Color.White else SettingsPalette.LightTitle
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val accent = LocalSparkAccent.current
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(38.dp)
                                    .clip(RoundedCornerShape(19.dp))
                                    .background(accent.fillColor(tokens.isDark))
                                    .clickable { UiPrefs.setVoiceType(context, "system") }
                                    .testTag("voice_option_system"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "System voice",
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                    color = accent.onFillColor(tokens.isDark)
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1.25f)
                                    .height(38.dp)
                                    .clip(RoundedCornerShape(19.dp))
                                    .background(if (tokens.isDark) Color.White.copy(alpha = 0.06f) else SettingsPalette.LightPageBg)
                                    .border(
                                        1.dp,
                                        if (tokens.isDark) Color.White.copy(alpha = 0.14f) else SettingsPalette.LightBorder,
                                        RoundedCornerShape(19.dp)
                                    )
                                    .testTag("voice_option_natural_disabled"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Natural voice (soon)",
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 12.5.sp,
                                    color = if (tokens.isDark) tokens.secondary else SettingsPalette.LightSecondary
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(22.dp))

                SettingsSectionCaption("BEHAVIOR & AUDIO", tokens)
                SettingsCard(tokens) {
                    SettingsToggleRow(
                        icon = Icons.Outlined.Mic,
                        title = "Auto-listen on summon",
                        subtitle = "Open microphone when Spark Assistant launches",
                        checked = startWithMic,
                        onCheckedChange = {
                            startWithMic = it
                            AssistantPreferences.setStartWithMicEnabled(context, it)
                        },
                        tokens = tokens,
                        rowKey = "voice_start_with_mic",
                        highlightedRowKey = highlightedRowKey,
                        switchTestTag = "switch_start_with_mic"
                    )
                    SettingsHairlineDivider(tokens)
                    SettingsToggleRow(
                        icon = Icons.AutoMirrored.Rounded.VolumeUp,
                        title = "Speak answers aloud",
                        subtitle = "Read replies automatically after voice prompts",
                        checked = speakAnswers,
                        onCheckedChange = {
                            speakAnswers = it
                            AssistantPreferences.setSpeakAnswersEnabled(context, it)
                        },
                        tokens = tokens
                    )
                    SettingsHairlineDivider(tokens)
                    SettingsToggleRow(
                        icon = Icons.Outlined.GraphicEq,
                        title = "Noise suppression",
                        checked = voiceState.noiseSuppression,
                        onCheckedChange = { VoicePreferences.setNoiseSuppression(context, it) },
                        tokens = tokens
                    )
                    SettingsHairlineDivider(tokens)
                    SettingsToggleRow(
                        icon = Icons.Outlined.ChatBubbleOutline,
                        title = "Allow interrupting Spark",
                        checked = voiceState.interruptAssistant,
                        onCheckedChange = { VoicePreferences.setInterruptAssistant(context, it) },
                        tokens = tokens
                    )
                    SettingsHairlineDivider(tokens)
                    SettingsNavRow(
                        icon = Icons.AutoMirrored.Rounded.VolumeUp,
                        title = "Audio output",
                        valueText = voiceState.audioOutputRoute.label,
                        tokens = tokens,
                        onClick = {
                            val next = AudioOutputRoute.entries[
                                (AudioOutputRoute.entries.indexOf(voiceState.audioOutputRoute) + 1) %
                                    AudioOutputRoute.entries.size
                            ]
                            VoicePreferences.setAudioOutputRoute(context, next)
                        }
                    )
                }
            }
            Spacer(modifier = Modifier.height(110.dp))
        }
    }

    // Voice picker sheet
    GlassSheet(
        visible = showVoicePicker,
        onDismiss = { showVoicePicker = false },
        sheetId = "settings_voice_picker_sheet",
        isLightTheme = !tokens.isDark
    ) {
        val textColor = if (tokens.isDark) Color.White else SettingsPalette.LightTitle
        val accent = LocalSparkAccent.current
        Text(
            text = "Choose Spark Voice",
            fontFamily = InterFont,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            color = textColor
        )
        Spacer(modifier = Modifier.height(12.dp))
        VoiceCatalog.voices.forEach { option ->
            val selected = option.id == voiceState.selectedVoiceId
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable {
                        SparkHaptics.tick(context)
                        scope.launch {
                            voiceRepo.saveVoiceSettings(
                                voiceId = option.id,
                                toneId = voiceState.selectedToneId,
                                languageId = voiceState.selectedLanguageId
                            )
                        }
                        showVoicePicker = false
                    }
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = option.displayName,
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.5.sp,
                        color = textColor
                    )
                    Text(
                        text = option.description,
                        fontFamily = InterFont,
                        fontSize = 13.sp,
                        color = if (tokens.isDark) tokens.secondary else SettingsPalette.LightSecondary
                    )
                }
                if (selected) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "Selected",
                        tint = accent.linkColor(tokens.isDark)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
    }

    // Language picker sheet
    GlassSheet(
        visible = showLanguagePicker,
        onDismiss = { showLanguagePicker = false },
        sheetId = "settings_voice_lang_sheet",
        isLightTheme = !tokens.isDark
    ) {
        val textColor = if (tokens.isDark) Color.White else SettingsPalette.LightTitle
        val accent = LocalSparkAccent.current
        Text(
            text = "Spoken Language",
            fontFamily = InterFont,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            color = textColor
        )
        Spacer(modifier = Modifier.height(10.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(340.dp)
                .verticalScroll(rememberScrollState())
        ) {
            VoiceCatalog.languages.forEach { lang ->
                val selected = lang.id == voiceState.selectedLanguageId
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            SparkHaptics.tick(context)
                            scope.launch {
                                voiceRepo.saveVoiceSettings(
                                    voiceId = voiceState.selectedVoiceId,
                                    toneId = voiceState.selectedToneId,
                                    languageId = lang.id
                                )
                            }
                            showLanguagePicker = false
                        }
                        .padding(horizontal = 12.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = lang.label,
                        fontFamily = InterFont,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        fontSize = 15.sp,
                        color = textColor,
                        modifier = Modifier.weight(1f)
                    )
                    if (selected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Selected",
                            tint = accent.linkColor(tokens.isDark)
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
    }
}

/**
 * Step 8 Merged "Animations & glass" screen.
 * Contains:
 * - Animations (Auto | Off | Lite | Full | Ultra, "Needs a powerful phone" chip,
 *   impact meter, live preview card, 4 category switches expanding into Ultra effects,
 *   and "Reset to recommended")
 * - Glass & blur (ONE segmented control: Off | Light | Full, default Light)
 * - Edge lighting (ONE switch, default Off)
 * - Haptics (ONE switch, default On)
 * Note: "light animation" & "battery-friendly animation" toggles are intentionally removed.
 */
@Composable
internal fun AnimationsAndGlassSettingsScreen(
    tokens: SparkTokens,
    uiPrefs: UiPrefsState,
    highlightedRowKey: String?,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val accent = LocalSparkAccent.current

    val selectedMode by CustomizeMotionManager.selectedMode.collectAsState()
    val ultraState by CustomizeMotionManager.ultraState.collectAsState()
    val categorySwitches by CustomizeMotionManager.categorySwitches.collectAsState()
    val telemetry by CustomizeMotionManager.telemetry.collectAsState()
    val resolvedTier = rememberResolvedCustomizeMotionTier()
    val eligibility by CustomizeMotionManager.hardwareEligibility.collectAsState()
    val forceUltra by CustomizeMotionManager.forceEnableUltra.collectAsState()

    var inspectedMode by remember(selectedMode) { mutableStateOf(selectedMode) }
    var previewSwitchChecked by remember { mutableStateOf(true) }
    var previewSliderStep by remember { mutableIntStateOf(1) }
    var previewCheckTrigger by remember { mutableStateOf(0L) }
    var showRiskExplainForUltra by remember { mutableStateOf(false) }

    val segmentedOrder = listOf(
        CustomizeMotionMode.AUTO,
        CustomizeMotionMode.OFF,
        CustomizeMotionMode.LITE,
        CustomizeMotionMode.FULL,
        CustomizeMotionMode.ULTRA
    )
    val isUltraSelectable = eligibility.isEligibleByDefault || forceUltra

    val primaryText = if (tokens.isDark) Color(0xFFF5F5F7) else SettingsPalette.LightTitle
    val secondaryText = if (tokens.isDark) Color(0xFF9A9AA3) else SettingsPalette.LightSecondary
    val cardBg = if (tokens.isDark) Color(0xFF121215) else SettingsPalette.LightCardBg
    val borderColor = if (tokens.isDark) Color(0xFF242428) else SettingsPalette.LightBorder

    Column(
        modifier = settingsPageModifier(tokens, Modifier.fillMaxSize())
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("settings_screen_animations_glass"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 580.dp)
        ) {
            Spacer(modifier = Modifier.height(8.dp))
            SettingsSubHeader(
                title = "Animations & glass",
                tokens = tokens,
                onBack = onBack
            )
            Spacer(modifier = Modifier.height(14.dp))

            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                // Section 1: Animations
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SettingsSectionCaption(
                        title = "ANIMATIONS • ACTIVE: ${resolvedTier.label.uppercase()}" +
                            if (telemetry.autoDowngradedTo != null) " (AUTO-SCALED)" else "",
                        tokens = tokens
                    )
                    DrawOnCheckmarkBadge(triggerKey = previewCheckTrigger)
                }

                // Motion Tier Segmented Control: Auto | Off | Lite | Full | Ultra
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = if (tokens.isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFE9EBEF),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            width = if (highlightedRowKey == "anim_tier") 1.5.dp else 0.dp,
                            color = if (highlightedRowKey == "anim_tier") accent.linkColor(tokens.isDark) else Color.Transparent,
                            shape = RoundedCornerShape(18.dp)
                        )
                        .testTag("animations_level_selector")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        segmentedOrder.forEach { mode ->
                            val isSelected = selectedMode == mode
                            val isDisabledUltra = mode == CustomizeMotionMode.ULTRA && !isUltraSelectable
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = when {
                                    isSelected && tokens.isDark -> Color(0xFF242428)
                                    isSelected -> Color.White
                                    else -> Color.Transparent
                                },
                                shadowElevation = if (isSelected) 2.dp else 0.dp,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable {
                                        inspectedMode = mode
                                        if (isDisabledUltra) {
                                            SparkHaptics.lightTap(view)
                                            showRiskExplainForUltra = true
                                        } else {
                                            UltraHapticChoreography.playDetentTick(view)
                                            CustomizeMotionManager.setMode(context, mode)
                                            previewCheckTrigger = System.currentTimeMillis()
                                        }
                                    }
                                    .testTag("animations_level_${mode.wireId}")
                            ) {
                                Box(
                                    modifier = Modifier.padding(vertical = 10.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = mode.label,
                                        color = when {
                                            isSelected -> primaryText
                                            isDisabledUltra -> secondaryText.copy(alpha = 0.55f)
                                            else -> secondaryText
                                        },
                                        fontFamily = InterFont,
                                        fontSize = 13.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Mode Summary + Performance Impact Meter + Ultra chip
                SettingsCard(tokens, modifier = Modifier.testTag("animations_mode_summary_card")) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = when (inspectedMode) {
                                        CustomizeMotionMode.AUTO -> Icons.Outlined.Speed
                                        CustomizeMotionMode.OFF -> Icons.Rounded.Check
                                        CustomizeMotionMode.LITE -> Icons.Outlined.Animation
                                        CustomizeMotionMode.FULL -> Icons.Outlined.AutoAwesomeMotion
                                        CustomizeMotionMode.ULTRA -> Icons.Outlined.AutoAwesome
                                    },
                                    contentDescription = null,
                                    tint = accent.linkColor(tokens.isDark),
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "${inspectedMode.label} Motion",
                                    fontFamily = InterFont,
                                    color = primaryText,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            if (inspectedMode == CustomizeMotionMode.ULTRA) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = Color(0xFFFEF3C7),
                                    border = BorderStroke(1.dp, Color(0xFFFDE68A)),
                                    modifier = Modifier.testTag("ultra_powerful_phone_chip")
                                ) {
                                    Text(
                                        text = "Needs a powerful phone",
                                        color = Color(0xFFB45309),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }

                        Text(
                            text = inspectedMode.description,
                            fontFamily = InterFont,
                            color = secondaryText,
                            fontSize = 13.sp,
                            lineHeight = 18.sp
                        )

                        // Performance impact meter
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Performance impact",
                                fontFamily = InterFont,
                                color = secondaryText,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                val meterTint = when (inspectedMode.impactLevelBars) {
                                    1 -> Color(0xFF16A34A)
                                    2 -> Color(0xFF2563EB)
                                    3 -> Color(0xFFD97706)
                                    else -> Color(0xFFDC2626)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                    for (i in 1..4) {
                                        Box(
                                            modifier = Modifier
                                                .size(width = 12.dp, height = 5.dp)
                                                .clip(RoundedCornerShape(999.dp))
                                                .background(
                                                    if (i <= inspectedMode.impactLevelBars) meterTint
                                                    else if (tokens.isDark) Color.White.copy(alpha = 0.14f) else Color(0xFFE2E8F0)
                                                )
                                        )
                                    }
                                }
                                Text(
                                    text = inspectedMode.impactLabel,
                                    fontFamily = InterFont,
                                    color = meterTint,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        if (inspectedMode == CustomizeMotionMode.ULTRA && !isUltraSelectable) {
                            HorizontalDivider(color = borderColor)
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = eligibility.plainReasonIfGated
                                        ?: "Requires Android 12+, 6 GB+ RAM, and non-low-RAM hardware.",
                                    color = Color(0xFFB45309),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                if (showRiskExplainForUltra) {
                                    Text(
                                        text = "Enabling Ultra on this device may cause dropped frames or extra battery use.",
                                        color = secondaryText,
                                        fontSize = 12.sp
                                    )
                                }
                                TextButton(
                                    onClick = {
                                        if (!showRiskExplainForUltra) {
                                            showRiskExplainForUltra = true
                                        } else {
                                            CustomizeMotionManager.enableUltraAnywayOnWeakDevice(context)
                                            previewCheckTrigger = System.currentTimeMillis()
                                        }
                                    },
                                    modifier = Modifier.testTag("ultra_enable_anyway_button")
                                ) {
                                    Text(
                                        text = if (showRiskExplainForUltra) "Confirm: Enable anyway" else "Enable anyway",
                                        color = accent.linkColor(tokens.isDark),
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Live Preview Card (kept light surface for Ultra aurora contrast or dark-adapted card)
                var previewThinkingAuraActive by remember { mutableStateOf(true) }
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = cardBg,
                    border = BorderStroke(1.dp, borderColor),
                    modifier = Modifier
                        .fillMaxWidth()
                        .customizeUltraSpecular3DTilt()
                        .testTag("animations_live_preview_card")
                ) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        // Live bottom multicolor AI Thinking Aura preview reflecting the selected motion tier
                        com.example.ui.components.SparkThinkingAura(
                            state = if (previewThinkingAuraActive) {
                                com.example.ui.components.ThinkingAuraState.THINKING
                            } else {
                                com.example.ui.components.ThinkingAuraState.IDLE
                            },
                            isDark = tokens.isDark,
                            auraHeight = 128.dp,
                            forcedTier = resolvedTier,
                            modifier = Modifier.align(Alignment.BottomCenter)
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Live Motion Preview",
                                        fontFamily = InterFont,
                                        color = primaryText,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    SlideCrossfadeValueText(
                                        text = when {
                                            resolvedTier == ResolvedMotionTier.OFF -> "Animations & Thinking Aura paused (Off)"
                                            resolvedTier == ResolvedMotionTier.ULTRA -> "Ultra Thinking Aura, springs & node blur active"
                                            previewSwitchChecked -> "Thinking Aura & spring physics active"
                                            else -> "Tap or drag controls to test"
                                        },
                                        color = secondaryText,
                                        fontSizeSp = 12
                                    )
                                }
                                StretchGlassSwitch(
                                    checked = previewSwitchChecked,
                                    onCheckedChange = {
                                        previewSwitchChecked = it
                                        previewCheckTrigger = System.currentTimeMillis()
                                    },
                                    testTag = "animations_preview_switch"
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            DetentStepSliderWithBubble(
                                label = "Detent spring & bubble",
                                stepValue = previewSliderStep,
                                stepLabels = listOf("Calm", "Balanced", "Snappy"),
                                onStepChange = {
                                    previewSliderStep = it
                                    previewCheckTrigger = System.currentTimeMillis()
                                },
                                testTag = "animations_preview_slider"
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "AI Thinking Aura (${resolvedTier.label})",
                                    fontFamily = InterFont,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = secondaryText
                                )
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = if (previewThinkingAuraActive) {
                                        accent.fillColor(tokens.isDark).copy(alpha = 0.14f)
                                    } else {
                                        if (tokens.isDark) Color(0xFF202024) else Color(0xFFF2F2F7)
                                    },
                                    border = BorderStroke(
                                        0.75.dp,
                                        if (previewThinkingAuraActive) {
                                            accent.linkColor(tokens.isDark).copy(alpha = 0.4f)
                                        } else {
                                            borderColor
                                        }
                                    ),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .clickable {
                                            SparkHaptics.lightTap(view)
                                            previewThinkingAuraActive = !previewThinkingAuraActive
                                        }
                                        .testTag("animations_preview_aura_toggle")
                                ) {
                                    Text(
                                        text = if (previewThinkingAuraActive) "Aura Active" else "Preview Aura",
                                        fontFamily = InterFont,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (previewThinkingAuraActive) {
                                            accent.linkColor(tokens.isDark)
                                        } else {
                                            primaryText
                                        },
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // 4 Category Switches + Ultra effects
                AnimationsCategorySwitchesSection(
                    categorySwitches = categorySwitches,
                    selectedMode = selectedMode,
                    ultraState = ultraState,
                    eligibility = eligibility,
                    onToggleChanged = { previewCheckTrigger = System.currentTimeMillis() }
                )

                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    TextButton(
                        onClick = {
                            SparkHaptics.lightTap(view)
                            CustomizeMotionManager.resetToRecommended(context)
                            inspectedMode = CustomizeMotionMode.AUTO
                            previewCheckTrigger = System.currentTimeMillis()
                        },
                        modifier = Modifier.testTag("animations_reset_to_recommended_button")
                    ) {
                        Text(
                            text = "Reset to recommended",
                            color = accent.linkColor(tokens.isDark),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Section 2: Merged Glass & blur, Edge lighting, Haptics
                SettingsSectionCaption("GLASS, LIGHTING & HAPTICS", tokens)
                SettingsCard(tokens) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                if (highlightedRowKey == "glass_level") accent.softFill(tokens.isDark)
                                else Color.Transparent
                            )
                            .padding(horizontal = 18.dp, vertical = 14.dp)
                            .testTag("account_row_glass_surface_level"),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.BlurOn,
                                contentDescription = null,
                                tint = primaryText,
                                modifier = Modifier.size(24.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Glass & blur",
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 16.sp,
                                    color = primaryText
                                )
                                Text(
                                    text = uiPrefs.glassSurfaceLevel.description,
                                    fontFamily = InterFont,
                                    fontSize = 13.sp,
                                    color = secondaryText
                                )
                            }
                        }

                        SparkSegmented(
                            options = GlassSurfaceLevel.entries.map { it.label },
                            selectedIndex = GlassSurfaceLevel.entries.indexOf(uiPrefs.glassSurfaceLevel).coerceAtLeast(1),
                            onOptionSelected = { idx ->
                                UiPrefs.setGlassSurfaceLevel(context, GlassSurfaceLevel.entries[idx])
                                SparkHaptics.tick(context)
                            },
                            testTagPrefix = "settings_glass_level"
                        )
                    }

                    SettingsHairlineDivider(tokens)

                    SettingsToggleRow(
                        icon = Icons.Outlined.Lightbulb,
                        title = "Edge lighting",
                        subtitle = "Subtle specular perimeter glow on active Spark surfaces",
                        checked = uiPrefs.edgeLightingEnabled,
                        onCheckedChange = { UiPrefs.setEdgeLightingEnabled(context, it) },
                        tokens = tokens,
                        rowKey = "edge_lighting",
                        highlightedRowKey = highlightedRowKey,
                        rowTestTag = "settings_row_edge_lighting",
                        switchTestTag = "switch_edge_lighting"
                    )

                    SettingsHairlineDivider(tokens)

                    SettingsToggleRow(
                        icon = Icons.Outlined.Vibration,
                        title = "Haptics",
                        subtitle = "Subtle tactile clicks on switches, sliders & sends",
                        checked = uiPrefs.haptics,
                        onCheckedChange = { UiPrefs.setHaptics(context, it) },
                        tokens = tokens,
                        rowKey = "haptics",
                        highlightedRowKey = highlightedRowKey,
                        rowTestTag = "settings_row_haptics",
                        switchTestTag = "switch_haptics"
                    )
                }
            }

            Spacer(modifier = Modifier.height(110.dp))
        }
    }
}
