package com.example.assistant

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Screenshot
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.ui.components.OrbStyle
import com.example.ui.components.OrbView
import com.example.ui.theme.InterFont
import com.example.ui.theme.PlusJakartaSans
import com.example.ui.theme.SparkTheme
import com.example.util.SparkHaptics

/**
 * Clean, minimal monochrome Assistant Activation interface for configuring Spark as the
 * phone's default Digital Assistant. Never chains multiple permission dialogs automatically.
 */
class AssistSettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            SparkTheme(darkTheme = false) {
                AssistSettingsScreen(onBack = { finish() })
            }
        }
    }
}

@Composable
private fun AssistSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var isRoleHeld by remember { mutableStateOf(AssistantPreferences.isAssistantRoleHeld(context)) }
    var step2Done by remember { mutableStateOf(AssistantPreferences.isStep2PowerButtonDone(context)) }
    var step3Done by remember { mutableStateOf(AssistantPreferences.isStep3ScreenContextDone(context)) }
    var startWithMic by remember { mutableStateOf(AssistantPreferences.isStartWithMicEnabled(context)) }
    var speakAnswers by remember { mutableStateOf(AssistantPreferences.isSpeakAnswersEnabled(context)) }
    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isRoleHeld = AssistantPreferences.isAssistantRoleHeld(context)
                step2Done = AssistantPreferences.isStep2PowerButtonDone(context)
                step3Done = AssistantPreferences.isStep3ScreenContextDone(context)
                hasMicPermission = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 520.dp)
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top bar with Back button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFF3F4F6))
                        .testTag("assist_settings_back")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = Color(0xFF0B0B0F),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Hero Monochrome Spark Emblem
            OrbView(
                size = 64.dp,
                style = OrbStyle.HOME
            )

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "Make Spark Your Assistant",
                fontFamily = PlusJakartaSans,
                fontWeight = FontWeight.Bold,
                fontSize = 23.sp,
                letterSpacing = (-0.4).sp,
                color = Color(0xFF0B0B0F),
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = "Summon Spark from any screen by holding the power button for instant voice and screen assistance.",
                fontFamily = InterFont,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                color = Color(0xFF6B7280),
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 12.dp)
            )

            Spacer(modifier = Modifier.height(22.dp))

            // Primary Action CTA
            Button(
                onClick = {
                    SparkHaptics.tick(context)
                    AssistantPreferences.openVoiceInteractionSettings(context)
                },
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF0B0B0F),
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("activate_spark_assistant_primary_button")
            ) {
                Text(
                    text = if (isRoleHeld) "Change Default Assistant" else "Activate Spark Assistant",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.5.sp,
                    color = Color.White
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Status & Capabilities Card (Clean single-action items, never chained)
            Text(
                text = "CAPABILITIES & PERMISSIONS",
                fontFamily = InterFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.5.sp,
                letterSpacing = 0.6.sp,
                color = Color(0xFF6B7280),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 8.dp, bottom = 8.dp)
            )

            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color.White,
                border = BorderStroke(1.dp, Color(0xFFE5E7EB)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    CapabilityStatusRow(
                        icon = Icons.Outlined.AutoAwesome,
                        title = "Default Digital Assistant",
                        description = "Choose Spark AI in Android Default Apps",
                        isCompleted = isRoleHeld,
                        actionLabel = if (isRoleHeld) "Active" else "Set up",
                        onClick = {
                            SparkHaptics.tick(context)
                            AssistantPreferences.openVoiceInteractionSettings(context)
                        }
                    )

                    CapabilityDivider()

                    CapabilityStatusRow(
                        icon = Icons.Outlined.Mic,
                        title = "Microphone access",
                        description = "Required for hands-free voice queries",
                        isCompleted = hasMicPermission,
                        actionLabel = if (hasMicPermission) "Allowed" else "Allow",
                        onClick = {
                            SparkHaptics.tick(context)
                            if (!hasMicPermission) {
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        }
                    )

                    CapabilityDivider()

                    CapabilityStatusRow(
                        icon = Icons.Outlined.PowerSettingsNew,
                        title = "Power button hold gesture",
                        description = "Assign Press & hold power button to Digital Assistant",
                        isCompleted = step2Done,
                        actionLabel = if (step2Done) "Configured" else "Configure",
                        onClick = {
                            SparkHaptics.tick(context)
                            AssistantPreferences.setStep2PowerButtonDone(context, true)
                            step2Done = true
                            AssistantPreferences.openSystemSettings(context)
                        }
                    )

                    CapabilityDivider()

                    CapabilityStatusRow(
                        icon = Icons.Outlined.Screenshot,
                        title = "Use text & screenshot from screen",
                        description = "Lets Spark summarize, translate, or explain what you see",
                        isCompleted = step3Done,
                        actionLabel = if (step3Done) "Enabled" else "Enable",
                        onClick = {
                            SparkHaptics.tick(context)
                            AssistantPreferences.setStep3ScreenContextDone(context, true)
                            step3Done = true
                            AssistantPreferences.openVoiceInteractionSettings(context)
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(22.dp))

            Text(
                text = "VOICE PREFERENCES",
                fontFamily = InterFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.5.sp,
                letterSpacing = 0.6.sp,
                color = Color(0xFF6B7280),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 8.dp, bottom = 8.dp)
            )

            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color.White,
                border = BorderStroke(1.dp, Color(0xFFE5E7EB)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Start listening automatically",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.5.sp,
                                color = Color(0xFF0B0B0F)
                            )
                            Text(
                                text = "Open microphone when Spark Everywhere appears",
                                fontFamily = InterFont,
                                fontSize = 12.sp,
                                color = Color(0xFF6B7280)
                            )
                        }
                        com.example.ui.components.SparkSwitch(
                            checked = startWithMic,
                            onCheckedChange = {
                                startWithMic = it
                                AssistantPreferences.setStartWithMicEnabled(context, it)
                            }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Secondary option: Preview overlay
            OutlinedButton(
                onClick = {
                    SparkHaptics.tick(context)
                    val previewIntent = Intent(context, AssistFallbackActivity::class.java).apply {
                        action = Intent.ACTION_ASSIST
                    }
                    context.startActivity(previewIntent)
                },
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, Color(0xFFE5E7EB)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFF0B0B0F)),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("test_spark_everywhere_overlay_button")
            ) {
                Text(
                    text = "Preview Spark Assistant Overlay",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    color = Color(0xFF0B0B0F)
                )
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun CapabilityDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 58.dp, end = 16.dp)
            .height(1.dp)
            .background(Color(0xFFE5E7EB))
    )
}

