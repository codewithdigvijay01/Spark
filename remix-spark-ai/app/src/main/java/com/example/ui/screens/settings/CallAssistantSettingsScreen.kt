package com.example.ui.screens.settings

import android.app.Activity
import android.provider.ContactsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.PhoneInTalk
import androidx.compose.material.icons.outlined.PrivacyTip
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.callassistant.CallAssistantCapabilityChecker
import com.example.data.callassistant.CallAssistantLanguage
import com.example.data.callassistant.CallAssistantPolicyEngine
import com.example.data.callassistant.CallAssistantStore
import com.example.data.callassistant.EligibleContactsPolicy
import com.example.data.callassistant.UnknownCallerPolicy
import com.example.ui.components.SparkSwitch
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalSparkAccent
import com.example.ui.theme.SparkTokens
import com.example.util.SparkHaptics
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Part 13 — Optional Transparent AI Call Assistant Settings Screen.
 *
 * Strictly disabled by default, requires explicit consent, requests Android CallScreeningService
 * role gracefully (declining preserves normal phone behavior), never secretly records audio,
 * and honestly discloses OS & offline boundaries.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CallAssistantSettingsScreen(
    tokens: SparkTokens,
    ownerDisplayName: String,
    highlightedRowKey: String?,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val accent = LocalSparkAccent.current
    val accentColor = accent.fillColor(tokens.isDark)

    val config by CallAssistantStore.config.collectAsState()
    val records by CallAssistantStore.records.collectAsState()
    var capabilities by remember { mutableStateOf(CallAssistantCapabilityChecker.inspect(context)) }
    var showConsentDialog by remember { mutableStateOf(false) }
    var roleNotice by remember { mutableStateOf<String?>(null) }

    val primaryText = if (tokens.isDark) Color.White else SettingsPalette.LightTitle
    val secondaryText = if (tokens.isDark) tokens.secondary else SettingsPalette.LightSecondary

    LaunchedEffect(ownerDisplayName) {
        CallAssistantStore.init(context)
        if (ownerDisplayName.isNotBlank() && config.ownerDisplayName == "the user") {
            CallAssistantStore.updateConfig(context) { it.copy(ownerDisplayName = ownerDisplayName) }
        }
        capabilities = CallAssistantCapabilityChecker.inspect(context)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                capabilities = CallAssistantCapabilityChecker.inspect(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val roleRequestLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        capabilities = CallAssistantCapabilityChecker.inspect(context)
        if (result.resultCode == Activity.RESULT_OK && capabilities.holdsCallScreeningRole) {
            roleNotice = "Call Screening role granted. Spark will follow your selected rules."
        } else {
            roleNotice = "Call Screening role was not granted. Normal system calling remains unchanged."
        }
    }

    val contactPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickContact()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        try {
            val cr = context.contentResolver
            var contactId: String? = null
            cr.query(uri, arrayOf(ContactsContract.Contacts._ID), null, null, null)?.use { c ->
                if (c.moveToFirst()) contactId = c.getString(0)
            }
            if (!contactId.isNullOrBlank()) {
                cr.query(
                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
                    "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID} = ?",
                    arrayOf(contactId),
                    null
                )?.use { p ->
                    if (p.moveToFirst()) {
                        val number = p.getString(0).orEmpty().trim()
                        val normalized = CallAssistantPolicyEngine.normalizeNumber(number)
                        if (normalized.isNotBlank()) {
                            CallAssistantStore.updateConfig(context) { cfg ->
                                cfg.copy(
                                    eligibleContactsPolicy = EligibleContactsPolicy.SELECTED_CONTACTS,
                                    eligibleContactNumbers = cfg.eligibleContactNumbers + normalized
                                )
                            }
                        }
                    }
                }
            }
        } catch (_: Exception) {
            roleNotice = "Could not read contact phone number. Normal calling is unaffected."
        }
    }

    Column(
        modifier = settingsPageModifier(tokens, Modifier.fillMaxSize())
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("settings_screen_call_assistant"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 580.dp)
        ) {
            Spacer(modifier = Modifier.height(8.dp))
            SettingsSubHeader(
                title = "Call Assistant",
                tokens = tokens,
                onBack = onBack
            )
            Spacer(modifier = Modifier.height(12.dp))

            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                // Master control
                SettingsSectionCaption("OPTIONAL CALL SCREENING", tokens)
                SettingsCard(tokens) {
                    SettingsToggleRow(
                        icon = Icons.Outlined.PhoneInTalk,
                        title = "Enable AI Call Assistant",
                        subtitle = if (config.enabled) {
                            "Active for selected rules. You can always answer manually."
                        } else {
                            "Disabled by default. Normal phone behavior applies."
                        },
                        checked = config.enabled,
                        onCheckedChange = { wantEnable ->
                            SparkHaptics.tick(context)
                            if (wantEnable) {
                                if (!config.consentAccepted) {
                                    showConsentDialog = true
                                } else {
                                    CallAssistantStore.updateConfig(context) { it.copy(enabled = true) }
                                }
                            } else {
                                CallAssistantStore.updateConfig(context) { it.copy(enabled = false) }
                            }
                        },
                        tokens = tokens,
                        rowKey = "call_assistant_master",
                        highlightedRowKey = highlightedRowKey
                    )
                    SettingsHairlineDivider(tokens)
                    SettingsNavRow(
                        icon = Icons.Outlined.VerifiedUser,
                        title = "Android Call Screening Role",
                        valueText = if (capabilities.holdsCallScreeningRole) "Granted" else "Grant",
                        subtitle = if (capabilities.holdsCallScreeningRole) {
                            "Authorized via Android CallScreeningService"
                        } else {
                            "Optional system role. Declining keeps normal calling."
                        },
                        tokens = tokens,
                        testTag = "call_assistant_role_row",
                        onClick = {
                            val intent = CallAssistantCapabilityChecker.buildRequestCallScreeningRoleIntent(context)
                            if (intent != null) {
                                roleRequestLauncher.launch(intent)
                            } else {
                                roleNotice = "Android Call Screening role is unavailable on this device."
                            }
                        }
                    )
                }

                if (!roleNotice.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = roleNotice.orEmpty(),
                        fontFamily = InterFont,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = accentColor,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Honest Capability & Offline Boundary Card
                SettingsSectionCaption("SYSTEM CAPABILITY & TRANSPARENCY", tokens)
                SettingsCard(tokens) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Info,
                                contentDescription = "Capability disclosure",
                                tint = accentColor,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Honest Device & OS Capabilities",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                color = primaryText
                            )
                        }
                        Text(
                            text = capabilities.capabilitySummary,
                            fontFamily = InterFont,
                            fontSize = 12.5.sp,
                            lineHeight = 18.sp,
                            color = secondaryText
                        )
                        Text(
                            text = "• Offline AI voice answering: Unavailable (falls back to normal phone ringing)\n• Secret audio recording: Disabled and prohibited\n• User takeover: Manual answer always overrides immediately",
                            fontFamily = InterFont,
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            color = secondaryText
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Transparent Disclosure Script
                SettingsSectionCaption("TRANSPARENT AI DISCLOSURE SCRIPT", tokens)
                SettingsCard(tokens) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.RecordVoiceOver,
                                contentDescription = "Transparent greeting",
                                tint = primaryText,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Spark never impersonates you",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                color = primaryText
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (tokens.isDark) Color.White.copy(alpha = 0.05f)
                                    else Color.Black.copy(alpha = 0.04f)
                                )
                                .padding(12.dp)
                        ) {
                            Text(
                                text = "\"${config.buildTransparentDisclosureScript()}\"",
                                fontFamily = InterFont,
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                color = primaryText
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Translate,
                                contentDescription = "Disclosure language",
                                tint = secondaryText,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Language",
                                fontFamily = InterFont,
                                fontSize = 12.5.sp,
                                color = secondaryText
                            )
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CallAssistantLanguage.entries.forEach { lang ->
                                val selected = config.language == lang
                                Box(
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 40.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(
                                            if (selected) accentColor.copy(alpha = 0.18f)
                                            else if (tokens.isDark) Color.White.copy(alpha = 0.06f)
                                            else Color.Black.copy(alpha = 0.05f)
                                        )
                                        .border(
                                            1.dp,
                                            if (selected) accentColor else Color.Transparent,
                                            RoundedCornerShape(999.dp)
                                        )
                                        .clickable {
                                            SparkHaptics.tick(context)
                                            CallAssistantStore.updateConfig(context) { it.copy(language = lang) }
                                        }
                                        .padding(horizontal = 14.dp, vertical = 8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = lang.label,
                                        fontFamily = InterFont,
                                        fontSize = 12.5.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        color = if (selected) accentColor else primaryText
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Eligible Contacts & Unknown Callers Policy
                SettingsSectionCaption("CALLER RULES & TIMING", tokens)
                SettingsCard(tokens) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Eligible contacts",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = primaryText
                        )
                        EligibleContactsPolicy.entries.forEach { policy ->
                            val selected = config.eligibleContactsPolicy == policy
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (selected) accentColor.copy(alpha = 0.14f)
                                        else Color.Transparent
                                    )
                                    .border(
                                        1.dp,
                                        if (selected) accentColor.copy(alpha = 0.7f)
                                        else if (tokens.isDark) Color.White.copy(alpha = 0.08f)
                                        else Color.Black.copy(alpha = 0.08f),
                                        RoundedCornerShape(12.dp)
                                    )
                                    .clickable {
                                        SparkHaptics.tick(context)
                                        CallAssistantStore.updateConfig(context) {
                                            it.copy(eligibleContactsPolicy = policy)
                                        }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = policy.label,
                                        fontFamily = InterFont,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 13.5.sp,
                                        color = primaryText
                                    )
                                    Text(
                                        text = policy.description,
                                        fontFamily = InterFont,
                                        fontSize = 12.sp,
                                        color = secondaryText
                                    )
                                }
                            }
                        }

                        if (config.eligibleContactsPolicy == EligibleContactsPolicy.SELECTED_CONTACTS) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Selected numbers (${config.eligibleContactNumbers.size})",
                                    fontFamily = InterFont,
                                    fontSize = 12.5.sp,
                                    color = secondaryText
                                )
                                OutlinedButton(
                                    onClick = { contactPickerLauncher.launch(null) },
                                    modifier = Modifier.testTag("call_assistant_add_contact_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Add,
                                        contentDescription = "Add contact",
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Pick contact", fontSize = 12.5.sp)
                                }
                            }
                            if (config.eligibleContactNumbers.isNotEmpty()) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    config.eligibleContactNumbers.forEach { num ->
                                        Row(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(999.dp))
                                                .background(
                                                    if (tokens.isDark) Color.White.copy(alpha = 0.08f)
                                                    else Color.Black.copy(alpha = 0.06f)
                                                )
                                                .clickable {
                                                    CallAssistantStore.updateConfig(context) { cfg ->
                                                        cfg.copy(eligibleContactNumbers = cfg.eligibleContactNumbers - num)
                                                    }
                                                }
                                                .padding(horizontal = 12.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Text(
                                                text = num,
                                                fontFamily = InterFont,
                                                fontSize = 12.sp,
                                                color = primaryText
                                            )
                                            Icon(
                                                imageVector = Icons.Outlined.Close,
                                                contentDescription = "Remove $num",
                                                tint = secondaryText,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        SettingsHairlineDivider(tokens)

                        Text(
                            text = "Unknown callers",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = primaryText
                        )
                        UnknownCallerPolicy.entries.forEach { policy ->
                            val selected = config.unknownCallerPolicy == policy
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (selected) accentColor.copy(alpha = 0.14f)
                                        else Color.Transparent
                                    )
                                    .border(
                                        1.dp,
                                        if (selected) accentColor.copy(alpha = 0.7f)
                                        else if (tokens.isDark) Color.White.copy(alpha = 0.08f)
                                        else Color.Black.copy(alpha = 0.08f),
                                        RoundedCornerShape(12.dp)
                                    )
                                    .clickable {
                                        SparkHaptics.tick(context)
                                        CallAssistantStore.updateConfig(context) {
                                            it.copy(unknownCallerPolicy = policy)
                                        }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = policy.label,
                                        fontFamily = InterFont,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 13.5.sp,
                                        color = primaryText
                                    )
                                    Text(
                                        text = policy.description,
                                        fontFamily = InterFont,
                                        fontSize = 12.sp,
                                        color = secondaryText
                                    )
                                }
                            }
                        }

                        SettingsHairlineDivider(tokens)

                        Text(
                            text = "Unanswered wait timeout: ${config.unansweredTimeoutSeconds}s",
                            fontFamily = InterFont,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = primaryText
                        )
                        Slider(
                            value = config.unansweredTimeoutSeconds.toFloat(),
                            onValueChange = { v ->
                                CallAssistantStore.updateConfig(context) {
                                    it.copy(unansweredTimeoutSeconds = v.roundToInt().coerceIn(10, 30))
                                }
                            },
                            valueRange = 10f..30f,
                            steps = 3,
                            colors = SliderDefaults.colors(
                                thumbColor = accentColor,
                                activeTrackColor = accentColor
                            )
                        )

                        Text(
                            text = "Max interaction window: ${config.maxConversationDurationSeconds}s",
                            fontFamily = InterFont,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = primaryText
                        )
                        Slider(
                            value = config.maxConversationDurationSeconds.toFloat(),
                            onValueChange = { v ->
                                CallAssistantStore.updateConfig(context) {
                                    it.copy(maxConversationDurationSeconds = v.roundToInt().coerceIn(30, 120))
                                }
                            },
                            valueRange = 30f..120f,
                            steps = 5,
                            colors = SliderDefaults.colors(
                                thumbColor = accentColor,
                                activeTrackColor = accentColor
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Notifications & Privacy Controls
                SettingsSectionCaption("ALERTS & PRIVACY", tokens)
                SettingsCard(tokens) {
                    SettingsToggleRow(
                        icon = Icons.Outlined.NotificationsActive,
                        title = "Summary notifications",
                        subtitle = "Notify when a call is screened or logged",
                        checked = config.notifyOnSummary,
                        onCheckedChange = { checked ->
                            CallAssistantStore.updateConfig(context) { it.copy(notifyOnSummary = checked) }
                        },
                        tokens = tokens
                    )
                    SettingsHairlineDivider(tokens)
                    SettingsToggleRow(
                        icon = Icons.Outlined.Shield,
                        title = "Immediate urgent alerts",
                        subtitle = "Escalate immediately when emergency keywords are detected",
                        checked = config.notifyImmediatelyOnUrgent,
                        onCheckedChange = { checked ->
                            CallAssistantStore.updateConfig(context) { it.copy(notifyImmediatelyOnUrgent = checked) }
                        },
                        tokens = tokens
                    )
                    SettingsHairlineDivider(tokens)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PrivacyTip,
                            contentDescription = "No secret recording",
                            tint = secondaryText,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Audio recording retention",
                                fontFamily = InterFont,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = primaryText
                            )
                            Text(
                                text = "Permanently OFF — Spark never stores secret call audio recordings.",
                                fontFamily = InterFont,
                                fontSize = 12.sp,
                                color = secondaryText
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Screened Call Summaries Log
                SettingsSectionCaption("RECENT SCREENED CALL LOG (${records.size})", tokens)
                SettingsCard(tokens) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (records.isEmpty()) {
                            Text(
                                text = "No calls have been screened yet.",
                                fontFamily = InterFont,
                                fontSize = 13.sp,
                                color = secondaryText
                            )
                        } else {
                            val fmt = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()) }
                            records.take(10).forEach { rec ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(
                                            if (tokens.isDark) Color.White.copy(alpha = 0.04f)
                                            else Color.Black.copy(alpha = 0.03f)
                                        )
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = rec.callerDisplay,
                                            fontFamily = InterFont,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.5.sp,
                                            color = primaryText
                                        )
                                        Text(
                                            text = fmt.format(Date(rec.timestampMillis)),
                                            fontFamily = InterFont,
                                            fontSize = 11.5.sp,
                                            color = secondaryText
                                        )
                                    }
                                    Text(
                                        text = "${rec.decision.label}${if (rec.isUrgent) " • URGENT" else ""}",
                                        fontFamily = InterFont,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = if (rec.isUrgent) Color(0xFFEF4444) else accentColor
                                    )
                                    if (rec.summary.isNotBlank()) {
                                        Text(
                                            text = rec.summary,
                                            fontFamily = InterFont,
                                            fontSize = 12.sp,
                                            color = secondaryText
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    SparkHaptics.tick(context)
                                    CallAssistantStore.deleteAllRecords(context)
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("call_assistant_delete_logs_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.DeleteOutline,
                                    contentDescription = "Delete summaries",
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Delete logs", fontSize = 12.5.sp)
                            }
                            Button(
                                onClick = {
                                    SparkHaptics.tick(context)
                                    CallAssistantStore.revokeAndDisable(context)
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color(0xFFDC2626),
                                    contentColor = Color.White
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("call_assistant_revoke_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Security,
                                    contentDescription = "Revoke and disable",
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Revoke & Off", fontSize = 12.5.sp)
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(110.dp))
        }
    }

    if (showConsentDialog) {
        AlertDialog(
            onDismissRequest = { showConsentDialog = false },
            title = {
                Text(
                    text = "Enable Transparent AI Call Assistant?",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Text(
                    text = "Before enabling:\n\n" +
                        "1. Spark uses Android's CallScreeningService role only after you approve it.\n" +
                        "2. Spark always identifies itself as an AI assistant and never impersonates you.\n" +
                        "3. Spark never secretly records call audio.\n" +
                        "4. Offline two-way AI call answering is unavailable — normal phone ringing applies offline or whenever you answer manually.",
                    fontFamily = InterFont,
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showConsentDialog = false
                        CallAssistantStore.updateConfig(context) {
                            it.copy(consentAccepted = true, enabled = true)
                        }
                        if (!capabilities.holdsCallScreeningRole) {
                            val intent = CallAssistantCapabilityChecker.buildRequestCallScreeningRoleIntent(context)
                            if (intent != null) {
                                roleRequestLauncher.launch(intent)
                            }
                        }
                    },
                    modifier = Modifier.testTag("call_assistant_consent_accept")
                ) {
                    Text("I Understand & Enable")
                }
            },
            dismissButton = {
                TextButton(onClick = { showConsentDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}
