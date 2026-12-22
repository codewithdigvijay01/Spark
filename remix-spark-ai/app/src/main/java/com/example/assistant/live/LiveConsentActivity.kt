package com.example.assistant.live

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.ScreenShare
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.ui.theme.InterFont
import com.example.ui.theme.SquircleShape

/**
 * Standalone, translucent consent activity for Spark Live (`taskAffinity=""`, `excludeFromRecents="true"`, `launchMode="singleTask"`).
 *
 * Flow:
 * `Session (hide)` -> `LiveConsentActivity` -> runtime permissions (`RECORD_AUDIO`, `POST_NOTIFICATIONS`)
 * -> MediaProjection consent -> `SparkLiveService` -> floating bubble.
 *
 * Never launches or touches `MainActivity` so the underlying app or current screen stays undisturbed.
 * Wraps the projection request and service start in `try/catch` and shows a friendly error card
 * instead of crashing if anything goes wrong.
 */
class LiveConsentActivity : ComponentActivity() {

    companion object {
        const val EXTRA_INITIAL_PROMPT = "extra_live_initial_prompt"
        const val EXTRA_VOICE_BRIDGE_MODE = "extra_voice_bridge_mode"

        fun createLaunchIntent(
            context: Context,
            initialPrompt: String? = null,
            voiceBridgeMode: Boolean = false
        ): Intent {
            return Intent(context, LiveConsentActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_NO_ANIMATION
                )
                if (!initialPrompt.isNullOrBlank()) {
                    putExtra(EXTRA_INITIAL_PROMPT, initialPrompt)
                }
                if (voiceBridgeMode) {
                    putExtra(EXTRA_VOICE_BRIDGE_MODE, true)
                }
            }
        }
    }

    private var errorMessage by mutableStateOf<String?>(null)
    private var errorTitle by mutableStateOf("Couldn't start Spark Live")
    private var isRequestingPermissions by mutableStateOf(false)
    private var hasTriggeredFlow = false

    private val runtimePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        isRequestingPermissions = false
        val audioGranted = results[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

        if (!audioGranted) {
            errorTitle = "Microphone Permission Needed"
            errorMessage = "Spark Live needs microphone access so you can talk naturally while sharing your screen."
            return@registerForActivityResult
        }

        requestMediaProjectionConsent()
    }

    private val mediaProjectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            startLiveForegroundServiceSafely(result.resultCode, result.data!!)
        } else {
            errorTitle = "Screen Sharing Cancelled"
            errorMessage = "Screen capture permission wasn't granted. Tap Try Again to start Spark Live, or Close to return."
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SparkLiveDiag.logStartActivity("LiveConsentActivity.onCreate", intent)

        setContent {
            LiveConsentOverlayContent(
                errorTitle = errorTitle,
                errorMessage = errorMessage,
                canDrawOverlays = Settings.canDrawOverlays(this),
                onRetry = {
                    errorMessage = null
                    beginConsentAndPermissionFlow()
                },
                onOpenOverlaySettings = {
                    try {
                        val settingsIntent = Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:$packageName")
                        ).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        SparkLiveDiag.logStartActivity("LiveConsentActivity.overlaySettings", settingsIntent)
                        startActivity(settingsIntent)
                    } catch (e: Exception) {
                        SparkLiveDiag.recordNonFatalError("LiveConsentActivity.openOverlaySettings", e)
                    }
                },
                onDismiss = {
                    finishWithoutAnimation()
                }
            )
        }

        if (!hasTriggeredFlow && savedInstanceState == null) {
            hasTriggeredFlow = true
            beginConsentAndPermissionFlow()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        SparkLiveDiag.logStartActivity("LiveConsentActivity.onNewIntent", intent)
        if (errorMessage != null && !isRequestingPermissions) {
            errorMessage = null
            beginConsentAndPermissionFlow()
        }
    }

    private fun beginConsentAndPermissionFlow() {
        try {
            val neededPermissions = mutableListOf<String>()
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                neededPermissions.add(Manifest.permission.RECORD_AUDIO)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    neededPermissions.add(Manifest.permission.POST_NOTIFICATIONS)
                }
            }

            if (neededPermissions.isNotEmpty()) {
                isRequestingPermissions = true
                runtimePermissionLauncher.launch(neededPermissions.toTypedArray())
            } else {
                requestMediaProjectionConsent()
            }
        } catch (e: Exception) {
            SparkLiveDiag.recordNonFatalError("LiveConsentActivity.beginConsentAndPermissionFlow", e)
            errorTitle = "Permission Check Failed"
            errorMessage = e.localizedMessage ?: "An unexpected error occurred while preparing permissions."
        }
    }

    private fun requestMediaProjectionConsent() {
        try {
            val projectionManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
            if (projectionManager == null) {
                errorTitle = "Screen Sharing Unavailable"
                errorMessage = "MediaProjection service is not available on this device."
                return
            }
            val captureIntent = projectionManager.createScreenCaptureIntent()
            SparkLiveDiag.logStartActivity("LiveConsentActivity.requestMediaProjection", captureIntent)
            mediaProjectionLauncher.launch(captureIntent)
        } catch (e: Exception) {
            SparkLiveDiag.recordNonFatalError("LiveConsentActivity.requestMediaProjectionConsent", e)
            errorTitle = "Couldn't Open Screen Consent"
            errorMessage = e.localizedMessage ?: "Unable to request screen capture permission."
        }
    }

    private fun startLiveForegroundServiceSafely(resultCode: Int, resultData: Intent) {
        try {
            val initialPrompt = intent?.getStringExtra(EXTRA_INITIAL_PROMPT)
            val voiceBridgeMode = intent?.getBooleanExtra(EXTRA_VOICE_BRIDGE_MODE, false) ?: false
            SparkLiveService.start(
                context = applicationContext,
                resultCode = resultCode,
                resultData = resultData,
                initialPrompt = initialPrompt,
                voiceBridgeMode = voiceBridgeMode
            )
            finishWithoutAnimation()
        } catch (e: Exception) {
            SparkLiveDiag.recordNonFatalError("LiveConsentActivity.startLiveForegroundServiceSafely", e)
            errorTitle = "Couldn't Start Spark Live"
            errorMessage = e.localizedMessage
                ?: "Android blocked the Live foreground service from starting. Please try again."
        }
    }

    private fun finishWithoutAnimation() {
        finish()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }
}