@Composable
private fun CapabilityStatusRow(
    icon: ImageVector,
    title: String,
    description: String,
    isCompleted: Boolean,
    actionLabel: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(
                    if (isCompleted) Color(0xFF16A34A).copy(alpha = 0.12f) else Color(0xFFF3F4F6)
                )
                .border(
                    width = 1.dp,
                    color = if (isCompleted) Color(0xFF16A34A).copy(alpha = 0.25f) else Color(0xFFE5E7EB),
                    shape = RoundedCornerShape(10.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            if (isCompleted) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = "Completed",
                    tint = Color(0xFF16A34A),
                    modifier = Modifier.size(18.dp)
                )
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = Color(0xFF0B0B0F),
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontFamily = InterFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.5.sp,
                color = Color(0xFF0B0B0F)
            )
            Text(
                text = description,
                fontFamily = InterFont,
                fontSize = 12.sp,
                color = Color(0xFF6B7280)
            )
        }

        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(
                    if (isCompleted) Color(0xFF16A34A).copy(alpha = 0.12f) else Color(0xFFF3F4F6)
                )
                .border(
                    width = 1.dp,
                    color = if (isCompleted) Color(0xFF16A34A).copy(alpha = 0.28f) else Color(0xFFE5E7EB),
                    shape = RoundedCornerShape(50)
                )
                .padding(horizontal = 10.dp, vertical = 5.dp)
        ) {
            Text(
                text = actionLabel,
                fontFamily = InterFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.5.sp,
                color = if (isCompleted) Color(0xFF16A34A) else Color(0xFF0B0B0F)
            )
        }
    }
}
