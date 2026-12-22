package com.example.ui.screens.customize

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.customize.PersonalityRepository
import com.example.data.customize.PersonalitySettings
import com.example.data.customize.PersonalityStyle
import com.example.data.customize.SliderStepLevel
import com.example.ui.components.SparkBackButton
import com.example.ui.components.SparkIconButton
import com.example.ui.theme.InterFont
import com.example.util.SparkHaptics
import com.example.util.rememberIsReduceMotion
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun PersonalityScreen(
    isGuest: Boolean,
    onBack: () -> Unit,
    onRequestGoogleSignIn: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val reduceMotion = rememberIsReduceMotion()
    val syncState by PersonalityRepository.syncState.collectAsStateWithLifecycle()

    LaunchedEffect(context) {
        PersonalityRepository.initializeIfNeeded(context)
        com.example.data.memory.SparkMemoryEngine.ensureInitialized(context)
    }

    val defaultPersonaId by com.example.data.memory.SparkMemoryEngine.defaultPersonaId.collectAsStateWithLifecycle()
    val activePersona = remember(defaultPersonaId, isGuest) {
        com.example.data.memory.SparkMemoryEngine.resolvePersona(defaultPersonaId, isGuest)
    }

    val baseline = syncState.settings
    var draft by remember { mutableStateOf(baseline) }
    var initializedFromRepo by remember { mutableStateOf(false) }
    var styleMenuExpanded by remember { mutableStateOf(false) }
    var showPersonaSheet by remember { mutableStateOf(false) }
    var localError by remember { mutableStateOf<String?>(null) }
    var showSavedPill by remember { mutableStateOf(false) }

    // Sync baseline into draft when repository loads or remote/cloud save settles
    LaunchedEffect(baseline, syncState.isLoading) {
        if (!initializedFromRepo || (!syncState.isSaving && draft.hasSamePreferencesAs(baseline))) {
            draft = baseline
            initializedFromRepo = true
        }
    }

    val hasUnsavedChanges = remember(draft, baseline) {
        !draft.hasSamePreferencesAs(baseline)
    }
    val canTapSave = hasUnsavedChanges && !syncState.isSaving && !syncState.isLoading

    LaunchedEffect(showSavedPill) {
        if (showSavedPill) {
            delay(2200L)
            showSavedPill = false
        }
    }

    var savedCheckTriggerKey by remember { mutableStateOf(0L) }
    CustomizeFrameMonitorEffect()

    CustomizePredictiveBackWrapper(onBack = onBack) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(CustomizeColors.GroupedBg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .testTag("personality_screen")
    ) {
        // Top Header: Back button left, centered bold "Personality", ✓ save button right
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 10.dp)
        ) {
            SparkBackButton(
                onClick = onBack,
                contentDescription = "Back",
                testTag = "personality_back_button",
                modifier = Modifier.align(Alignment.CenterStart)
            )

            Text(
                text = "Personality",
                style = TextStyle(
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    lineHeight = 22.sp,
                    letterSpacing = (-0.25).sp,
                    color = CustomizeColors.PrimaryText
                ),
                modifier = Modifier
                    .align(Alignment.Center)
                    .testTag("personality_screen_title")
            )

            Row(
                modifier = Modifier.align(Alignment.CenterEnd),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                DrawOnCheckmarkBadge(triggerKey = savedCheckTriggerKey)
                if (syncState.isSaving) {
                    Box(
                        modifier = Modifier.size(48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.2.dp,
                            color = CustomizeColors.PrimaryText
                        )
                    }
                } else {
                    SparkIconButton(
                        icon = Icons.Rounded.Check,
                        contentDescription = if (canTapSave) "Save personality settings" else "No unsaved changes",
                        enabled = canTapSave,
                        selected = canTapSave,
                        tint = if (canTapSave) com.example.ui.theme.LocalSparkAccent.current.linkColor(false) else CustomizeColors.SecondaryText,
                        testTag = "personality_save_button",
                        onClick = {
                            localError = null
                            if (!syncState.isSignedIn || isGuest) {
                                localError = "Sign in with Google to save Personality to your cloud profile."
                                return@SparkIconButton
                            }
                            scope.launch {
                                val result = PersonalityRepository.saveFromUi(context, draft)
                                result.onSuccess { saved ->
                                    draft = saved
                                    SparkHaptics.tick(context)
                                    showSavedPill = true
                                    savedCheckTriggerKey = System.currentTimeMillis()
                                }.onFailure { err ->
                                    localError = err.localizedMessage
                                        ?: "Unable to save Personality settings."
                                }
                            }
                        }
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Honest status banners (Guest sign-in gate, Save confirmation, or Error)
            if (!syncState.isSignedIn || isGuest) {
                val shape = RoundedCornerShape(28.dp)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(CustomizeColors.CardBg, shape)
                        .border(0.75.dp, CustomizeColors.HairlineBorder, shape)
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = CustomizeColors.IconPersonality,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = "Sign in to sync Personality",
                            style = TextStyle(
                                fontFamily = InterFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp,
                                color = CustomizeColors.PrimaryText
                            )
                        )
                    }
                    Text(
                        text = "Personality settings are saved privately to your Google account so every chat and voice session adapts to your style.",
                        style = TextStyle(
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Normal,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            color = CustomizeColors.SecondaryText
                        )
                    )
                    Button(
                        onClick = {
                            SparkHaptics.tick(context)
                            onRequestGoogleSignIn()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CustomizeColors.PrimaryText,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("personality_signin_button")
                    ) {
                        Text(
                            text = "Sign in with Google",
                            style = TextStyle(
                                fontFamily = InterFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp
                            )
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = showSavedPill,
                enter = fadeIn(tween(150)),
                exit = fadeOut(tween(200))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0x1A34C759))
                        .border(0.75.dp, Color(0x4D34C759), RoundedCornerShape(16.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .testTag("personality_saved_banner")
                ) {
                    Text(
                        text = "Personality saved and active across Spark.",
                        style = TextStyle(
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 13.sp,
                            color = Color(0xFF1E7E34)
                        )
                    )
                }
            }

            val errorText = localError ?: syncState.errorMessage
            if (!errorText.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .customizeErrorShakeAndBorder(errorText, RoundedCornerShape(18.dp))
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0x14FF3B30))
                        .border(0.75.dp, Color(0x40FF3B30), RoundedCornerShape(18.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                        .testTag("personality_error_banner"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = Color(0xFFD92D20),
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = errorText,
                        style = TextStyle(
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            color = Color(0xFFD92D20)
                        )
                    )
                }
            }

            // Main Rounded Card: Style & Tone dropdown + 4 3-step sliders
            val cardShape = RoundedCornerShape(28.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .shadow(
                        elevation = 2.dp,
                        shape = cardShape,
                        ambientColor = Color.Black.copy(alpha = 0.04f),
                        spotColor = Color.Black.copy(alpha = 0.06f)
                    )
                    .clip(cardShape)
                    .background(CustomizeColors.CardBg, cardShape)
                    .border(0.75.dp, CustomizeColors.HairlineBorder, cardShape)
            ) {
                val activeStyle = draft.resolvedStyle()
                val activeAccentLink = com.example.ui.theme.LocalSparkAccent.current.linkColor(false)

                // Consolidated Persona row (Default Persona + Custom Personas)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 60.dp)
                        .clickable {
                            SparkHaptics.tick(context)
                            showPersonaSheet = true
                        }
                        .padding(horizontal = 18.dp, vertical = 14.dp)
                        .semantics(mergeDescendants = true) {
                            role = Role.Button
                            contentDescription = "Persona, ${activePersona.name}"
                        }
                        .testTag("personality_persona_row"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Persona",
                            style = TextStyle(
                                fontFamily = InterFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = 16.sp,
                                color = CustomizeColors.PrimaryText
                            )
                        )
                        Text(
                            text = "Default assistant role & custom personas",
                            style = TextStyle(
                                fontFamily = InterFont,
                                fontWeight = FontWeight.Normal,
                                fontSize = 13.sp,
                                color = CustomizeColors.SecondaryText
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Text(
                        text = activePersona.name,
                        style = TextStyle(
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 15.sp,
                            color = activeAccentLink
                        )
                    )

                    Spacer(modifier = Modifier.width(4.dp))

                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = CustomizeColors.ChevronTint,
                        modifier = Modifier.size(20.dp)
                    )
                }

                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 18.dp),
                    thickness = 0.75.dp,
                    color = CustomizeColors.HairlineBorder
                )

                // Style and tone dropdown row
                Box(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 60.dp)
                            .clickable {
                                SparkHaptics.tick(context)
                                styleMenuExpanded = true
                            }
                            .padding(horizontal = 18.dp, vertical = 14.dp)
                            .semantics(mergeDescendants = true) {
                                role = Role.Button
                                contentDescription = "Style and tone, ${activeStyle.label}"
                            }
                            .testTag("personality_style_row"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Style and tone",
                                style = TextStyle(
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 16.sp,
                                    color = CustomizeColors.PrimaryText
                                )
                            )
                            Text(
                                text = activeStyle.subtitle,
                                style = TextStyle(
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.Normal,
                                    fontSize = 13.sp,
                                    color = CustomizeColors.SecondaryText
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        Text(
                            text = activeStyle.label,
                            style = TextStyle(
                                fontFamily = InterFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = 15.sp,
                                color = activeAccentLink
                            )
                        )

                        Spacer(modifier = Modifier.width(4.dp))

                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = null,
                            tint = activeAccentLink,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    DropdownMenu(
                        expanded = styleMenuExpanded,
                        onDismissRequest = { styleMenuExpanded = false },
                        modifier = Modifier
                            .background(CustomizeColors.MainBg)
                            .width(260.dp)
                    ) {
                        PersonalityStyle.entries.forEach { styleOption ->
                            val isSelected = styleOption.id == activeStyle.id
                            DropdownMenuItem(
                                text = {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = styleOption.label,
                                                style = TextStyle(
                                                    fontFamily = InterFont,
                                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                                    fontSize = 15.sp,
                                                    color = CustomizeColors.PrimaryText
                                                )
                                            )
                                            Text(
                                                text = styleOption.subtitle,
                                                style = TextStyle(
                                                    fontFamily = InterFont,
                                                    fontWeight = FontWeight.Normal,
                                                    fontSize = 12.sp,
                                                    color = CustomizeColors.SecondaryText
                                                )
                                            )
                                        }
                                        if (isSelected) {
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = "Selected",
                                                tint = CustomizeColors.SparkBlue,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                },
                                onClick = {
                                    SparkHaptics.tick(context)
                                    draft = draft.copy(styleTone = styleOption.id)
                                    localError = null
                                    showSavedPill = false
                                    styleMenuExpanded = false
                                },
                                modifier = Modifier.testTag("personality_style_option_${styleOption.id.lowercase()}")
                            )
                        }
                    }
                }

                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 18.dp),
                    thickness = 0.75.dp,
                    color = CustomizeColors.HairlineBorder
                )

                // Slider 1: Warmth
                GlassCapsuleStepSliderRow(
                    title = "Warmth",
                    step = draft.warmth,
                    onStepChange = { newStep ->
                        draft = draft.copy(warmth = newStep)
                        localError = null
                        showSavedPill = false
                    },
                    reduceMotion = reduceMotion,
                    testTag = "personality_slider_warmth"
                )

                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 18.dp),
                    thickness = 0.75.dp,
                    color = CustomizeColors.HairlineBorder
                )

                // Slider 2: Enthusiasm
                GlassCapsuleStepSliderRow(
                    title = "Enthusiasm",
                    step = draft.enthusiasm,
                    onStepChange = { newStep ->
                        draft = draft.copy(enthusiasm = newStep)
                        localError = null
                        showSavedPill = false
                    },
                    reduceMotion = reduceMotion,
                    testTag = "personality_slider_enthusiasm"
                )

                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 18.dp),
                    thickness = 0.75.dp,
                    color = CustomizeColors.HairlineBorder
                )

                // Slider 3: Headers and lists
                GlassCapsuleStepSliderRow(
                    title = "Headers and lists",
                    step = draft.headersAndLists,
                    onStepChange = { newStep ->
                        draft = draft.copy(headersAndLists = newStep)
                        localError = null
                        showSavedPill = false
                    },
                    reduceMotion = reduceMotion,
                    testTag = "personality_slider_headers_lists"
                )

                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 18.dp),
                    thickness = 0.75.dp,
                    color = CustomizeColors.HairlineBorder
                )

                // Slider 4: Emoji
                GlassCapsuleStepSliderRow(
                    title = "Emoji",
                    step = draft.emoji,
                    onStepChange = { newStep ->
                        draft = draft.copy(emoji = newStep)
                        localError = null
                        showSavedPill = false
                    },
                    reduceMotion = reduceMotion,
                    testTag = "personality_slider_emoji"
                )
            }

            // Custom instructions card (max 1500 chars + live counter)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .shadow(
                        elevation = 2.dp,
                        shape = cardShape,
                        ambientColor = Color.Black.copy(alpha = 0.04f),
                        spotColor = Color.Black.copy(alpha = 0.06f)
                    )
                    .clip(cardShape)
                    .background(CustomizeColors.CardBg, cardShape)
                    .border(0.75.dp, CustomizeColors.HairlineBorder, cardShape)
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Custom instructions",
                        style = TextStyle(
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            color = CustomizeColors.PrimaryText
                        )
                    )
                    val charCount = draft.customInstructions.length
                    Text(
                        text = "$charCount / ${PersonalitySettings.MAX_CUSTOM_INSTRUCTIONS_LENGTH}",
                        style = TextStyle(
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.sp,
                            color = if (charCount >= PersonalitySettings.MAX_CUSTOM_INSTRUCTIONS_LENGTH - 80) {
                                Color(0xFFD97706)
                            } else {
                                CustomizeColors.SecondaryText
                            }
                        ),
                        modifier = Modifier.testTag("personality_instructions_counter")
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 120.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(CustomizeColors.GroupedBg)
                        .border(0.75.dp, CustomizeColors.HairlineBorder, RoundedCornerShape(16.dp))
                        .padding(14.dp)
                ) {
                    if (draft.customInstructions.isEmpty()) {
                        Text(
                            text = "Tell Spark how you prefer explanations, examples, or tone. Safety and tool permission rules always stay protected.",
                            style = TextStyle(
                                fontFamily = InterFont,
                                fontWeight = FontWeight.Normal,
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                                color = CustomizeColors.SecondaryText.copy(alpha = 0.8f)
                            )
                        )
                    }

                    BasicTextField(
                        value = draft.customInstructions,
                        onValueChange = { incoming ->
                            val clamped = incoming.take(PersonalitySettings.MAX_CUSTOM_INSTRUCTIONS_LENGTH)
                            if (clamped != draft.customInstructions) {
                                draft = draft.copy(customInstructions = clamped)
                                localError = null
                                showSavedPill = false
                            }
                        },
                        textStyle = TextStyle(
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Normal,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            color = CustomizeColors.PrimaryText
                        ),
                        cursorBrush = SolidColor(CustomizeColors.SparkBlue),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 92.dp)
                            .testTag("personality_custom_instructions_input")
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
    }

    if (showPersonaSheet) {
        com.example.ui.components.SparkPersonaSheet(
            selectedPersonaId = defaultPersonaId,
            isDefaultSelectorMode = true,
            isDark = false,
            onSelectPersona = { chosenId ->
                com.example.data.memory.SparkMemoryEngine.setDefaultPersonaId(context, chosenId)
                SparkHaptics.tick(context)
                showPersonaSheet = false
            },
            onDismiss = { showPersonaSheet = false }
        )
    }
}

