package com.example.ui.quickask

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.example.MainActivity
import com.example.ui.theme.SparkTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.auth

/**
 * Translucent Floating Quick Ask Activity ("Ask Spark anywhere"):
 * - Triggered via Text Selection (ACTION_PROCESS_TEXT), Share target (ACTION_SEND),
 *   Quick Settings Tile, Widget, Launcher shortcuts, and Home Clipboard chip.
 * - Window blur behind on Android 12+ (SDK 31+) with dark scrim.
 * - Returns replaced text to source app on editable text replacement.
 */
class QuickAskActivity : ComponentActivity() {

    companion object {
        const val EXTRA_MODE = "extra_quick_ask_mode"
        const val MODE_TEXT = "mode_text"
        const val MODE_VOICE = "mode_voice"
        const val MODE_CAMERA = "mode_camera"
        const val EXTRA_SELECTED_TEXT = "extra_selected_text"
    }

    private val viewModel: QuickAskViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 1. Check if user is neither signed in nor has explored as guest
        val currentUser = try { Firebase.auth.currentUser } catch (_: Exception) { null }
        val prefs = getSharedPreferences("spark_app_prefs", Context.MODE_PRIVATE)
        val hasCompletedOnboarding = prefs.getBoolean("has_completed_onboarding", false) || currentUser != null

        if (!hasCompletedOnboarding) {
            val mainIntent = Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            startActivity(mainIntent)
            finish()
            return
        }

        // 2. Window Blur Behind on Android 12+
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            window.attributes = window.attributes.apply {
                blurBehindRadius = 45
            }
        }

        // 3. Parse incoming Intent
        handleIncomingIntent(intent)

        setContent {
            SparkTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                Color.Black.copy(alpha = 0.35f)
                            } else {
                                Color.Black.copy(alpha = 0.60f)
                            }
                        )
                ) {
                    QuickAskScreen(
                        viewModel = viewModel,
                        onClose = { finish() },
                        onOpenInChat = { sessionId, prompt, answer ->
                            val openChatIntent = Intent(this@QuickAskActivity, MainActivity::class.java).apply {
                                action = Intent.ACTION_VIEW
                                data = if (!sessionId.isNullOrBlank()) {
                                    Uri.parse("spark://chat/session?id=$sessionId")
                                } else {
                                    Uri.parse("spark://chat/new")
                                }
                                putExtra("extra_quick_ask_session_id", sessionId)
                                putExtra("extra_quick_ask_prompt", prompt)
                                putExtra("extra_quick_ask_answer", answer)
                                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                            }
                            startActivity(openChatIntent)
                            finish()
                        },
                        onReplaceText = { newText ->
                            val resultIntent = Intent().apply {
                                putExtra(Intent.EXTRA_PROCESS_TEXT, newText)
                            }
                            setResult(Activity.RESULT_OK, resultIntent)
                            finish()
                        }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return

        var selectedText: String? = null
        var isReadOnly = true
        val uris = mutableListOf<Uri>()
        val mimeType = intent.type

        when (intent.action) {
            Intent.ACTION_PROCESS_TEXT -> {
                selectedText = intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
                isReadOnly = intent.getBooleanExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, false)
            }
            Intent.ACTION_SEND -> {
                if (intent.type == "text/plain" || intent.hasExtra(Intent.EXTRA_TEXT)) {
                    selectedText = intent.getStringExtra(Intent.EXTRA_TEXT)
                }
                val streamUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                streamUri?.let { uris.add(it) }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val streamUris = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
                }
                streamUris?.let { uris.addAll(it.take(4)) }
            }
            else -> {
                selectedText = intent.getStringExtra(EXTRA_SELECTED_TEXT)
            }
        }

        viewModel.initialize(
            text = selectedText,
            isReadOnlyText = isReadOnly,
            uris = uris,
            mimeType = mimeType
        )
    }
}
