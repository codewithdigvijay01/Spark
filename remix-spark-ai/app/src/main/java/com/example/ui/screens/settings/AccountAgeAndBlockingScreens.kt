package com.example.ui.screens.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Cake
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.account.AgeGroupProvider
import com.example.data.account.AgeVerificationSource
import com.example.data.account.AgeVerificationState
import com.example.data.account.GoogleBirthdayAuthOutcome
import com.example.data.account.GooglePeopleAgeVerifier
import com.example.data.account.SparkAgeGroup
import com.example.data.repository.UserRepository
import com.example.ui.components.GlassSheet
import com.example.ui.components.GoogleLogo
import com.example.ui.components.SparkBrandLogo
import com.example.ui.screens.customize.DrawOnCheckmarkBadge
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalSparkAccent
import com.example.ui.theme.SparkTokens
import com.example.util.SparkHaptics
import com.example.util.glassPress
import java.time.LocalDate
import java.time.Month
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.launch

@Composable
internal fun AccountAgeScreen(
    tokens: SparkTokens,
    isGuest: Boolean,
    userEmail: String,
    ageState: AgeVerificationState,
    highlightedRowKey: String?,
    onBack: () -> Unit,
    onOpenVerifySheet: () -> Unit
) {
    val primaryText = if (tokens.isDark) Color.White else SettingsPalette.LightTitle
    val secondaryText = if (tokens.isDark) tokens.secondary else SettingsPalette.LightSecondary
    val verifyLinkBlue = if (tokens.isDark) Color(0xFF60A5FA) else Color(0xFF2563EB)
    val isHighlighted = highlightedRowKey == "account_age"

    val sourceCaption = when (ageState.source) {
        AgeVerificationSource.GOOGLE -> "Verified by Google account"
        AgeVerificationSource.SELF -> "Self-declared"
        AgeVerificationSource.NONE -> "Not yet verified"
    }

    Column(
        modifier = settingsPageModifier(tokens, Modifier.fillMaxSize())
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("settings_screen_account_age"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 580.dp)
        ) {
            Spacer(modifier = Modifier.height(8.dp))
            SettingsSubHeader(
                title = "Age",
                tokens = tokens,
                onBack = onBack
            )
            Spacer(modifier = Modifier.height(16.dp))

            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                SettingsSectionCaption("AGE GROUP", tokens)
                SettingsCard(tokens) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 64.dp)
                            .background(
                                if (isHighlighted) verifyLinkBlue.copy(alpha = 0.08f)
                                else Color.Transparent
                            )
                            .clickable { onOpenVerifySheet() }
                            .padding(horizontal = 18.dp, vertical = 14.dp)
                            .testTag("age_screen_status_row"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Cake,
                            contentDescription = null,
                            tint = primaryText,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = ageState.ageGroup.displayLabel,
                                fontFamily = InterFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 16.sp,
                                color = primaryText,
                                modifier = Modifier.testTag("age_screen_group_label")
                            )
                            Text(
                                text = sourceCaption,
                                fontFamily = InterFont,
                                fontSize = 12.5.sp,
                                color = secondaryText,
                                modifier = Modifier.testTag("age_screen_source_label")
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onOpenVerifySheet() }
                                .padding(horizontal = 6.dp, vertical = 8.dp)
                                .testTag("age_screen_verify_cta")
                        ) {
                            Text(
                                text = "Verify age",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.5.sp,
                                color = verifyLinkBlue
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = "Verify age",
                                tint = verifyLinkBlue,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                SettingsCard(tokens) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = null,
                            tint = secondaryText,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "Privacy-first age checks",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                color = primaryText
                            )
                            Text(
                                text = "Your age group is calculated on this device. Spark saves only the age category (Child under 13, Teen 13–17, or Adult 18+), the verification source, and when it was checked — never your date of birth.",
                                fontFamily = InterFont,
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                                color = secondaryText
                            )
                        }
                    }
                }

                if (isGuest && userEmail.isBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Sign in with Google or verify using birth month and year inside Verify age.",
                        fontFamily = InterFont,
                        fontSize = 12.5.sp,
                        color = secondaryText,
                        modifier = Modifier.padding(horizontal = 6.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(110.dp))
        }
    }
}

internal sealed class AgeVerifySheetFeedback {
    data object Idle : AgeVerifySheetFeedback()
    data class GoogleVerified(
        val group: SparkAgeGroup,
        val checkTrigger: Long
    ) : AgeVerifySheetFeedback()
    data class MissingGoogleBirthday(val reason: String) : AgeVerifySheetFeedback()
    data class Error(val message: String, val details: String?) : AgeVerifySheetFeedback()
    data class SelfDeclaredSaved(
        val group: SparkAgeGroup,
        val checkTrigger: Long
    ) : AgeVerifySheetFeedback()
}

