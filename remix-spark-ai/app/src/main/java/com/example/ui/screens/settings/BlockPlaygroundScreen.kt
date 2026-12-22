package com.example.ui.screens.settings

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.chat.output.CleanedSparkSource
import com.example.data.chat.output.SparkSourceCategory
import com.example.ui.components.SparkThinkingAura
import com.example.ui.components.ThinkingAuraState
import com.example.ui.screens.main.output.SparkRichMessageContent
import com.example.ui.screens.main.output.SparkSourcesAndSummarySheetV2
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalSparkTokens
import com.example.ui.theme.SparkTokens
import com.example.util.SparkHaptics
import com.example.util.UiPrefs
import kotlinx.coroutines.delay

/**
 * §9 Hidden Developer Screen — Spark Chat Output v1 Block Playground.
 *
 * Lets developers & QA exercise:
 * - Feature flag `chat_output_v1` live toggle
 * - All 7 `<spark-block>` types (Ask, Fork, Images, Chart, Compare, FileTree, Live UI Preview)
 * - Upgraded Table v1 (sticky col 1, wide columns, Cards toggle, CSV/MD/PNG) & Code Block F2
 * - Streaming simulation (token-by-token skeleton -> parsed block transition)
 * - Fixture sets: Good, Long/Wide, Malformed, Empty
 * - Live Light/Dark theme preview, Font Scale (`0.9x`, `1.0x`, `1.2x`), and Ambient Aura test
 */
@Composable
fun BlockPlaygroundDialog(
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        BackHandler(onBack = onDismiss)
        BlockPlaygroundScreen(onBack = onDismiss)
    }
}