@Composable
private fun LiveConsentOverlayContent(
    errorTitle: String,
    errorMessage: String?,
    canDrawOverlays: Boolean,
    onRetry: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val accentGradient = Brush.linearGradient(
        colors = listOf(Color(0xFF3B82F6), Color(0xFF6D3BFF))
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = if (errorMessage != null) 0.38f else 0.12f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {
                    if (errorMessage != null) {
                        onDismiss()
                    }
                }
            )
            .padding(24.dp)
            .testTag("live_consent_root"),
        contentAlignment = Alignment.Center
    ) {
        if (errorMessage != null) {
            val cardShape = SquircleShape(26.dp, smoothing = 0.6f)
            Column(
                modifier = Modifier
                    .widthIn(max = 380.dp)
                    .fillMaxWidth()
                    .shadow(
                        elevation = 16.dp,
                        shape = cardShape,
                        ambientColor = Color.Black.copy(alpha = 0.18f),
                        spotColor = Color.Black.copy(alpha = 0.24f)
                    )
                    .clip(cardShape)
                    .background(Color.White, cardShape)
                    .border(1.dp, Color(0xFFE5E7EB), cardShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .padding(22.dp)
                    .testTag("live_error_card"),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFFEE2E2)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = "Warning",
                        tint = Color(0xFFDC2626),
                        modifier = Modifier.size(24.dp)
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = errorTitle,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = Color(0xFF0A0F1D),
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = errorMessage,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Normal,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = Color(0xFF5B6478),
                    textAlign = TextAlign.Center
                )

                if (!canDrawOverlays) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFFF3F4F6))
                            .clickable(onClick = onOpenOverlaySettings)
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                            .testTag("live_enable_overlay_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Optional: Enable 'Display over other apps' for floating bubble",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.sp,
                            color = Color(0xFF3B82F6),
                            textAlign = TextAlign.Center
                        )
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFFF3F4F6))
                            .clickable(onClick = onDismiss)
                            .testTag("live_error_close_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close",
                                tint = Color(0xFF374151),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Close",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.5.sp,
                                color = Color(0xFF374151)
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(accentGradient)
                            .clickable(onClick = onRetry)
                            .testTag("live_error_retry_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.ScreenShare,
                                contentDescription = "Try Again",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Try Again",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.5.sp,
                                color = Color.White
                            )
                        }
                    }
                }
            }
        } else {
            // Compact status pill while system permission / MediaProjection sheet is shown
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color.White.copy(alpha = 0.94f))
                    .border(1.dp, Color(0xFFE5E7EB), RoundedCornerShape(999.dp))
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Mic,
                    contentDescription = null,
                    tint = Color(0xFF3B82F6),
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Preparing Spark Live...",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.5.sp,
                    color = Color(0xFF0A0F1D)
                )
            }
        }
    }
}