@Composable
internal fun AgeVerifyModalSheet(
    visible: Boolean,
    isGuest: Boolean,
    userEmail: String,
    tokens: SparkTokens,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val accent = LocalSparkAccent.current
    val coroutineScope = rememberCoroutineScope()

    val currentYear = remember { LocalDate.now().year }
    var isAuthorizing by remember(visible) { mutableStateOf(false) }
    var feedback by remember(visible) { mutableStateOf<AgeVerifySheetFeedback>(AgeVerifySheetFeedback.Idle) }
    var showSelfDeclarePicker by remember(visible) { mutableStateOf(false) }
    var selectedMonth by remember(visible) { mutableIntStateOf(1) }
    var selectedYear by remember(visible) { mutableIntStateOf((currentYear - 20).coerceAtLeast(1920)) }
    var copiedDetails by remember(visible) { mutableStateOf(false) }
    var checkmarkCounter by remember { mutableLongStateOf(0L) }

    fun persistGroupSelection(
        group: SparkAgeGroup,
        source: AgeVerificationSource
    ) {
        val verifiedAt = System.currentTimeMillis()
        AgeGroupProvider.setVerifiedAgeGroup(
            context = context,
            ageGroup = group,
            source = source,
            verifiedAt = verifiedAt
        )
        if (!isGuest) {
            coroutineScope.launch {
                runCatching {
                    UserRepository(context).updateAgeVerification(
                        ageGroupWire = group.wireKey,
                        ageSourceWire = source.wireKey,
                        verifiedAt = verifiedAt
                    )
                }
            }
        }
    }

    fun applyGoogleOutcome(outcome: GoogleBirthdayAuthOutcome) {
        isAuthorizing = false
        when (outcome) {
            is GoogleBirthdayAuthOutcome.Verified -> {
                persistGroupSelection(outcome.ageGroup, AgeVerificationSource.GOOGLE)
                checkmarkCounter += 1L
                feedback = AgeVerifySheetFeedback.GoogleVerified(
                    group = outcome.ageGroup,
                    checkTrigger = checkmarkCounter
                )
            }
            is GoogleBirthdayAuthOutcome.MissingBirthday -> {
                // Never show a fake verified state; explain plainly and offer Google link + fallback picker
                feedback = AgeVerifySheetFeedback.MissingGoogleBirthday(outcome.reason)
                showSelfDeclarePicker = true
            }
            is GoogleBirthdayAuthOutcome.Cancelled -> {
                feedback = AgeVerifySheetFeedback.Error(
                    message = outcome.message,
                    details = null
                )
            }
            is GoogleBirthdayAuthOutcome.Failed -> {
                feedback = AgeVerifySheetFeedback.Error(
                    message = outcome.userMessage,
                    details = outcome.details
                )
            }
            is GoogleBirthdayAuthOutcome.NeedsResolution -> Unit
        }
    }

    val consentResolutionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { activityResult ->
        coroutineScope.launch {
            val resolvedOutcome = GooglePeopleAgeVerifier.handleResolutionActivityResult(
                context = context,
                resultCode = activityResult.resultCode,
                data = activityResult.data
            )
            applyGoogleOutcome(resolvedOutcome)
        }
    }

    fun startGoogleVerification() {
        if (isAuthorizing) return
        SparkHaptics.tick(context)
        if (isGuest) {
            feedback = AgeVerifySheetFeedback.Error(
                message = "Sign in with a Google account first to verify from your Google birthday, or enter birth month & year below.",
                details = null
            )
            showSelfDeclarePicker = true
            return
        }
        isAuthorizing = true
        feedback = AgeVerifySheetFeedback.Idle
        copiedDetails = false
        coroutineScope.launch {
            when (val outcome = GooglePeopleAgeVerifier.requestBirthdayVerification(context, userEmail)) {
                is GoogleBirthdayAuthOutcome.NeedsResolution -> {
                    try {
                        consentResolutionLauncher.launch(outcome.intentSenderRequest)
                    } catch (e: Exception) {
                        isAuthorizing = false
                        feedback = AgeVerifySheetFeedback.Error(
                            message = "Couldn't open Google permission prompt.",
                            details = e::class.java.simpleName
                        )
                    }
                }
                else -> applyGoogleOutcome(outcome)
            }
        }
    }

    GlassSheet(
        visible = visible,
        onDismiss = { if (!isAuthorizing) onDismiss() },
        sheetId = "account_age_verify_sheet",
        isLightTheme = !tokens.isDark,
        testTag = "account_age_verify_sheet"
    ) {
        val textColor = if (tokens.isDark) Color.White else SettingsPalette.LightTitle
        val secondaryColor = if (tokens.isDark) tokens.secondary else SettingsPalette.LightSecondary
        val cardSurface = if (tokens.isDark) Color.White.copy(alpha = 0.08f) else SettingsPalette.LightPageBg
        val borderStroke = if (tokens.isDark) Color.White.copy(alpha = 0.14f) else SettingsPalette.LightBorder
        val verifyLinkBlue = if (tokens.isDark) Color(0xFF60A5FA) else Color(0xFF2563EB)

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Verify your age",
                fontFamily = InterFont,
                fontWeight = FontWeight.Bold,
                fontSize = 19.sp,
                color = textColor
            )
            Text(
                text = "Checks your age group on-device without storing your date of birth.",
                fontFamily = InterFont,
                fontSize = 13.5.sp,
                color = secondaryColor
            )

            // Verified by Google Account result card with DrawOnCheckmarkBadge
            when (val currentFeedback = feedback) {
                is AgeVerifySheetFeedback.GoogleVerified -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color(0xFF16A34A).copy(alpha = 0.12f))
                            .border(1.dp, Color(0xFF16A34A).copy(alpha = 0.30f), RoundedCornerShape(18.dp))
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                            .testTag("age_verify_google_result_card"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        DrawOnCheckmarkBadge(
                            triggerKey = currentFeedback.checkTrigger,
                            tint = Color(0xFF16A34A),
                            size = 24.dp
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Verified by Google account • ${currentFeedback.group.shortLabel}",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.5.sp,
                                color = textColor
                            )
                            Text(
                                text = "Saved age group only (${currentFeedback.group.displayLabel}).",
                                fontFamily = InterFont,
                                fontSize = 12.5.sp,
                                color = secondaryColor
                            )
                        }
                    }
                }

                is AgeVerifySheetFeedback.SelfDeclaredSaved -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(accent.softFill(tokens.isDark))
                            .border(1.dp, verifyLinkBlue.copy(alpha = 0.25f), RoundedCornerShape(18.dp))
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                            .testTag("age_verify_self_result_card"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        DrawOnCheckmarkBadge(
                            triggerKey = currentFeedback.checkTrigger,
                            tint = verifyLinkBlue,
                            size = 22.dp
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Self-declared • ${currentFeedback.group.shortLabel}",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.5.sp,
                                color = textColor
                            )
                            Text(
                                text = "Saved age group only (${currentFeedback.group.displayLabel}).",
                                fontFamily = InterFont,
                                fontSize = 12.5.sp,
                                color = secondaryColor
                            )
                        }
                    }
                }

                is AgeVerifySheetFeedback.MissingGoogleBirthday -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(cardSurface)
                            .border(1.dp, borderStroke, RoundedCornerShape(16.dp))
                            .padding(14.dp)
                            .testTag("age_verify_missing_birthday_card"),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "No complete birthday found",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = textColor
                        )
                        Text(
                            text = currentFeedback.reason,
                            fontFamily = InterFont,
                            fontSize = 13.sp,
                            color = secondaryColor
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (tokens.isDark) Color.White.copy(alpha = 0.10f) else Color.White
                                )
                                .border(1.dp, borderStroke, RoundedCornerShape(12.dp))
                                .clickable {
                                    SparkHaptics.tick(context)
                                    openGoogleAccountBirthdayPage(context)
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                .testTag("age_verify_open_google_account"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                                contentDescription = null,
                                tint = verifyLinkBlue,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Update birthday in Google Account",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.5.sp,
                                color = verifyLinkBlue
                            )
                        }
                    }
                }

                is AgeVerifySheetFeedback.Error -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(SettingsPalette.DangerRed.copy(alpha = 0.10f))
                            .border(1.dp, SettingsPalette.DangerRed.copy(alpha = 0.28f), RoundedCornerShape(16.dp))
                            .padding(14.dp)
                            .testTag("age_verify_error_card"),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ErrorOutline,
                                contentDescription = null,
                                tint = SettingsPalette.DangerRed,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = currentFeedback.message,
                                fontFamily = InterFont,
                                fontSize = 13.sp,
                                color = textColor,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (!currentFeedback.details.isNullOrBlank()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                            cm?.setPrimaryClip(
                                                ClipData.newPlainText("Spark age error", currentFeedback.details)
                                            )
                                            copiedDetails = true
                                        }
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.ContentCopy,
                                        contentDescription = "Copy error details",
                                        tint = secondaryColor,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = if (copiedDetails) "Copied" else "Copy details",
                                        fontFamily = InterFont,
                                        fontSize = 12.sp,
                                        color = secondaryColor
                                    )
                                }
                            }
                        }
                    }
                }

                AgeVerifySheetFeedback.Idle -> Unit
            }

            // Primary option: Verify with Google account
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 50.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(accent.fillColor(tokens.isDark))
                    .glassPress(enabled = !isAuthorizing, onClick = ::startGoogleVerification)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .testTag("age_verify_with_google_button"),
                contentAlignment = Alignment.Center
            ) {
                if (isAuthorizing) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = accent.onFillColor(tokens.isDark)
                        )
                        Text(
                            text = "Checking Google account...",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            color = accent.onFillColor(tokens.isDark)
                        )
                    }
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        GoogleLogo(size = 18.dp)
                        Text(
                            text = "Verify with Google account",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            color = accent.onFillColor(tokens.isDark)
                        )
                    }
                }
            }

            // Toggle fallback self-declared month + year picker
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(cardSurface)
                    .border(1.dp, borderStroke, RoundedCornerShape(14.dp))
                    .clickable {
                        SparkHaptics.tick(context)
                        showSelfDeclarePicker = !showSelfDeclarePicker
                    }
                    .padding(horizontal = 14.dp, vertical = 12.dp)
                    .testTag("age_verify_toggle_self_picker"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Enter birth month & year instead",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 14.sp,
                    color = textColor
                )
                Text(
                    text = if (showSelfDeclarePicker) "Hide" else "Select",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.5.sp,
                    color = verifyLinkBlue
                )
            }

            AnimatedVisibility(visible = showSelfDeclarePicker) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(cardSurface)
                        .border(1.dp, borderStroke, RoundedCornerShape(18.dp))
                        .padding(14.dp)
                        .testTag("age_self_declare_picker"),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Birth month",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = secondaryColor
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        for (m in 1..12) {
                            val selected = selectedMonth == m
                            val monthName = Month.of(m).getDisplayName(TextStyle.SHORT, Locale.getDefault())
                            Box(
                                modifier = Modifier
                                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (selected) accent.fillColor(tokens.isDark)
                                        else if (tokens.isDark) Color.White.copy(alpha = 0.08f)
                                        else Color.White
                                    )
                                    .border(1.dp, borderStroke, RoundedCornerShape(12.dp))
                                    .clickable {
                                        SparkHaptics.tick(context)
                                        selectedMonth = m
                                    }
                                    .padding(horizontal = 12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = monthName,
                                    fontFamily = InterFont,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    fontSize = 13.sp,
                                    color = if (selected) accent.onFillColor(tokens.isDark) else textColor
                                )
                            }
                        }
                    }

                    Text(
                        text = "Birth year",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = secondaryColor
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minWidth = 52.dp, minHeight = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (tokens.isDark) Color.White.copy(alpha = 0.10f) else Color.White)
                                .border(1.dp, borderStroke, RoundedCornerShape(12.dp))
                                .clickable {
                                    SparkHaptics.tick(context)
                                    selectedYear = (selectedYear - 1).coerceAtLeast(1920)
                                }
                                .testTag("age_year_minus_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "−",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp,
                                color = textColor
                            )
                        }

                        Text(
                            text = selectedYear.toString(),
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp,
                            color = textColor,
                            modifier = Modifier.testTag("age_selected_year_text")
                        )

                        Box(
                            modifier = Modifier
                                .defaultMinSize(minWidth = 52.dp, minHeight = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (tokens.isDark) Color.White.copy(alpha = 0.10f) else Color.White)
                                .border(1.dp, borderStroke, RoundedCornerShape(12.dp))
                                .clickable {
                                    SparkHaptics.tick(context)
                                    selectedYear = (selectedYear + 1).coerceAtMost(currentYear)
                                }
                                .testTag("age_year_plus_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "+",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp,
                                color = textColor
                            )
                        }
                    }

                    // Quick year presets for fast tapping
                    val quickYears = remember(currentYear) {
                        listOf(
                            currentYear - 10,
                            currentYear - 15,
                            currentYear - 21,
                            currentYear - 30
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        quickYears.forEach { presetYear ->
                            val isSelectedYear = selectedYear == presetYear
                            Box(
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (isSelectedYear) accent.fillColor(tokens.isDark)
                                        else if (tokens.isDark) Color.White.copy(alpha = 0.08f)
                                        else Color.White
                                    )
                                    .border(1.dp, borderStroke, RoundedCornerShape(12.dp))
                                    .clickable {
                                        SparkHaptics.tick(context)
                                        selectedYear = presetYear
                                    }
                                    .padding(horizontal = 12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = presetYear.toString(),
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 13.sp,
                                    color = if (isSelectedYear) accent.onFillColor(tokens.isDark) else textColor
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(accent.fillColor(tokens.isDark))
                            .glassPress {
                                SparkHaptics.tick(context)
                                val computedGroup = AgeGroupProvider.classifyBirthdayOnDevice(
                                    year = selectedYear,
                                    month = selectedMonth,
                                    day = null
                                )
                                if (computedGroup == SparkAgeGroup.UNVERIFIED) {
                                    feedback = AgeVerifySheetFeedback.Error(
                                        message = "Please choose a valid past birth month and year.",
                                        details = null
                                    )
                                } else {
                                    persistGroupSelection(computedGroup, AgeVerificationSource.SELF)
                                    checkmarkCounter += 1L
                                    feedback = AgeVerifySheetFeedback.SelfDeclaredSaved(
                                        group = computedGroup,
                                        checkTrigger = checkmarkCounter
                                    )
                                    if (computedGroup == SparkAgeGroup.CHILD_UNDER_13) {
                                        onDismiss()
                                    }
                                }
                            }
                            .testTag("age_self_declare_save_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Confirm age group",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.5.sp,
                            color = accent.onFillColor(tokens.isDark)
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
    }
}

private fun openGoogleAccountBirthdayPage(context: Context) {
    try {
        val intent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://myaccount.google.com/birthday")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Exception) {
    }
}

/**
 * Blocks app usage cleanly when [AgeGroupProvider.isUnder13Blocked] is true.
 * Offers a clear, kind explanation and lets the user sign out / switch to a 13+ Google account.
 */
@Composable
fun Under13BlockedScreen(
    tokens: SparkTokens,
    isGuest: Boolean,
    onSignOutClick: () -> Unit,
    onSignInDifferentAccountClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val accent = LocalSparkAccent.current
    val primaryText = if (tokens.isDark) Color.White else SettingsPalette.LightTitle
    val secondaryText = if (tokens.isDark) tokens.secondary else SettingsPalette.LightSecondary

    Column(
        modifier = modifier
            .fillMaxSize()
            .then(settingsPageModifier(tokens))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp)
            .testTag("under_13_blocked_screen"),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 460.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(if (tokens.isDark) Color(0xFF0E1D3B) else Color.White)
                .border(
                    1.dp,
                    if (tokens.isDark) Color.White.copy(alpha = 0.14f) else SettingsPalette.LightBorder,
                    RoundedCornerShape(28.dp)
                )
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(accent.softFill(tokens.isDark)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Shield,
                    contentDescription = null,
                    tint = primaryText,
                    modifier = Modifier.size(28.dp)
                )
            }

            SparkBrandLogo(
                size = 24.dp,
                tint = primaryText
            )

            Text(
                text = "Spark isn't available for users under 13",
                fontFamily = InterFont,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                lineHeight = 26.sp,
                color = primaryText,
                textAlign = TextAlign.Center,
                modifier = Modifier.testTag("under_13_blocked_title")
            )

            Text(
                text = "To keep younger users safe, individual Spark accounts require being at least 13 years old. Access to this account is paused, and your exact date of birth wasn't saved.",
                fontFamily = InterFont,
                fontSize = 14.5.sp,
                lineHeight = 21.sp,
                color = secondaryText,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(4.dp))

            if (!isGuest) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 50.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(accent.fillColor(tokens.isDark))
                        .glassPress {
                            SparkHaptics.tick(context)
                            onSignOutClick()
                        }
                        .testTag("under_13_sign_out_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Sign out and switch account",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        color = accent.onFillColor(tokens.isDark)
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 50.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(accent.fillColor(tokens.isDark))
                        .glassPress {
                            SparkHaptics.tick(context)
                            onSignInDifferentAccountClick()
                        }
                        .testTag("under_13_signin_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GoogleLogo(size = 16.dp)
                        Text(
                            text = "Sign in with Google",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            color = accent.onFillColor(tokens.isDark)
                        )
                    }
                }
            }
        }
    }
}