@Composable
fun BlockPlaygroundScreen(
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val uiPrefs by UiPrefs.stateFlow.collectAsState()
    val hostTokens = LocalSparkTokens.current

    var previewDark by remember { mutableStateOf(hostTokens.isDark) }
    var fontScaleOverride by remember { mutableFloatStateOf(1.0f) }
    var selectedFixture by remember { mutableStateOf(PlaygroundFixture.GOOD) }
    var selectedLanguage by remember { mutableStateOf(PlaygroundLanguage.HINGLISH) }
    var testAuraActive by remember { mutableStateOf(false) }

    var isSimulatingStream by remember { mutableStateOf(false) }
    var streamedLength by remember { mutableIntStateOf(Int.MAX_VALUE) }
    var lastStructuredReply by remember { mutableStateOf<String?>(null) }
    var showSourcesSheet by remember { mutableStateOf(false) }
    var highlightedSourceIdx by remember { mutableStateOf<Int?>(null) }

    val fullPayload = remember(selectedFixture, selectedLanguage) {
        buildPlaygroundFixtureMarkdown(selectedFixture, selectedLanguage)
    }

    LaunchedEffect(isSimulatingStream, fullPayload) {
        if (isSimulatingStream) {
            streamedLength = 0
            val step = (fullPayload.length / 45).coerceAtLeast(36)
            while (streamedLength < fullPayload.length && isSimulatingStream) {
                delay(55L)
                streamedLength = (streamedLength + step).coerceAtMost(fullPayload.length)
            }
            isSimulatingStream = false
            streamedLength = fullPayload.length
        } else {
            streamedLength = fullPayload.length
        }
    }

    val activeTokens = if (previewDark) SparkTokens.DarkBlack else SparkTokens.Light
    val baseDensity = LocalDensity.current
    val scaledDensity = remember(baseDensity, fontScaleOverride) {
        Density(density = baseDensity.density, fontScale = baseDensity.fontScale * fontScaleOverride)
    }

    val sampleSources = remember {
        listOf(
            CleanedSparkSource(
                index = 1,
                title = "NVIDIA RTX 4060 vs RTX 4070 Laptop GPU Benchmarks",
                url = "https://www.notebookcheck.net/RTX-4060-vs-RTX-4070-Laptop",
                canonicalUrl = "https://notebookcheck.net/RTX-4060-vs-RTX-4070-Laptop",
                domain = "notebookcheck.net",
                snippet = "Detailed thermal, TGP wattage, and 1440p gaming benchmarks across thin-and-light laptops.",
                publishedDate = "2026-04-12",
                category = SparkSourceCategory.NEWS,
                faviconUrl = "https://www.google.com/s2/favicons?sz=64&domain=notebookcheck.net"
            ),
            CleanedSparkSource(
                index = 2,
                title = "Android Jetpack Compose Performance Best Practices",
                url = "https://developer.android.com/develop/ui/compose/performance",
                canonicalUrl = "https://developer.android.com/develop/ui/compose/performance",
                domain = "developer.android.com",
                snippet = "Official guide on stable keys, deferred reads, and avoiding excessive recomposition.",
                publishedDate = "2026-03-28",
                category = SparkSourceCategory.OFFICIAL,
                faviconUrl = "https://www.google.com/s2/favicons?sz=64&domain=developer.android.com"
            ),
            CleanedSparkSource(
                index = 3,
                title = "Best Gaming Laptops Under ₹1.2 Lakh in India (2026)",
                url = "https://www.digit.in/top-products/best-gaming-laptops-india",
                canonicalUrl = "https://digit.in/top-products/best-gaming-laptops-india",
                domain = "digit.in",
                snippet = "Hands-on Indian pricing, Flipkart/Amazon offers, and thermal tests for RTX 4060 laptops.",
                publishedDate = "2026-05-02",
                category = SparkSourceCategory.NEWS,
                faviconUrl = "https://www.google.com/s2/favicons?sz=64&domain=digit.in"
            )
        )
    }

    CompositionLocalProvider(
        LocalSparkTokens provides activeTokens,
        LocalDensity provides scaledDensity
    ) {
        val bg = if (previewDark) Color(0xFF000000) else Color(0xFFFFFFFF)
        val surface = if (previewDark) Color(0xFF141418) else Color(0xFFF5F6F9)
        val border = if (previewDark) Color(0xFF282832) else Color(0xFFE5E7EC)
        val primaryText = if (previewDark) Color(0xFFF5F6FA) else Color(0xFF111216)
        val secondaryText = if (previewDark) Color(0xFF9CA3AF) else Color(0xFF5F636E)
        val accent = if (previewDark) Color(0xFF5AC8FA) else Color(0xFF007AFF)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(bg)
                .statusBarsPadding()
                .navigationBarsPadding()
                .testTag("block_playground_screen")
        ) {
            // Optional live Ambient Thinking Aura test layer (clamped <= 160dp in v1.1)
            SparkThinkingAura(
                state = if (testAuraActive || isSimulatingStream) ThinkingAuraState.THINKING else ThinkingAuraState.IDLE,
                isDark = previewDark,
                auraHeight = 160.dp,
                modifier = Modifier.align(Alignment.BottomCenter)
            )

            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(surface)
                                .border(0.75.dp, border, RoundedCornerShape(12.dp))
                                .clickable {
                                    SparkHaptics.tick(context)
                                    onBack()
                                }
                                .testTag("block_playground_back_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = "Back",
                                tint = primaryText,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "Block Playground",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                color = primaryText
                            )
                            Text(
                                text = "chat_output_v1 QA & Streaming Lab",
                                fontFamily = InterFont,
                                fontSize = 11.5.sp,
                                color = secondaryText
                            )
                        }
                    }

                    // Stream simulation trigger
                    Row(
                        modifier = Modifier
                            .heightIn(min = 38.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(accent)
                            .clickable {
                                SparkHaptics.tick(context)
                                isSimulatingStream = !isSimulatingStream
                            }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .testTag("playground_simulate_stream_button"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = if (isSimulatingStream) Icons.Outlined.Stop else Icons.Outlined.PlayArrow,
                            contentDescription = "Simulate streaming",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (isSimulatingStream) "Stop" else "Simulate stream",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = Color.White
                        )
                    }
                }

                // Controls strip
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(surface)
                        .border(0.75.dp, border, RoundedCornerShape(16.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Feature flag row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Feature flag: chat_output_v1",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                color = primaryText
                            )
                            Text(
                                text = if (uiPrefs.chatOutputV1Enabled) "Rich blocks, sticky tables & Sources v2 active" else "Legacy plain Markdown renderer",
                                fontFamily = InterFont,
                                fontSize = 11.5.sp,
                                color = secondaryText
                            )
                        }
                        Switch(
                            checked = uiPrefs.chatOutputV1Enabled,
                            onCheckedChange = { enabled ->
                                SparkHaptics.tick(context)
                                UiPrefs.setChatOutputV1Enabled(context, enabled)
                            },
                            modifier = Modifier.testTag("playground_flag_switch")
                        )
                    }

                    // v1.1 Feature flags row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        PlaygroundPill(
                            label = if (uiPrefs.blocksV11Enabled) "blocks_v11: ON" else "blocks_v11: OFF",
                            selected = uiPrefs.blocksV11Enabled,
                            accent = accent,
                            border = border,
                            textColor = primaryText,
                            onClick = {
                                SparkHaptics.tick(context)
                                UiPrefs.setBlocksV11Enabled(context, !uiPrefs.blocksV11Enabled)
                            }
                        )
                        PlaygroundPill(
                            label = if (uiPrefs.autoOpenUiPreviews) "Auto-open UI: ON" else "Auto-open UI: OFF",
                            selected = uiPrefs.autoOpenUiPreviews,
                            accent = accent,
                            border = border,
                            textColor = primaryText,
                            onClick = {
                                SparkHaptics.tick(context)
                                UiPrefs.setAutoOpenUiPreviews(context, !uiPrefs.autoOpenUiPreviews)
                            }
                        )
                    }

                    // Fixture chips
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        PlaygroundFixture.entries.forEach { fix ->
                            val selected = selectedFixture == fix
                            PlaygroundPill(
                                label = fix.label,
                                selected = selected,
                                accent = accent,
                                border = border,
                                textColor = primaryText,
                                onClick = {
                                    SparkHaptics.tick(context)
                                    isSimulatingStream = false
                                    selectedFixture = fix
                                }
                            )
                        }
                    }

                    // Theme + Font scale + Language + Aura toggles
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        PlaygroundPill(
                            label = if (previewDark) "Theme: OLED Dark" else "Theme: Crisp Light",
                            selected = true,
                            accent = accent,
                            border = border,
                            textColor = primaryText,
                            onClick = { previewDark = !previewDark }
                        )
                        PlaygroundPill(
                            label = if (testAuraActive) "Aura: ON" else "Aura: Test",
                            selected = testAuraActive,
                            accent = accent,
                            border = border,
                            textColor = primaryText,
                            onClick = { testAuraActive = !testAuraActive }
                        )
                        listOf(0.9f, 1.0f, 1.2f).forEach { scale ->
                            PlaygroundPill(
                                label = "${scale}x",
                                selected = fontScaleOverride == scale,
                                accent = accent,
                                border = border,
                                textColor = primaryText,
                                onClick = { fontScaleOverride = scale }
                            )
                        }
                        PlaygroundLanguage.entries.forEach { lang ->
                            PlaygroundPill(
                                label = lang.label,
                                selected = selectedLanguage == lang,
                                accent = accent,
                                border = border,
                                textColor = primaryText,
                                onClick = {
                                    isSimulatingStream = false
                                    selectedLanguage = lang
                                }
                            )
                        }
                    }

                    if (!lastStructuredReply.isNullOrBlank()) {
                        Text(
                            text = "Last emitted reply → $lastStructuredReply",
                            fontFamily = InterFont,
                            fontSize = 11.5.sp,
                            color = accent,
                            modifier = Modifier.testTag("playground_last_reply")
                        )
                    }
                }

                // Live Rendered Message Area
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(top = 8.dp, bottom = 80.dp)
                ) {
                    val visibleText = remember(fullPayload, streamedLength) {
                        if (streamedLength >= fullPayload.length) fullPayload
                        else fullPayload.take(streamedLength)
                    }
                    SparkRichMessageContent(
                        rawText = visibleText,
                        isStreaming = isSimulatingStream,
                        enhancedAnimation = true,
                        isLightTheme = !previewDark,
                        textColor = primaryText,
                        selectionClearNonce = 0,
                        sources = if (selectedFixture == PlaygroundFixture.EMPTY) emptyList() else sampleSources,
                        applyInternalTextPadding = true,
                        isLastMessage = true,
                        isUserTyping = false,
                        lastUserPrompt = "Gradph par line wlala aur image dikhao",
                        allowAutoOpenUi = false,
                        forceShowDebugErrors = true,
                        onAskSelection = { sel ->
                            Toast.makeText(context, "Ask Spark: ${sel.take(36)}", Toast.LENGTH_SHORT).show()
                        },
                        onSendStructuredReply = { visible, wire ->
                            lastStructuredReply = "$visible  [wire: ${wire.take(90)}]"
                            Toast.makeText(context, "Sent: $visible", Toast.LENGTH_SHORT).show()
                        },
                        onOpenUrl = { url ->
                            try {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                            } catch (_: Exception) {}
                        },
                        onOpenSourcesSheet = { idx ->
                            highlightedSourceIdx = idx
                            showSourcesSheet = true
                        },
                        onFocusComposerWithPrompt = { starter ->
                            lastStructuredReply = "Composer focused with: $starter"
                        },
                        onRetryMessage = {
                            isSimulatingStream = true
                        },
                        onToast = { msg ->
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        }
                    )
                    Spacer(modifier = Modifier.height(32.dp))
                }
            }

            if (showSourcesSheet) {
                SparkSourcesAndSummarySheetV2(
                    title = "Searched the web · ${sampleSources.size} sources",
                    answerText = fullPayload,
                    steps = emptyList(),
                    sources = sampleSources,
                    initialTab = 2,
                    highlightedSourceIndex = highlightedSourceIdx,
                    onDismiss = { showSourcesSheet = false },
                    onOpenUrl = { url ->
                        try {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        } catch (_: Exception) {}
                    }
                )
            }
        }
    }
}