/**
 * 3-step discrete slider (`0 = Less`, `1 = Default`, `2 = More`) with Spark's
 * translucent glass-capsule thumb, live floating value bubble, and light haptic snap on step transitions.
 */
@Composable
private fun GlassCapsuleStepSliderRow(
    title: String,
    step: Int,
    onStepChange: (Int) -> Unit,
    reduceMotion: Boolean,
    testTag: String
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val tier = rememberResolvedCustomizeMotionTier()
    val normalizedStep = step.coerceIn(0, 2)
    val currentLevel = SliderStepLevel.fromStep(normalizedStep)

    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember(normalizedStep) { mutableFloatStateOf(normalizedStep / 2f) }

    val targetFraction = if (isDragging) dragFraction else normalizedStep / 2f
    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = if (reduceMotion || isDragging) {
            tween(0)
        } else {
            spring(dampingRatio = 0.78f, stiffness = 520f)
        },
        label = "${testTag}_fraction"
    )

    val thumbWidth by animateDpAsState(
        targetValue = if (isDragging && !reduceMotion) 40.dp else 34.dp,
        animationSpec = if (reduceMotion) tween(0) else spring(dampingRatio = 0.75f, stiffness = 480f),
        label = "${testTag}_thumb_width"
    )

    val bubbleScale by animateFloatAsState(
        targetValue = if (isDragging && tier != ResolvedMotionTier.OFF) 1f else 0f,
        animationSpec = CustomizeMotionSpec.bouncySpring(),
        label = "${testTag}_bubble_scale"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 14.dp)
            .testTag(testTag),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = TextStyle(
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 15.sp,
                    color = CustomizeColors.PrimaryText
                )
            )
            SlideCrossfadeValueText(
                text = currentLevel.displayLabel,
                color = if (normalizedStep == 1) CustomizeColors.SecondaryText else CustomizeColors.SparkBlue,
                fontSizeSp = 13,
                fontWeight = FontWeight.Medium
            )
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            val totalWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
            val thumbWidthPx = with(density) { thumbWidth.toPx() }
            val usableTrackPx = (totalWidthPx - thumbWidthPx).coerceAtLeast(1f)

            val snapAndNotify: (Float) -> Unit = { xPx ->
                val rawFraction = ((xPx - thumbWidthPx / 2f) / usableTrackPx).coerceIn(0f, 1f)
                val snappedStep = (rawFraction * 2f).roundToInt().coerceIn(0, 2)
                dragFraction = rawFraction
                if (snappedStep != normalizedStep) {
                    SparkHaptics.tick(context)
                    onStepChange(snappedStep)
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(normalizedStep) {
                        detectTapGestures { offset ->
                            val rawFraction = ((offset.x - thumbWidthPx / 2f) / usableTrackPx).coerceIn(0f, 1f)
                            val snapped = (rawFraction * 2f).roundToInt().coerceIn(0, 2)
                            if (snapped != normalizedStep) {
                                SparkHaptics.tick(context)
                                onStepChange(snapped)
                            }
                        }
                    }
                    .pointerInput(normalizedStep) {
                        detectHorizontalDragGestures(
                            onDragStart = { startOffset ->
                                isDragging = true
                                snapAndNotify(startOffset.x)
                            },
                            onHorizontalDrag = { change, _ ->
                                change.consume()
                                snapAndNotify(change.position.x)
                            },
                            onDragEnd = {
                                isDragging = false
                                dragFraction = normalizedStep / 2f
                            },
                            onDragCancel = {
                                isDragging = false
                                dragFraction = normalizedStep / 2f
                            }
                        )
                    },
                contentAlignment = Alignment.CenterStart
            ) {
                // Background track
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 17.dp)
                        .height(5.dp)
                        .clip(CircleShape)
                        .background(CustomizeColors.HairlineBorder)
                ) {
                    // Active fill segment
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(animatedFraction.coerceIn(0.02f, 1f))
                            .height(5.dp)
                            .clip(CircleShape)
                            .background(CustomizeColors.SparkBlue.copy(alpha = 0.78f))
                    )
                }

                // 3 discrete step stop dots
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 15.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    for (stopIndex in 0..2) {
                        val reached = stopIndex <= normalizedStep
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(
                                    if (reached) CustomizeColors.SparkBlue else Color(0xFFD1D1D6)
                                )
                        )
                    }
                }

                val thumbOffsetPx = (animatedFraction * usableTrackPx).roundToInt()

                // Live value bubble over the slider thumb
                Box(
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                x = thumbOffsetPx,
                                y = with(density) { (-24).dp.roundToPx() }
                            )
                        }
                        .graphicsLayer {
                            scaleX = bubbleScale
                            scaleY = bubbleScale
                            alpha = bubbleScale.coerceIn(0f, 1f)
                        }
                        .clip(RoundedCornerShape(999.dp))
                        .background(CustomizeColors.PrimaryText)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = currentLevel.displayLabel,
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                // Glass-capsule thumb
                val thumbRimColor = Color.White.copy(alpha = 0.92f)
                val thumbBgBrush = Brush.verticalGradient(
                    colors = listOf(
                        Color(0xF5FFFFFF),
                        Color(0xD9F8F9FB)
                    )
                )

                Box(
                    modifier = Modifier
                        .offset { IntOffset(x = thumbOffsetPx, y = 0) }
                        .width(thumbWidth)
                        .height(22.dp)
                        .shadow(
                            elevation = if (isDragging) 6.dp else 3.dp,
                            shape = CircleShape,
                            ambientColor = Color.Black.copy(alpha = 0.14f),
                            spotColor = Color.Black.copy(alpha = 0.18f)
                        )
                        .clip(CircleShape)
                        .background(thumbBgBrush, CircleShape)
                        .border(1.dp, thumbRimColor, CircleShape)
                        .border(0.5.dp, Color(0x26000000), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    // Subtle center grip indicator
                    Box(
                        modifier = Modifier
                            .width(12.dp)
                            .height(2.dp)
                            .clip(CircleShape)
                            .background(Color(0x33111111))
                    )
                }
            }
        }

        // Clickable step labels (Less · Default · More)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            SliderStepLevel.entries.forEach { level ->
                val isSelected = level.step == normalizedStep
                val labelColor by animateColorAsState(
                    targetValue = if (isSelected) CustomizeColors.PrimaryText else CustomizeColors.SecondaryText,
                    animationSpec = tween(if (reduceMotion) 0 else 140),
                    label = "${testTag}_label_${level.step}"
                )
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 32.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            if (level.step != normalizedStep) {
                                SparkHaptics.tick(context)
                                onStepChange(level.step)
                            }
                        }
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    contentAlignment = when (level.step) {
                        0 -> Alignment.CenterStart
                        2 -> Alignment.CenterEnd
                        else -> Alignment.Center
                    }
                ) {
                    Text(
                        text = level.displayLabel,
                        style = TextStyle(
                            fontFamily = InterFont,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            fontSize = 12.sp,
                            color = labelColor
                        )
                    )
                }
            }
        }
    }
}