@Composable
private fun PlaygroundPill(
    label: String,
    selected: Boolean,
    accent: Color,
    border: Color,
    textColor: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) accent.copy(alpha = 0.16f) else Color.Transparent)
            .border(1.dp, if (selected) accent else border, RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(
            text = label,
            fontFamily = InterFont,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            fontSize = 11.5.sp,
            color = if (selected) accent else textColor
        )
    }
}

private enum class PlaygroundFixture(val label: String) {
    GOOD("Good (All Blocks)"),
    V11_HEAL("v1.1 Self-Heal (E1/E2)"),
    LONG("Long / Wide Stress"),
    MALFORMED("Malformed + >60KB"),
    EMPTY("Empty / Edge")
}

private enum class PlaygroundLanguage(val label: String) {
    HINGLISH("Hinglish"),
    ENGLISH("English"),
    HINDI("Hindi")
}

private fun buildPlaygroundFixtureMarkdown(
    fixture: PlaygroundFixture,
    language: PlaygroundLanguage
): String {
    val intro = when (language) {
        PlaygroundLanguage.HINGLISH -> "### Laptop & Coding Setup Breakdown\nNeeche wide table, interactive chart, compare cards, file tree, ask card, fork cards aur live sandboxed UI preview diya hai — sab ek hi message mein!"
        PlaygroundLanguage.ENGLISH -> "### Laptop & Engineering Breakdown\nBelow are all upgraded output primitives: sticky full-bleed table, interactive canvas chart, compare cards, file tree, ask & fork blocks, and sandboxed live UI preview."
        PlaygroundLanguage.HINDI -> "### लैपटॉप और कोडिंग सेटअप विश्लेषण\nनीचे पूर्ण तालिका, इंटरैक्टिव चार्ट, तुलना कार्ड, फ़ाइल ट्री और लाइव UI प्रीव्यू दिया गया है।"
    }

    return when (fixture) {
        PlaygroundFixture.GOOD -> """
$intro

| Laptop Model | CPU | GPU | RAM | Storage | Price (INR) | Workload Score |
| --- | --- | --- | --- | --- | --- | --- |
| Lenovo Legion Slim 5 | Ryzen 7 8845HS | RTX 4060 8GB (140W) | 16 GB DDR5 | 1 TB NVMe | ₹1,18,990 | 94 / 100 |
| ASUS ROG Zephyrus G14 | Ryzen 9 8945HS | RTX 4060 8GB (90W) | 16 GB LPDDR5X | 1 TB NVMe | ₹1,44,990 | 91 / 100 |
| Acer Predator Helios Neo | Intel i7-14700HX | RTX 4070 8GB (140W) | 16 GB DDR5 | 1 TB NVMe | ₹1,34,990 | 96 / 100 |
| MacBook Pro 14 M4 | Apple M4 10-Core | 10-Core GPU | 16 GB Unified | 512 GB SSD | ₹1,69,900 | 92 / 100 |

<spark-block type="chart">
{
  "chart_type": "line",
  "title": "India RTX 4060 Laptop Price Trend (2025–2026)",
  "subtitle": "Average street price on Flipkart & Amazon",
  "unit": "INR",
  "source": "Digit & PriceHistory",
  "x": ["Oct", "Nov", "Dec", "Jan", "Feb", "Mar", "Apr"],
  "series": [
    {"name": "Legion Slim 5", "values": [132000, 129500, 124000, 122500, 121000, 119990, 118990]},
    {"name": "Helios Neo 16", "values": [146000, 142000, 139000, 138500, 137000, 135990, 134990]}
  ],
  "annotations": [{"x": "Dec", "label": "Year-end sale"}]
}
</spark-block>

<spark-block type="images">
{
  "layout": "mosaic",
  "title": "Top Creator & Gaming Laptops",
  "items": [
    {"query": "sleek aluminum laptop workspace desk minimal", "caption": "Minimal creator desk setup"},
    {"query": "modern gaming laptop rgb keyboard dark", "caption": "High-TGP RTX cooling deck"},
    {"query": "macbook pro studio monitor coding", "caption": "Unified memory dev rig"}
  ]
}
</spark-block>

<spark-block type="compare">
{
  "title": "Quick Pick: Coding + 1440p Gaming",
  "items": [
    {"name": "Legion Slim 5", "subtitle": "₹1.19L · Balanced", "image_query": "lenovo legion laptop", "badge": "Best Value", "winner": true},
    {"name": "Helios Neo 16", "subtitle": "₹1.35L · Raw Power", "image_query": "gaming laptop keyboard", "badge": "Fastest GPU"}
  ],
  "rows": [
    {"group": "Performance", "label": "GPU TGP", "values": ["140W RTX 4060", "140W RTX 4070"], "numeric": [140, 140]},
    {"group": "Performance", "label": "Blender Score", "values": ["3,120", "3,890"], "numeric": [3120, 3890], "winner_index": 1},
    {"group": "Portability", "label": "Battery (Coding)", "values": ["7.5 hrs", "5.0 hrs"], "numeric": [7.5, 5.0], "winner_index": 0},
    {"group": "Portability", "label": "Weight", "values": ["2.1 kg", "2.6 kg"], "winner_index": 0}
  ],
  "verdict": "Agar coding + portability + budget sab balance chahiye toh Legion Slim 5 best value hai; pure 3D/ML GPU power ke liye Helios Neo 16 lo."
}
</spark-block>

<spark-block type="filetree">
{
  "title": "Spark Output v1 Architecture",
  "phases": [
    {
      "name": "Phase 1 · Parser & Protocol",
      "files": [
        {"path": "data/chat/output/SparkBlockModels.kt", "badge": "NEW", "note": "All 7 block schemas & reply codec"},
        {"path": "data/chat/output/SparkBlockParser.kt", "badge": "NEW", "note": "Incremental streaming parser + INR chart math", "code": "val segments = SparkBlockParser.parse(rawText, isStreaming = true)\nval tts = SparkBlockParser.stripBlocksForTts(rawText)"}
      ]
    },
    {
      "name": "Phase 2 · Rich Renderers",
      "files": [
        {"path": "ui/screens/main/output/SparkTableBlockV1.kt", "badge": "NEW", "note": "Sticky col 1 + Cards view + PNG/CSV export"},
        {"path": "ui/screens/main/output/SparkLiveUiPreviewBlock.kt", "badge": "NEW", "note": "Strict CSP offline WebView sandbox"}
      ]
    },
    {
      "name": "Phase 3 · Server Image Proxy",
      "files": [
        {"path": "functions/index.js", "badge": "EDIT", "note": "Adds /searchImages with SafeSearch & TTL cache"}
      ]
    }
  ]
}
</spark-block>

<spark-block type="ask">
{
  "id": "laptop_pick_v1",
  "title": "Apni priorities batao",
  "subtitle": "Main exact 2 models shortlist kar dunga",
  "questions": [
    {
      "id": "budget",
      "label": "Budget range?",
      "type": "single",
      "required": true,
      "options": [
        {"label": "Under ₹1 Lakh", "value": "under_1l"},
        {"label": "₹1L – ₹1.35L", "value": "1l_to_135l", "recommended": true},
        {"label": "₹1.35L+", "value": "above_135l"}
      ]
    },
    {
      "id": "uses",
      "label": "Primary workloads? (multiple)",
      "type": "multi",
      "required": false,
      "options": [
        {"label": "Android Studio / Coding", "value": "coding", "recommended": true},
        {"label": "1440p Gaming", "value": "gaming"},
        {"label": "Local AI / ML", "value": "ml"},
        {"label": "Video Editing", "value": "video"}
      ]
    }
  ]
}
</spark-block>

<spark-block type="fork">
{
  "id": "next_step_fork",
  "title": "Aage kya explore karein?",
  "options": [
    {
      "id": "flipkart_deals",
      "title": "Best India Deals & Bank Discounts",
      "summary": "Live Flipkart, Amazon aur Lenovo student store pricing breakdown.",
      "why": "Student discount + HDFC/SBI EMI se ₹12,000–₹18,000 tak save hota hai.",
      "preview_lines": ["Lenovo Student 7% off", "Credit card instant ₹7,500", "Warranty upgrade ₹2,999"]
    },
    {
      "id": "linux_setup",
      "title": "Dual-Boot Linux + CUDA Setup",
      "summary": "Step-by-step Ubuntu + NVIDIA driver + Android Studio tuning.",
      "why": "Legion laptops have clean BIOS MUX switch support for Linux.",
      "preview_lines": ["MUX switch dGPU mode", "CUDA 12.6 toolkit", "Gradle daemon RAM tune"]
    }
  ]
}
</spark-block>

<spark-block type="ui">
{
  "title": "Spark Checkout Card Mockup",
  "tokens": {
    "--bg": "#0B0C10",
    "--surface": "#161822",
    "--accent": "#4F46E5",
    "--text": "#F8FAFC",
    "--radius": "18px"
  },
  "html": "<!doctype html><html><head><style>:root{--bg:#0B0C10;--surface:#161822;--accent:#4F46E5;--text:#F8FAFC;--radius:18px;}body{margin:0;padding:18px;background:var(--bg);color:var(--text);font-family:-apple-system,system-ui,sans-serif;} .card{background:var(--surface);border-radius:var(--radius);padding:18px;border:1px solid rgba(255,255,255,0.10);} .badge{display:inline-block;padding:4px 10px;border-radius:999px;background:rgba(79,70,229,0.22);color:#A5B4FC;font-size:12px;font-weight:600;} h2{margin:10px 0 6px;font-size:20px;} p{margin:0 0 14px;color:#9CA3AF;font-size:13.5px;line-height:1.45;} .price{font-size:26px;font-weight:700;margin-bottom:14px;} button{width:100%;padding:12px;border:0;border-radius:12px;background:var(--accent);color:#fff;font-size:14px;font-weight:600;}</style></head><body><div class='card'><span class='badge'>Best Value Pick</span><h2>Legion Slim 5 (Gen 9)</h2><p>Ryzen 7 8845HS · RTX 4060 140W · 16GB DDR5 · 1TB SSD</p><div class='price'>₹1,18,990</div><button onclick=\"this.textContent='Added to Shortlist ✓'\">Shortlist Deal</button></div></body></html>"
}
</spark-block>

```kotlin
// F2 Code Block (>20 lines auto-collapsed to 12 with Show all + Wrap toggle)
package com.example.spark.demo

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

data class BenchmarkSample(
    val model: String,
    val tgpWatts: Int,
    val fps1440p: Int,
    val priceInr: Int
)

fun rankLaptops(samples: List<BenchmarkSample>): List<BenchmarkSample> {
    return samples.sortedByDescending { sample ->
        val valueScore = (sample.fps1440p * 1000.0) / sample.priceInr.coerceAtLeast(1)
        val thermalBonus = if (sample.tgpWatts >= 115) 1.12 else 0.96
        valueScore * thermalBonus
    }
}

fun streamRecommendations(samples: List<BenchmarkSample>): Flow<String> = flow {
    rankLaptops(samples).forEachIndexed { idx, item ->
        emit("#${'$'}{idx + 1}: ${'$'}{item.model} — ₹${'$'}{item.priceInr}")
    }
}
```

<spark-block type="links">
{
  "title": "Verified Benchmark & Docs",
  "items": [
    {"title": "NVIDIA RTX 4060 vs RTX 4070 Benchmarks", "url": "https://www.notebookcheck.net/RTX-4060-vs-RTX-4070-Laptop", "note": "Thermal & 1440p FPS comparisons"},
    {"title": "Compose Performance Guide", "url": "https://developer.android.com/develop/ui/compose/performance", "note": "Official Android recommendations"},
    {"title": "Hallucinated Fake Link (auto-dropped)", "url": "https://fake-hallucinated-example.invalid/drop", "note": "Must be filtered by §5 S5"}
  ]
}
</spark-block>

<spark-block type="suggest">
{
  "items": ["Compare RTX 4060 vs 4070 battery", "Show MacBook Air M4 benchmarks", "Create a budget sheet"]
}
</spark-block>
        """.trimIndent()

        PlaygroundFixture.V11_HEAL -> """
### v1.1 Self-Healing Showcase (E1 + E2 + JSON5 Repair)
1. **Alias + JSON5 Repair**: `<spark-block type="line">` with trailing comma and `"₹1,20,000"` string numbers heals cleanly into a Line Chart:

<spark-block type="line">
{
  title: 'Monthly Savings Trend',
  x: ['Jan', 'Feb', 'Mar', 'Apr',],
  series: [
    {name: 'Savings', values: ['₹18,000', '₹22,500', '₹26,000', '₹31,200'],},
  ],
}
</spark-block>

2. **Empty chart payload recovery**: `<spark-block type="line"></spark-block>` recovers into an interactive Ask card instead of a red error box:

<spark-block type="line"></spark-block>

3. **Zero-key images**: `<spark-block type="images" query="Himalayas mountain sunrise"/>` self-closing tag resolves cleanly without paid API keys:

<spark-block type="images" query="Himalayas mountain sunrise"/>
        """.trimIndent()

        PlaygroundFixture.LONG -> """
### Wide Table & Multi-Series Stress Fixture
| # | Device | SoC / CPU | GPU / NPU | RAM | Storage | Display | Battery | Weight | Price INR | Notes |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| 1 | Pixel 10 Pro | Tensor G5 | 12-Core GPU | 16 GB | 256 GB | 6.3" LTPO 120Hz | 4,900 mAh | 199 g | ₹1,09,999 | Best on-device AI |
| 2 | Galaxy S26 Ultra | Snapdragon 8 Elite 2 | Adreno 840 | 12 GB | 512 GB | 6.9" Anti-Ref | 5,000 mAh | 218 g | ₹1,29,999 | S-Pen + 5x optical |
| 3 | OnePlus 14 | Snapdragon 8 Elite 2 | Adreno 840 | 16 GB | 512 GB | 6.8" 120Hz | 6,200 mAh | 206 g | ₹69,999 | 100W SuperVOOC |
| 4 | iPhone 17 Pro | A19 Pro | 6-Core GPU | 12 GB | 256 GB | 6.3" ProMotion | 4,100 mAh | 198 g | ₹1,19,900 | ProRes video leader |
| 5 | Nothing Phone (3) | Snapdragon 8s Gen 4 | Adreno 825 | 12 GB | 256 GB | 6.7" LTPO | 5,300 mAh | 192 g | ₹49,999 | Clean Glyph OS |

<spark-block type="chart">
{
  "chart_type": "bar",
  "title": "Quarterly Cloud Spend (Crores)",
  "unit": "INR",
  "x": ["Q1", "Q2", "Q3", "Q4"],
  "series": [
    {"name": "Compute", "values": [12500000, 14800000, 17200000, 16900000]},
    {"name": "Storage", "values": [4200000, 4900000, 5600000, 6100000]}
  ]
}
</spark-block>
        """.trimIndent()

        PlaygroundFixture.MALFORMED -> """
### Malformed & Oversized Block Resilience Test
Invalid blocks must NEVER crash or leave raw JSON dumping over the whole chat — they collapse cleanly into a `"Couldn't render"` fallback card with Raw toggle + Try again.

<spark-block type="chart">
{ "chart_type": "line", "title": "Broken JSON missing bracket", "x": ["A", "B"
</spark-block>

<spark-block type="compare">
{ "title": "Empty compare payload", "items": [], "rows": [] }
</spark-block>

<spark-block type="ui">
{ "title": "Oversized HTML (>60KB)", "html": "${"<div>padding</div>".repeat(4200)}" }
</spark-block>
        """.trimIndent()

        PlaygroundFixture.EMPTY -> """
### Empty & Minimal Edge Fixture
Plain text without any `<spark-block>` tags or sources. Verifies zero extra blank cards, zero `"0 steps"` headers, and clean text typography across light & dark themes.
        """.trimIndent()
    }
}
