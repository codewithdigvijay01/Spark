package com.example.ui.screens.main

import android.annotation.SuppressLint
import android.content.Intent
import android.util.LruCache
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.runtime.collectAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material.icons.outlined.WrapText
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.platform.TextToolbar
import androidx.compose.ui.platform.TextToolbarStatus
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.components.GlassPopover
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalSparkTokens
import com.example.ui.theme.NotoSansDevanagariFont
import com.example.util.glassPress
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

enum class HeadingCategory {
    CAPABILITIES,
    COMPARISON,
    RECOMMENDATION,
    IMPORTANT,
    HOW_IT_WORKS,
    DIFFERENCES,
    ADVANTAGES,
    DISADVANTAGES,
    STEPS,
    SECURITY,
    PERFORMANCE,
    NONE
}

sealed interface MarkdownBlock {
    val schemaVersion: String get() = "v1"

    data class Heading(
        val level: Int,
        val text: String,
        val category: HeadingCategory = detectHeadingCategory(text)
    ) : MarkdownBlock

    data class Paragraph(val text: String) : MarkdownBlock
    data class BulletList(val items: List<String>) : MarkdownBlock
    data class NumberedList(val items: List<Pair<String, String>>) : MarkdownBlock
    data class Quote(val text: String) : MarkdownBlock
    data class Table(val headers: List<String>, val rows: List<List<String>>) : MarkdownBlock
    data class Comparison(
        val title: String,
        val headers: List<String>,
        val rows: List<List<String>>
    ) : MarkdownBlock
    data class Recommendation(
        val title: String,
        val items: List<String>,
        val summary: String = ""
    ) : MarkdownBlock
    data class ImageGallery(
        val images: List<Pair<String, String>>
    ) : MarkdownBlock
    data class CodeBlock(val language: String, val code: String) : MarkdownBlock
    data object Divider : MarkdownBlock
}

internal fun detectHeadingCategory(rawHeading: String): HeadingCategory {
    val norm = rawHeading.trim().lowercase().removeSuffix(":")
    return when {
        norm.contains("core capabilit") || norm.contains("key feature") || norm.contains("features") || norm.contains("architecture") -> HeadingCategory.CAPABILITIES
        norm.contains("comparison") || norm.contains(" vs ") || norm.contains("versus") || norm.contains("compare") -> HeadingCategory.COMPARISON
        norm.contains("recommendation") || norm.contains("meri recommendation") || norm.contains("best choice") || norm.contains("verdict") || norm.contains("kaunsa lena") || norm.contains("konsa lena") -> HeadingCategory.RECOMMENDATION
        norm.contains("important") || norm.contains("suggestion") || norm.contains("note") || norm.contains("caution") || norm.contains("warning") || norm.contains("consider") -> HeadingCategory.IMPORTANT
        norm.contains("how it works") || norm.contains("kaise kaam") || norm.contains("mechanism") || norm.contains("workflow") -> HeadingCategory.HOW_IT_WORKS
        norm.contains("key difference") || norm.contains("difference") || norm.contains("fark") || norm.contains("antar") -> HeadingCategory.DIFFERENCES
        norm.contains("advantage") || norm.contains("pros") || norm.contains("strength") || norm.contains("benefit") || norm.contains("fayde") -> HeadingCategory.ADVANTAGES
        norm.contains("disadvantage") || norm.contains("cons") || norm.contains("limitation") || norm.contains("drawback") || norm.contains("nuksan") -> HeadingCategory.DISADVANTAGES
        norm.contains("step-by-step") || norm.contains("steps") || norm.contains("guide") || norm.contains("how to") -> HeadingCategory.STEPS
        norm.contains("security") || norm.contains("privacy") || norm.contains("safety") -> HeadingCategory.SECURITY
        norm.contains("performance") || norm.contains("speed") || norm.contains("benchmark") || norm.contains("efficiency") -> HeadingCategory.PERFORMANCE
        else -> HeadingCategory.NONE
    }
}

private data class ParsedMarkdownEntry(
    val cleanMarkdown: String,
    val blocks: List<MarkdownBlock>,
    val stickerType: String?
)

/**
 * Tailored per-block entrance spec for progressive assistant response reveal (Prompt 2 Part 3).
 * Ensures headings, paragraphs, lists, and coherent surfaces (code blocks, tables, quotes)
 * enter smoothly ONCE without restarting animations on previously rendered content.
 */
@androidx.compose.runtime.Immutable
data class SparkBlockRevealSpec(
    val durationMs: Int,
    val riseDp: Float,
    val initialScale: Float,
    val itemStaggerMs: Int = 0
)

@androidx.compose.runtime.Stable
class SparkMarkdownRevealState {
    private val initialCutoffByMessage = java.util.concurrent.ConcurrentHashMap<String, Int>()
    private val completedBlockKeys = java.util.Collections.synchronizedSet(HashSet<String>())

    fun resolveInitialBlockCutoff(messageId: String, isStreaming: Boolean): Int {
        if (messageId.isBlank()) return if (isStreaming) 0 else Int.MAX_VALUE
        return initialCutoffByMessage.computeIfAbsent(messageId) {
            if (isStreaming) 0 else Int.MAX_VALUE
        }
    }

    fun isCompleted(messageId: String, blockKey: String): Boolean {
        if (messageId.isBlank()) return false
        return completedBlockKeys.contains("$messageId::$blockKey")
    }

    fun markCompleted(messageId: String, blockKey: String) {
        if (messageId.isBlank()) return
        completedBlockKeys.add("$messageId::$blockKey")
    }

    fun clearMessage(messageId: String) {
        if (messageId.isBlank()) return
        initialCutoffByMessage.remove(messageId)
        val prefix = "$messageId::"
        synchronized(completedBlockKeys) {
            val it = completedBlockKeys.iterator()
            while (it.hasNext()) {
                if (it.next().startsWith(prefix)) it.remove()
            }
        }
    }

    fun clearAll() {
        initialCutoffByMessage.clear()
        completedBlockKeys.clear()
    }
}

object SparkBlockRevealPolicy {
    fun specFor(block: MarkdownBlock, reduceMotion: Boolean = false): SparkBlockRevealSpec {
        if (reduceMotion) {
            return SparkBlockRevealSpec(
                durationMs = com.example.ui.components.SparkChatMotion.REDUCED_MOTION_CAP_MS,
                riseDp = 0f,
                initialScale = 1f,
                itemStaggerMs = 0
            )
        }
        return when (block) {
            is MarkdownBlock.Heading -> SparkBlockRevealSpec(
                durationMs = com.example.ui.components.SparkChatMotion.BLOCK_HEADING_REVEAL_MS,
                riseDp = 6f,
                initialScale = 1f
            )
            is MarkdownBlock.Paragraph -> SparkBlockRevealSpec(
                durationMs = com.example.ui.components.SparkChatMotion.BLOCK_PARAGRAPH_REVEAL_MS,
                riseDp = 6f,
                initialScale = 1f
            )
            is MarkdownBlock.BulletList,
            is MarkdownBlock.NumberedList -> SparkBlockRevealSpec(
                durationMs = com.example.ui.components.SparkChatMotion.BLOCK_HEADING_REVEAL_MS,
                riseDp = 6f,
                initialScale = 1f,
                itemStaggerMs = com.example.ui.components.SparkChatMotion.LIST_ITEM_STAGGER_MS
            )
            is MarkdownBlock.CodeBlock,
            is MarkdownBlock.Table,
            is MarkdownBlock.Comparison -> SparkBlockRevealSpec(
                durationMs = com.example.ui.components.SparkChatMotion.BLOCK_SURFACE_REVEAL_MS,
                riseDp = 0f,
                initialScale = 1f
            )
            is MarkdownBlock.Recommendation,
            is MarkdownBlock.Quote -> SparkBlockRevealSpec(
                durationMs = com.example.ui.components.SparkChatMotion.BLOCK_SURFACE_REVEAL_MS,
                riseDp = 4f,
                initialScale = 1f
            )
            is MarkdownBlock.ImageGallery,
            MarkdownBlock.Divider -> SparkBlockRevealSpec(
                durationMs = 140,
                riseDp = 0f,
                initialScale = 1f
            )
        }
    }

    /** Caps per-item stagger at 6 items (indices 0..5) so long lists stay crisp. */
    fun computeItemStaggerDelayMs(newlyArrivedOffset: Int, staggerMs: Int): Long {
        if (staggerMs <= 0 || newlyArrivedOffset <= 0) return 0L
        return (newlyArrivedOffset.coerceAtMost(5) * staggerMs).toLong()
    }
}

// PART G: Per-message parsed Markdown LRU caches so scrolling never re-parses on the main thread
private val markdownBlockCache = LruCache<String, ParsedMarkdownEntry>(160)
private val inlineAnnotatedCache = LruCache<String, AnnotatedString>(600)

internal fun clearSparkMarkdownCaches() {
    markdownBlockCache.evictAll()
    inlineAnnotatedCache.evictAll()
    SparkCodeHighlightCache.clear()
}

private class SparkGlassTextToolbar : TextToolbar {
    override var status: TextToolbarStatus by mutableStateOf(TextToolbarStatus.Hidden)
        private set

    var selectionRect: Rect by mutableStateOf(Rect.Zero)
        private set

    var onCopyRequested: (() -> Unit)? by mutableStateOf(null)
        private set

    var onSelectAllRequested: (() -> Unit)? by mutableStateOf(null)
        private set

    override fun showMenu(
        rect: Rect,
        onCopyRequested: (() -> Unit)?,
        onPasteRequested: (() -> Unit)?,
        onCutRequested: (() -> Unit)?,
        onSelectAllRequested: (() -> Unit)?
    ) {
        this.selectionRect = rect
        this.onCopyRequested = onCopyRequested
        this.onSelectAllRequested = onSelectAllRequested
        this.status = TextToolbarStatus.Shown
    }

    override fun hide() {
        this.status = TextToolbarStatus.Hidden
    }
}

private val STICKER_REGEX = Regex("\\[sticker:(happy|celebrate|thinking|love|wow|ok)\\]", RegexOption.IGNORE_CASE)

fun extractStickerAndCleanText(markdown: String): Pair<String, String?> {
    val match = STICKER_REGEX.find(markdown)
    val stickerType = match?.groupValues?.getOrNull(1)?.lowercase()
    val cleanedText = if (match != null) {
        markdown.replace(match.value, "").trimEnd()
    } else {
        markdown
    }
    return cleanedText to stickerType
}

/**
 * Checks whether an inline snippet inside backticks is real code/commands/file names
 * rather than math, numbers, or arithmetic (e.g. `5 x 63 = 315` or `42`).
 */
fun isRealCodeSnippet(snippet: String): Boolean {
    val trimmed = snippet.trim()
    if (trimmed.isEmpty()) return false

    // Numbers, basic arithmetic, math symbols, equations, percentages
    val mathRegex = Regex("^[\\d\\s+\\-*/=xX×÷%.,:()^<>≈±]+$")
    if (mathRegex.matches(trimmed)) {
        return false
    }

    // Code indicators, extensions, commands, syntax
    val codeKeywords = listOf(
        ".", "(", ")", "[", "]", "{", "}", "$", "_", "/", "\\", "<", ">", "=", ":", ";",
        "val ", "var ", "fun ", "def ", "class ", "import ", "const ",
        "let ", "git ", "npm ", "cd ", "ls ", "run ", "sudo ", "echo ",
        "SELECT ", "WHERE ", "FROM ", "true", "false", "null", "nil"
    )
    if (codeKeywords.any { trimmed.contains(it) }) return true

    // Identifiers or camelCase/snake-case/kebab-case names
    if (trimmed.contains("_") || trimmed.contains("-") || Regex("^[a-zA-Z][a-zA-Z0-9_]*$").matches(trimmed)) {
        return true
    }

    return false
}

/**
 * Returns true ONLY for web-previewable languages (HTML, CSS, JavaScript, SVG).
 * Go, Python, Java, Kotlin, C++, Rust, SQL, etc. return false so no fake Preview button is shown.
 */
internal fun isWebPreviewableLanguage(language: String, code: String): Boolean {
    val norm = language.trim().lowercase()
    if (norm in setOf("html", "htm", "css", "javascript", "js", "svg")) {
        return true
    }
    if (norm.isEmpty()) {
        val trimmed = code.trimStart()
        return trimmed.startsWith("<!DOCTYPE html", ignoreCase = true) ||
            trimmed.startsWith("<html", ignoreCase = true)
    }
    return false
}

/**
 * PART E & G: Full-width AI Markdown output with off-main-thread cached parsing,
 * native text selection across the whole answer (one SelectionContainer, Compose Text only),
 * and a floating glass toolbar (Copy, Select all, Share, Ask).
 */
@Composable
fun MarkdownTextContent(
    markdown: String,
    modifier: Modifier = Modifier,
    isStreaming: Boolean = false,
    enhancedAnimation: Boolean = true,
    isLightTheme: Boolean = !LocalSparkTokens.current.isDark,
    textColor: Color = if (isLightTheme) Color(0xFF252525) else Color(0xFFF2F4F8),
    onAskSelection: ((String) -> Unit)? = null,
    selectionClearNonce: Int = 0,
    onToast: ((String) -> Unit)? = null,
    messageId: String = "",
    revealState: SparkMarkdownRevealState? = null
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current

    val immediateCached = remember(markdown, isStreaming) {
        if (!isStreaming) markdownBlockCache.get(markdown) else null
    }
    var parsedEntry by remember { mutableStateOf(immediateCached) }

    if (immediateCached != null && parsedEntry !== immediateCached) {
        parsedEntry = immediateCached
    }

    var lastStreamParseMs by remember { mutableStateOf(0L) }

    LaunchedEffect(markdown, isStreaming) {
        if (!isStreaming) {
            val existing = markdownBlockCache.get(markdown)
            if (existing != null) {
                parsedEntry = existing
            } else {
                val computed = withContext(Dispatchers.Default) {
                    val (clean, sticker) = extractStickerAndCleanText(markdown)
                    val incremental = com.example.ui.components.SparkStreamingMarkdownCache.parseIncremental(
                        markdown = clean,
                        isStreaming = false
                    )
                    ParsedMarkdownEntry(
                        cleanMarkdown = clean,
                        blocks = incremental.allBlocks,
                        stickerType = sticker
                    )
                }
                markdownBlockCache.put(markdown, computed)
                parsedEntry = computed
            }
        } else {
            // Frame-paced streaming batch window (~32 ms): coalesce rapid token bursts after the first
            // immediate render so fast Gemini streams never thrash parses or main-thread invalidations.
            val nowMs = System.currentTimeMillis()
            val sinceLast = nowMs - lastStreamParseMs
            if (parsedEntry != null && sinceLast in 0 until com.example.ui.components.SparkChatMotion.STREAM_BATCH_WINDOW_MS) {
                delay(com.example.ui.components.SparkChatMotion.STREAM_BATCH_WINDOW_MS - sinceLast)
            }
            val computed = withContext(Dispatchers.Default) {
                val (clean, sticker) = extractStickerAndCleanText(markdown)
                val incremental = com.example.ui.components.SparkStreamingMarkdownCache.parseIncremental(
                    markdown = clean,
                    isStreaming = true
                )
                ParsedMarkdownEntry(
                    cleanMarkdown = clean,
                    blocks = incremental.allBlocks,
                    stickerType = sticker
                )
            }
            lastStreamParseMs = System.currentTimeMillis()
            parsedEntry = computed
        }
    }

    val activeEntry = parsedEntry
    val blocks = activeEntry?.blocks ?: remember(markdown) {
        listOf(MarkdownBlock.Paragraph(markdown))
    }
    val allCodeBlocks = remember(blocks) {
        blocks.filterIsInstance<MarkdownBlock.CodeBlock>()
    }
    val stickerType = activeEntry?.stickerType
    val cleanMarkdown = activeEntry?.cleanMarkdown ?: markdown

    val glassToolbar = remember { SparkGlassTextToolbar() }
    var containerWindowOffset by remember { mutableStateOf(Offset.Zero) }

    val toolbarAnchorBounds = remember(glassToolbar.selectionRect, containerWindowOffset) {
        val rect = glassToolbar.selectionRect
        if (rect == Rect.Zero) {
            IntRect(
                left = containerWindowOffset.x.roundToInt(),
                top = containerWindowOffset.y.roundToInt(),
                right = (containerWindowOffset.x + 200f).roundToInt(),
                bottom = (containerWindowOffset.y + 40f).roundToInt()
            )
        } else {
            // TextToolbar rect is in root/window coordinates
            IntRect(
                left = rect.left.roundToInt(),
                top = rect.top.roundToInt(),
                right = rect.right.roundToInt(),
                bottom = rect.bottom.roundToInt()
            )
        }
    }

    // PART E: Floating Glass Text Selection Toolbar (Copy, Select all, Share, Ask)
    GlassPopover(
        visible = glassToolbar.status == TextToolbarStatus.Shown && !isStreaming,
        onDismiss = { glassToolbar.hide() },
        anchorBounds = toolbarAnchorBounds,
        preferAbove = true,
        minWidth = 220.dp,
        maxWidth = 310.dp,
        width = 264.dp,
        shape = RoundedCornerShape(999.dp),
        isLightTheme = isLightTheme,
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
        testTag = "ai_selection_glass_toolbar"
    ) {
        val labelColor = if (isLightTheme) Color(0xFF171717) else Color.White
        val dividerColor = if (isLightTheme) Color(0xFFE5E5EA) else Color.White.copy(alpha = 0.14f)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            @Composable
            fun ToolbarActionPill(label: String, tag: String, onClick: () -> Unit) {
                Box(
                    modifier = Modifier
                        .height(34.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .glassPress(
                            pressedScale = 0.95f,
                            onClick = onClick
                        )
                        .padding(horizontal = 10.dp)
                        .testTag(tag),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        color = labelColor,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = InterFont,
                        maxLines = 1
                    )
                }
            }

            ToolbarActionPill(
                label = "Copy",
                tag = "toolbar_copy_btn",
                onClick = {
                    glassToolbar.onCopyRequested?.invoke()
                    glassToolbar.hide()
                }
            )
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(16.dp)
                    .background(dividerColor)
            )
            ToolbarActionPill(
                label = "Select all",
                tag = "toolbar_select_all_btn",
                onClick = {
                    glassToolbar.onSelectAllRequested?.invoke()
                }
            )
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(16.dp)
                    .background(dividerColor)
            )
            ToolbarActionPill(
                label = "Share",
                tag = "toolbar_share_btn",
                onClick = {
                    glassToolbar.onCopyRequested?.invoke()
                    val selectedText = clipboardManager.getText()?.text?.takeIf { it.isNotBlank() } ?: cleanMarkdown
                    glassToolbar.hide()
                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, selectedText)
                    }
                    context.startActivity(Intent.createChooser(sendIntent, "Share text"))
                }
            )
            if (onAskSelection != null) {
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(16.dp)
                        .background(dividerColor)
                )
                ToolbarActionPill(
                    label = "Ask",
                    tag = "toolbar_ask_btn",
                    onClick = {
                        glassToolbar.onCopyRequested?.invoke()
                        val selectedText = clipboardManager.getText()?.text?.takeIf { it.isNotBlank() } ?: cleanMarkdown
                        glassToolbar.hide()
                        onAskSelection(selectedText)
                    }
                )
            }
        }
    }

    LaunchedEffect(selectionClearNonce) {
        if (selectionClearNonce > 0) {
            glassToolbar.hide()
        }
    }

    CompositionLocalProvider(LocalTextToolbar provides glassToolbar) {
        androidx.compose.runtime.key(selectionClearNonce) {
            SelectionContainer(
                modifier = Modifier.onGloballyPositioned { coords ->
                    if (coords.isAttached) {
                        val b = coords.boundsInWindow()
                        containerWindowOffset = Offset(b.left, b.top)
                    }
                }
            ) {
            Column(
                modifier = modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Track which block indices existed when this message mounted vs arrived live during streaming.
                // Historical messages start at full opacity; newly arrived streaming blocks animate ONCE per block
                // (persisted across LazyColumn recycling in SparkMarkdownRevealState) and NEVER restart.
                val localCompletedIndices = remember(messageId) { mutableSetOf<Int>() }
                val initiallyPresentBlockCount = remember(messageId, revealState) {
                    revealState?.resolveInitialBlockCutoff(messageId, isStreaming)
                        ?: if (isStreaming) 0 else Int.MAX_VALUE
                }

                blocks.forEachIndexed { index, block ->
                    val isLastBlock = index == blocks.lastIndex
                    val blockKey = "b_$index"
                    key(index) {
                        val alreadyRevealed = (revealState?.isCompleted(messageId, blockKey) == true) ||
                            localCompletedIndices.contains(index)
                        val shouldAnimateEntrance = enhancedAnimation &&
                            index >= initiallyPresentBlockCount &&
                            !alreadyRevealed
                        val revealSpec = remember(block::class, enhancedAnimation) {
                            SparkBlockRevealPolicy.specFor(block, reduceMotion = !enhancedAnimation)
                        }
                        val blockProgress = remember(messageId, index) {
                            androidx.compose.animation.core.Animatable(if (shouldAnimateEntrance) 0f else 1f)
                        }
                        LaunchedEffect(messageId, index, shouldAnimateEntrance) {
                            if (shouldAnimateEntrance) {
                                blockProgress.animateTo(
                                    targetValue = 1f,
                                    animationSpec = tween(
                                        durationMillis = revealSpec.durationMs,
                                        easing = com.example.ui.components.SparkChatMotion.EmphasizedDecelerate
                                    )
                                )
                                localCompletedIndices.add(index)
                                revealState?.markCompleted(messageId, blockKey)
                            } else {
                                blockProgress.snapTo(1f)
                                if (index < initiallyPresentBlockCount) {
                                    revealState?.markCompleted(messageId, blockKey)
                                }
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer {
                                    val p = blockProgress.value.coerceIn(0f, 1f)
                                    if (p < 0.999f) {
                                        alpha = p
                                        if (revealSpec.riseDp > 0f) {
                                            translationY = (1f - p) * revealSpec.riseDp.dp.toPx()
                                        }
                                        if (revealSpec.initialScale < 1f) {
                                            val s = revealSpec.initialScale + (1f - revealSpec.initialScale) * p
                                            scaleX = s
                                            scaleY = s
                                        }
                                    }
                                }
                        ) {
                            RenderSingleMarkdownBlock(
                                block = block,
                                allCodeBlocks = allCodeBlocks,
                                textColor = textColor,
                                isLightTheme = isLightTheme,
                                showCaret = isLastBlock && isStreaming,
                                isStreaming = isStreaming,
                                blockIndex = index,
                                animateStreamingItems = isStreaming && enhancedAnimation && index >= initiallyPresentBlockCount,
                                messageId = messageId,
                                revealState = revealState
                            )
                        }
                    }
                }

                // §5 S7 (E6 fix): Never render jumbo 96dp sticker in layout flow when blocks_v11 is active
                val blocksV11Active = com.example.util.UiPrefs.stateFlow.value.blocksV11Enabled
                if (!blocksV11Active && stickerType != null && !isStreaming) {
                    Spacer(modifier = Modifier.height(6.dp))
                    SparkAnimatedSticker(
                        stickerKey = stickerType,
                        modifier = Modifier
                            .align(Alignment.Start)
                            .padding(top = 4.dp, bottom = 4.dp)
                    )
                }
            }
        }
        }
    }
}

@Composable
private fun SectionHeadingMonochromeIcon(
    category: HeadingCategory,
    tint: Color,
    modifier: Modifier = Modifier
) {
    if (category == HeadingCategory.NONE) return
    Canvas(modifier = modifier.size(18.dp)) {
        val strokeWidth = 1.65.dp.toPx()
        val w = size.width
        val h = size.height
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(
            width = strokeWidth,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
            join = androidx.compose.ui.graphics.StrokeJoin.Round
        )
        when (category) {
            HeadingCategory.CAPABILITIES -> {
                // Minimal 2x2 grid icon
                val r = w * 0.32f
                val gap = w * 0.12f
                val start = (w - (2 * r + gap)) / 2f
                drawRoundRect(tint, Offset(start, start), androidx.compose.ui.geometry.Size(r, r), androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()), style = stroke)
                drawRoundRect(tint, Offset(start + r + gap, start), androidx.compose.ui.geometry.Size(r, r), androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()), style = stroke)
                drawRoundRect(tint, Offset(start, start + r + gap), androidx.compose.ui.geometry.Size(r, r), androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()), style = stroke)
                drawRoundRect(tint, Offset(start + r + gap, start + r + gap), androidx.compose.ui.geometry.Size(r, r), androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()), style = stroke)
            }
            HeadingCategory.COMPARISON, HeadingCategory.DIFFERENCES -> {
                // Minimal side-by-side comparison columns icon
                val pad = w * 0.14f
                val boxW = w - 2 * pad
                drawRoundRect(
                    tint,
                    Offset(pad, pad),
                    androidx.compose.ui.geometry.Size(boxW, h - 2 * pad),
                    androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()),
                    style = stroke
                )
                drawLine(tint, Offset(w * 0.5f, pad), Offset(w * 0.5f, h - pad), strokeWidth)
            }
            HeadingCategory.RECOMMENDATION -> {
                // Minimal lightbulb / recommendation spark icon
                drawCircle(
                    color = tint,
                    radius = w * 0.27f,
                    center = Offset(w * 0.5f, h * 0.40f),
                    style = stroke
                )
                drawLine(tint, Offset(w * 0.38f, h * 0.74f), Offset(w * 0.62f, h * 0.74f), strokeWidth, androidx.compose.ui.graphics.StrokeCap.Round)
                drawLine(tint, Offset(w * 0.42f, h * 0.86f), Offset(w * 0.58f, h * 0.86f), strokeWidth, androidx.compose.ui.graphics.StrokeCap.Round)
            }
            HeadingCategory.IMPORTANT -> {
                // Minimal circle info icon
                drawCircle(tint, radius = w * 0.38f, center = Offset(w * 0.5f, h * 0.5f), style = stroke)
                drawLine(tint, Offset(w * 0.5f, h * 0.46f), Offset(w * 0.5f, h * 0.70f), strokeWidth, androidx.compose.ui.graphics.StrokeCap.Round)
                drawCircle(tint, radius = strokeWidth * 0.65f, center = Offset(w * 0.5f, h * 0.31f))
            }
            HeadingCategory.HOW_IT_WORKS, HeadingCategory.STEPS -> {
                // Minimal checklist/steps icon
                drawLine(tint, Offset(w * 0.34f, h * 0.28f), Offset(w * 0.82f, h * 0.28f), strokeWidth, androidx.compose.ui.graphics.StrokeCap.Round)
                drawLine(tint, Offset(w * 0.34f, h * 0.50f), Offset(w * 0.82f, h * 0.50f), strokeWidth, androidx.compose.ui.graphics.StrokeCap.Round)
                drawLine(tint, Offset(w * 0.34f, h * 0.72f), Offset(w * 0.82f, h * 0.72f), strokeWidth, androidx.compose.ui.graphics.StrokeCap.Round)
                drawCircle(tint, radius = strokeWidth * 0.6f, center = Offset(w * 0.18f, h * 0.28f))
                drawCircle(tint, radius = strokeWidth * 0.6f, center = Offset(w * 0.18f, h * 0.50f))
                drawCircle(tint, radius = strokeWidth * 0.6f, center = Offset(w * 0.18f, h * 0.72f))
            }
            HeadingCategory.ADVANTAGES -> {
                // Minimal check circle
                drawCircle(tint, radius = w * 0.38f, center = Offset(w * 0.5f, h * 0.5f), style = stroke)
                val p = androidx.compose.ui.graphics.Path().apply {
                    moveTo(w * 0.34f, h * 0.52f)
                    lineTo(w * 0.46f, h * 0.64f)
                    lineTo(w * 0.68f, h * 0.38f)
                }
                drawPath(p, tint, style = stroke)
            }
            HeadingCategory.DISADVANTAGES -> {
                // Minimal minus circle
                drawCircle(tint, radius = w * 0.38f, center = Offset(w * 0.5f, h * 0.5f), style = stroke)
                drawLine(tint, Offset(w * 0.34f, h * 0.5f), Offset(w * 0.66f, h * 0.5f), strokeWidth, androidx.compose.ui.graphics.StrokeCap.Round)
            }
            HeadingCategory.SECURITY -> {
                // Minimal shield outline
                val p = androidx.compose.ui.graphics.Path().apply {
                    moveTo(w * 0.5f, h * 0.14f)
                    lineTo(w * 0.82f, h * 0.26f)
                    lineTo(w * 0.82f, h * 0.52f)
                    cubicTo(w * 0.82f, h * 0.72f, w * 0.66f, h * 0.84f, w * 0.5f, h * 0.90f)
                    cubicTo(w * 0.34f, h * 0.84f, w * 0.18f, h * 0.72f, w * 0.18f, h * 0.52f)
                    lineTo(w * 0.18f, h * 0.26f)
                    close()
                }
                drawPath(p, tint, style = stroke)
            }
            HeadingCategory.PERFORMANCE -> {
                // Minimal lightning/bolt outline
                val p = androidx.compose.ui.graphics.Path().apply {
                    moveTo(w * 0.56f, h * 0.14f)
                    lineTo(w * 0.24f, h * 0.54f)
                    lineTo(w * 0.48f, h * 0.54f)
                    lineTo(w * 0.44f, h * 0.86f)
                    lineTo(w * 0.76f, h * 0.46f)
                    lineTo(w * 0.52f, h * 0.46f)
                    close()
                }
                drawPath(p, tint, style = stroke)
            }
            HeadingCategory.NONE -> Unit
        }
    }
}

@Composable
private fun RenderSingleMarkdownBlock(
    block: MarkdownBlock,
    allCodeBlocks: List<MarkdownBlock.CodeBlock>,
    textColor: Color,
    isLightTheme: Boolean,
    showCaret: Boolean,
    isStreaming: Boolean = false,
    blockIndex: Int,
    animateStreamingItems: Boolean = false,
    messageId: String = "",
    revealState: SparkMarkdownRevealState? = null
) {
    val accentColor = if (isLightTheme) Color(0xFF252525) else Color(0xFFF8FAFC)
    val linkAccentColor = com.example.ui.theme.LocalSparkAccent.current.linkColor(!isLightTheme)
    val primaryHeadingColor = if (isLightTheme) Color(0xFF1E1E22) else Color(0xFFF8FAFC)
    val sparkTypography = com.example.ui.theme.LocalSparkTypography.current
    val activeFontFamily = sparkTypography.primaryFontFamily
    val bodyFontSize = sparkTypography.aiResponseSizeSp.sp
    val bodyLineHeight = (sparkTypography.aiResponseSizeSp * 1.50f).sp
    val bodyDevanagariLineHeight = (sparkTypography.aiResponseSizeSp * 1.64f).sp
    val bodyWeight = sparkTypography.weightPreference.bodyWeight

    when (block) {
        is MarkdownBlock.Heading -> {
            val hasDevanagari = block.text.any { it in '\u0900'..'\u097F' }
            val fontSize = when (block.level) {
                1 -> sparkTypography.mainHeadingSizeSp.sp
                2 -> sparkTypography.sectionHeadingSizeSp.sp
                3 -> sparkTypography.subHeadingSizeSp.sp
                else -> (sparkTypography.subHeadingSizeSp - 1.2f).coerceAtLeast(15f).sp
            }
            val fontWeight = when (block.level) {
                1, 2 -> sparkTypography.weightPreference.headingWeight
                else -> sparkTypography.weightPreference.emphasisWeight
            }
            val letterSpacing = when (block.level) {
                1 -> (-0.35).sp
                2 -> (-0.22).sp
                else -> (-0.12).sp
            }
            val lineHeight = if (hasDevanagari) {
                (fontSize.value * 1.54f).sp
            } else {
                (fontSize.value * 1.28f).sp
            }
            val topPadding = if (blockIndex == 0) {
                2.dp
            } else {
                when (block.level) {
                    1 -> 16.dp
                    2 -> 12.dp
                    else -> 8.dp
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = topPadding, bottom = 4.dp)
            ) {
                if (block.category != HeadingCategory.NONE) {
                    SectionHeadingMonochromeIcon(
                        category = block.category,
                        tint = primaryHeadingColor,
                        modifier = Modifier.padding(end = 8.dp)
                    )
                }
                Text(
                    text = parseInlineMarkdown(block.text, primaryHeadingColor, isLightTheme, linkAccentColor),
                    fontFamily = activeFontFamily,
                    fontWeight = fontWeight,
                    fontSize = fontSize,
                    lineHeight = lineHeight,
                    letterSpacing = letterSpacing,
                    color = primaryHeadingColor,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (showCaret) {
                    StreamingCaret(accentColor)
                }
            }
        }

        is MarkdownBlock.Paragraph -> {
            val hasDevanagari = block.text.any { it in '\u0900'..'\u097F' }
            val lineHeight = if (hasDevanagari) bodyDevanagariLineHeight else bodyLineHeight

            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = parseInlineMarkdown(block.text, textColor, isLightTheme, linkAccentColor),
                    fontFamily = activeFontFamily,
                    fontWeight = bodyWeight,
                    fontSize = bodyFontSize,
                    lineHeight = lineHeight,
                    color = textColor,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (showCaret) {
                    StreamingCaret(accentColor)
                }
            }
        }

        is MarkdownBlock.BulletList -> {
            // Solid monochrome (#171717) bullet markers in light mode, clean white/slate in dark mode
            val bulletDotColor = if (isLightTheme) Color(0xFF171717) else Color(0xFFE2E8F0)
            val revealedItems = remember(messageId, blockIndex) { mutableSetOf<Int>() }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                block.items.forEachIndexed { itemIdx, rawItem ->
                    key(itemIdx) {
                        val isLast = showCaret && itemIdx == block.items.lastIndex
                        val isNested = rawItem.startsWith("  ")
                        val item = rawItem.trimStart()
                        val hasDevanagari = item.any { it in '\u0900'..'\u097F' }
                        val lineHeight = if (hasDevanagari) bodyDevanagariLineHeight else bodyLineHeight

                        val itemKey = "b_${blockIndex}_i_$itemIdx"
                        val alreadyRevealed = (revealState?.isCompleted(messageId, itemKey) == true) ||
                            revealedItems.contains(itemIdx)
                        val shouldAnimateItem = animateStreamingItems && !alreadyRevealed
                        val itemAnim = remember(messageId, blockIndex, itemIdx) {
                            androidx.compose.animation.core.Animatable(if (shouldAnimateItem) 0f else 1f)
                        }
                        LaunchedEffect(messageId, blockIndex, itemIdx, shouldAnimateItem) {
                            if (shouldAnimateItem) {
                                val delayMs = SparkBlockRevealPolicy.computeItemStaggerDelayMs(
                                    newlyArrivedOffset = itemIdx,
                                    staggerMs = com.example.ui.components.SparkChatMotion.LIST_ITEM_STAGGER_MS
                                )
                                if (delayMs > 0L) delay(delayMs)
                                itemAnim.animateTo(
                                    targetValue = 1f,
                                    animationSpec = tween(
                                        durationMillis = com.example.ui.components.SparkChatMotion.BLOCK_HEADING_REVEAL_MS,
                                        easing = com.example.ui.components.SparkChatMotion.EmphasizedDecelerate
                                    )
                                )
                                revealedItems.add(itemIdx)
                                revealState?.markCompleted(messageId, itemKey)
                            } else {
                                itemAnim.snapTo(1f)
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer {
                                    val p = itemAnim.value.coerceIn(0f, 1f)
                                    if (p < 0.999f) {
                                        alpha = p
                                        translationY = (1f - p) * 6.dp.toPx()
                                    }
                                }
                                .padding(start = if (isNested) 20.dp else 4.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Box(
                                modifier = Modifier
                                    .padding(top = 10.5.dp, end = 12.dp)
                                    .size(if (isNested) 4.5.dp else 5.5.dp)
                                    .clip(CircleShape)
                                    .background(bulletDotColor)
                            )

                            Text(
                                text = parseInlineMarkdown(item, textColor, isLightTheme, linkAccentColor),
                                fontFamily = activeFontFamily,
                                fontWeight = bodyWeight,
                                fontSize = bodyFontSize,
                                lineHeight = lineHeight,
                                color = textColor,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (isLast) {
                                StreamingCaret(accentColor)
                            }
                        }
                    }
                }
            }
        }

        is MarkdownBlock.NumberedList -> {
            val numColor = if (isLightTheme) Color(0xFF171717) else Color(0xFFF8FAFC)
            val revealedItems = remember(messageId, blockIndex) { mutableSetOf<Int>() }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                block.items.forEachIndexed { itemIdx, (numLabel, item) ->
                    key(itemIdx) {
                        val isLast = showCaret && itemIdx == block.items.lastIndex
                        val hasDevanagari = item.any { it in '\u0900'..'\u097F' }
                        val lineHeight = if (hasDevanagari) bodyDevanagariLineHeight else bodyLineHeight

                        val itemKey = "n_${blockIndex}_i_$itemIdx"
                        val alreadyRevealed = (revealState?.isCompleted(messageId, itemKey) == true) ||
                            revealedItems.contains(itemIdx)
                        val shouldAnimateItem = animateStreamingItems && !alreadyRevealed
                        val itemAnim = remember(messageId, blockIndex, itemIdx) {
                            androidx.compose.animation.core.Animatable(if (shouldAnimateItem) 0f else 1f)
                        }
                        LaunchedEffect(messageId, blockIndex, itemIdx, shouldAnimateItem) {
                            if (shouldAnimateItem) {
                                val delayMs = SparkBlockRevealPolicy.computeItemStaggerDelayMs(
                                    newlyArrivedOffset = itemIdx,
                                    staggerMs = com.example.ui.components.SparkChatMotion.LIST_ITEM_STAGGER_MS
                                )
                                if (delayMs > 0L) delay(delayMs)
                                itemAnim.animateTo(
                                    targetValue = 1f,
                                    animationSpec = tween(
                                        durationMillis = com.example.ui.components.SparkChatMotion.BLOCK_HEADING_REVEAL_MS,
                                        easing = com.example.ui.components.SparkChatMotion.EmphasizedDecelerate
                                    )
                                )
                                revealedItems.add(itemIdx)
                                revealState?.markCompleted(messageId, itemKey)
                            } else {
                                itemAnim.snapTo(1f)
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer {
                                    val p = itemAnim.value.coerceIn(0f, 1f)
                                    if (p < 0.999f) {
                                        alpha = p
                                        translationY = (1f - p) * 6.dp.toPx()
                                    }
                                }
                                .padding(start = 2.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(
                                text = numLabel,
                                fontFamily = activeFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = bodyFontSize,
                                lineHeight = lineHeight,
                                color = numColor,
                                modifier = Modifier
                                    .widthIn(min = 26.dp)
                                    .padding(end = 6.dp)
                            )
                            Text(
                                text = parseInlineMarkdown(item, textColor, isLightTheme, linkAccentColor),
                                fontFamily = activeFontFamily,
                                fontWeight = bodyWeight,
                                fontSize = bodyFontSize,
                                lineHeight = lineHeight,
                                color = textColor,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (isLast) {
                                StreamingCaret(accentColor)
                            }
                        }
                    }
                }
            }
        }

        is MarkdownBlock.Recommendation -> {
            val bulletDotColor = if (isLightTheme) Color(0xFF171717) else Color(0xFFE2E8F0)
            val hasTitleDevanagari = block.title.any { it in '\u0900'..'\u097F' }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp, bottom = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SectionHeadingMonochromeIcon(
                        category = HeadingCategory.RECOMMENDATION,
                        tint = primaryHeadingColor,
                        modifier = Modifier.padding(end = 8.dp)
                    )
                    Text(
                        text = parseInlineMarkdown(block.title, primaryHeadingColor, isLightTheme, linkAccentColor),
                        fontFamily = if (hasTitleDevanagari) NotoSansDevanagariFont else InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 19.sp,
                        lineHeight = if (hasTitleDevanagari) 28.sp else 25.sp,
                        letterSpacing = (-0.15).sp,
                        color = primaryHeadingColor
                    )
                }

                if (block.summary.isNotBlank()) {
                    val hasSummaryDevanagari = block.summary.any { it in '\u0900'..'\u097F' }
                    Text(
                        text = parseInlineMarkdown(block.summary, textColor, isLightTheme, linkAccentColor),
                        fontFamily = if (hasSummaryDevanagari) NotoSansDevanagariFont else InterFont,
                        fontWeight = FontWeight.Normal,
                        fontSize = bodyFontSize,
                        lineHeight = if (hasSummaryDevanagari) bodyDevanagariLineHeight else bodyLineHeight,
                        color = textColor
                    )
                }

                block.items.forEachIndexed { itemIdx, rawItem ->
                    val isLast = showCaret && itemIdx == block.items.lastIndex
                    val item = rawItem.trimStart()
                    val hasDevanagari = item.any { it in '\u0900'..'\u097F' }
                    val lineHeight = if (hasDevanagari) bodyDevanagariLineHeight else bodyLineHeight

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 6.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(top = 10.5.dp, end = 12.dp)
                                .size(5.5.dp)
                                .clip(CircleShape)
                                .background(bulletDotColor)
                        )
                        Text(
                            text = parseInlineMarkdown(item, textColor, isLightTheme, linkAccentColor),
                            fontFamily = if (hasDevanagari) NotoSansDevanagariFont else InterFont,
                            fontWeight = FontWeight.Normal,
                            fontSize = bodyFontSize,
                            lineHeight = lineHeight,
                            color = textColor,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (isLast) {
                            StreamingCaret(accentColor)
                        }
                    }
                }
            }
        }

        is MarkdownBlock.Comparison -> {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (block.title.isNotBlank()) {
                    val hasDevanagari = block.title.any { it in '\u0900'..'\u097F' }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SectionHeadingMonochromeIcon(
                            category = HeadingCategory.COMPARISON,
                            tint = primaryHeadingColor,
                            modifier = Modifier.padding(end = 8.dp)
                        )
                        Text(
                            text = parseInlineMarkdown(block.title, primaryHeadingColor, isLightTheme, linkAccentColor),
                            fontFamily = if (hasDevanagari) NotoSansDevanagariFont else InterFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 22.sp,
                            lineHeight = if (hasDevanagari) 32.sp else 28.5.sp,
                            letterSpacing = (-0.28).sp,
                            color = primaryHeadingColor
                        )
                    }
                }
                MarkdownTableCard(
                    headers = block.headers,
                    rows = block.rows,
                    isLightTheme = isLightTheme
                )
            }
        }

        is MarkdownBlock.ImageGallery -> {
            val context = LocalContext.current
            val borderColor = if (isLightTheme) Color(0xFFE5E5EA) else Color.White.copy(alpha = 0.12f)
            val validImages = remember(block.images) {
                block.images.filter { (_, url) ->
                    com.example.data.chat.output.SparkImageServiceClient.isAcceptableUrl(url)
                }.take(12)
            }
            val failedUrls = remember(validImages) { androidx.compose.runtime.mutableStateMapOf<String, Boolean>() }
            val visibleImages = validImages.filter { (_, url) -> failedUrls[url] != true }
            if (visibleImages.isEmpty()) {
                // Collapse cleanly: never leave empty grey boxes
            } else if (visibleImages.size == 1) {
                val (alt, url) = visibleImages.first()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .border(1.dp, borderColor, RoundedCornerShape(16.dp))
                ) {
                    coil.compose.SubcomposeAsyncImage(
                        model = coil.request.ImageRequest.Builder(context)
                            .data(url)
                            .crossfade(true)
                            .build(),
                        contentDescription = alt.ifBlank { "Image" },
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        onError = { failedUrls[url] = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(190.dp)
                            .clip(RoundedCornerShape(16.dp))
                    )
                    if (alt.isNotBlank()) {
                        Text(
                            text = alt,
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.5.sp,
                            color = if (isLightTheme) Color(0xFF171717) else Color(0xFFF8FAFC),
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                        )
                    }
                }
            } else if (visibleImages.size == 2) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    visibleImages.forEach { (alt, url) ->
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .border(1.dp, borderColor, RoundedCornerShape(14.dp))
                        ) {
                            coil.compose.SubcomposeAsyncImage(
                                model = coil.request.ImageRequest.Builder(context)
                                    .data(url)
                                    .crossfade(true)
                                    .build(),
                                contentDescription = alt.ifBlank { "Image" },
                                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                onError = { failedUrls[url] = true },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(132.dp)
                            )
                            if (alt.isNotBlank()) {
                                Text(
                                    text = alt,
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 12.sp,
                                    color = if (isLightTheme) Color(0xFF171717) else Color(0xFFF8FAFC),
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    visibleImages.forEach { (alt, url) ->
                        Column(
                            modifier = Modifier
                                .width(172.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .border(1.dp, borderColor, RoundedCornerShape(14.dp))
                        ) {
                            coil.compose.SubcomposeAsyncImage(
                                model = coil.request.ImageRequest.Builder(context)
                                    .data(url)
                                    .crossfade(true)
                                    .build(),
                                contentDescription = alt.ifBlank { "Image" },
                                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                onError = { failedUrls[url] = true },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(132.dp)
                                    .clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp))
                            )
                            if (alt.isNotBlank()) {
                                Text(
                                    text = alt,
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 12.5.sp,
                                    color = if (isLightTheme) Color(0xFF171717) else Color(0xFFF8FAFC),
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        is MarkdownBlock.Quote -> {
            val quoteTextColor = if (isLightTheme) Color(0xFF52525B) else textColor.copy(alpha = 0.85f)
            val quoteLineColor = if (isLightTheme) Color(0xFFD4D4D8) else Color(0xFF64748B)
            val quoteBgColor = if (isLightTheme) Color(0xFFF5F5F7) else Color.White.copy(alpha = 0.04f)
            val hasDevanagari = block.text.any { it in '\u0900'..'\u097F' }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(quoteBgColor)
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height(28.dp)
                        .clip(RoundedCornerShape(1.5.dp))
                        .background(quoteLineColor)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = parseInlineMarkdown(block.text, quoteTextColor, isLightTheme, linkAccentColor),
                    fontFamily = activeFontFamily,
                    fontStyle = if (sparkTypography.subtleObliqueAccents) FontStyle.Italic else FontStyle.Normal,
                    fontSize = (sparkTypography.aiResponseSizeSp - 0.5f).coerceAtLeast(13f).sp,
                    lineHeight = if (hasDevanagari) bodyDevanagariLineHeight else (sparkTypography.aiResponseSizeSp * 1.46f).sp,
                    color = quoteTextColor,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (showCaret) {
                    StreamingCaret(accentColor)
                }
            }
        }

        is MarkdownBlock.Divider -> {
            HorizontalDivider(
                thickness = 1.dp,
                color = if (isLightTheme) Color(0xFFE5E5EA) else Color.White.copy(alpha = 0.10f),
                modifier = Modifier.padding(vertical = 8.dp)
            )
        }

        is MarkdownBlock.Table -> {
            MarkdownTableCard(
                headers = block.headers,
                rows = block.rows,
                isLightTheme = isLightTheme
            )
            if (showCaret) {
                SparkThreeDotRgbCursor(modifier = Modifier.padding(top = 4.dp))
            }
        }

        is MarkdownBlock.CodeBlock -> {
            MarkdownCodeBlockCard(
                language = block.language,
                code = block.code,
                siblingCodeBlocks = allCodeBlocks,
                blockIndex = blockIndex,
                messageId = messageId,
                isStreaming = isStreaming && showCaret,
                isLightTheme = isLightTheme
            )
            if (showCaret) {
                SparkThreeDotRgbCursor(modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

@Composable
private fun StreamingCaret(color: Color = Color(0xFF171717)) {
    SparkThreeDotRgbCursor()
}

@Composable
private fun MarkdownTableCard(
    headers: List<String>,
    rows: List<List<String>>,
    isLightTheme: Boolean = false
) {
    val chatOutputV1 = com.example.util.UiPrefs.stateFlow.collectAsState().value.chatOutputV1Enabled
    if (chatOutputV1) {
        com.example.ui.screens.main.output.SparkTableBlockV1(
            headers = headers,
            rows = rows,
            isLightTheme = isLightTheme,
            modifier = Modifier.padding(vertical = 6.dp)
        )
        return
    }
    val headerColor = if (isLightTheme) Color(0xFF171717) else Color(0xFFF8FAFC)
    val cellColor = if (isLightTheme) Color(0xFF171717) else Color.White.copy(alpha = 0.92f)
    val linkAccentColor = com.example.ui.theme.LocalSparkAccent.current.linkColor(!isLightTheme)
    val tableBg = if (isLightTheme) Color(0xFFFFFFFF) else Color(0xFF0E0E11)
    val dividerColor = if (isLightTheme) Color(0xFFE5E5EA) else Color.White.copy(alpha = 0.12f)

    if (headers.size in 2..3) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp)
                .background(tableBg)
                .testTag("markdown_table_card")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                headers.forEachIndexed { colIdx, h ->
                    val weight = when {
                        headers.size == 3 && colIdx == 0 -> 0.95f
                        headers.size == 3 -> 1.025f
                        else -> 1f
                    }
                    Text(
                        text = parseInlineMarkdown(h.removeSurrounding("**"), headerColor, isLightTheme, linkAccentColor),
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.5.sp,
                        lineHeight = 20.sp,
                        color = headerColor,
                        textAlign = TextAlign.Start,
                        modifier = Modifier
                            .weight(weight)
                            .padding(end = if (colIdx < headers.lastIndex) 12.dp else 0.dp)
                    )
                }
            }
            HorizontalDivider(thickness = 1.dp, color = dividerColor)

            rows.forEachIndexed { rowIdx, row ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 11.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    headers.indices.forEach { colIdx ->
                        val cell = row.getOrNull(colIdx).orEmpty()
                        val weight = when {
                            headers.size == 3 && colIdx == 0 -> 0.95f
                            headers.size == 3 -> 1.025f
                            else -> 1f
                        }
                        Text(
                            text = parseInlineMarkdown(cell, cellColor, isLightTheme, linkAccentColor),
                            fontFamily = InterFont,
                            fontWeight = if (colIdx == 0 && headers.size >= 3) FontWeight.Medium else FontWeight.Normal,
                            fontSize = 14.5.sp,
                            lineHeight = 21.sp,
                            color = cellColor,
                            textAlign = TextAlign.Start,
                            modifier = Modifier
                                .weight(weight)
                                .padding(end = if (colIdx < headers.lastIndex) 12.dp else 0.dp)
                        )
                    }
                }
                HorizontalDivider(thickness = 1.dp, color = dividerColor)
            }
        }
        return
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .background(tableBg)
            .horizontalScroll(rememberScrollState())
            .testTag("markdown_table_card")
    ) {
        Column {
            if (headers.isNotEmpty()) {
                Row(
                    modifier = Modifier.padding(vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    headers.forEach { h ->
                        Text(
                            text = parseInlineMarkdown(h.removeSurrounding("**"), headerColor, isLightTheme, linkAccentColor),
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.5.sp,
                            lineHeight = 20.sp,
                            color = headerColor,
                            modifier = Modifier.widthIn(min = 104.dp)
                        )
                    }
                }
                HorizontalDivider(thickness = 1.dp, color = dividerColor)
            }

            rows.forEach { row ->
                Row(
                    modifier = Modifier.padding(vertical = 11.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    row.forEachIndexed { colIdx, cell ->
                        Text(
                            text = parseInlineMarkdown(cell, cellColor, isLightTheme, linkAccentColor),
                            fontFamily = InterFont,
                            fontWeight = if (colIdx == 0) FontWeight.Medium else FontWeight.Normal,
                            fontSize = 14.5.sp,
                            lineHeight = 21.sp,
                            color = cellColor,
                            modifier = Modifier.widthIn(min = 104.dp)
                        )
                    }
                }
                HorizontalDivider(thickness = 1.dp, color = dividerColor)
            }
        }
    }
}

@Composable
private fun MarkdownCodeBlockCard(
    language: String,
    code: String,
    siblingCodeBlocks: List<MarkdownBlock.CodeBlock> = emptyList(),
    blockIndex: Int,
    messageId: String = "",
    isStreaming: Boolean = false,
    isLightTheme: Boolean = false
) {
    val clipboardManager = LocalClipboardManager.current
    val haptic = LocalHapticFeedback.current
    var copied by remember { mutableStateOf(false) }
    var showPreviewModal by remember { mutableStateOf(false) }
    var showFullscreenViewer by remember { mutableStateOf(false) }

    val canPreview = remember(language, code) {
        isWebPreviewableLanguage(language, code)
    }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1200)
            copied = false
        }
    }

    val panelBg = if (isLightTheme) Color(0xFFF6F7F9) else Color(0xFF0E0E11)
    val headerBg = if (isLightTheme) Color(0xFFECEEF2) else Color(0xFF16161B)
    val labelColor = if (isLightTheme) Color(0xFF6B7280) else Color(0xFF9CA3AF)
    val codeTextColor = if (isLightTheme) Color(0xFF111216) else Color(0xFFECEFF4)
    val borderColor = if (isLightTheme) Color(0xFFE2E5EC) else Color(0xFF26262F)
    val buttonBg = if (isLightTheme) Color(0xFFFFFFFF) else Color(0xFF1F1F27)
    val buttonTextColor = if (isLightTheme) Color(0xFF111216) else Color(0xFFF3F4F6)
    val accentBlue = if (isLightTheme) Color(0xFF007AFF) else Color(0xFF5AC8FA)

    val trimmedCode = remember(code) { code.trimEnd() }
    val codeLines = remember(trimmedCode) { trimmedCode.lines() }
    val codeTypo = com.example.ui.theme.LocalSparkTypography.current
    val uiStore = com.example.ui.screens.main.output.LocalSparkRichBlockUiStateStore.current
    val stateKey = remember(messageId, blockIndex, language) {
        uiStore?.codeKey(messageId, blockIndex) ?: "${messageId}_code_$blockIndex"
    }

    var localFallbackState by remember(stateKey) {
        mutableStateOf(
            com.example.ui.screens.main.output.SparkCodeBlockUiState(
                fontSizeSp = codeTypo.codeSizeSp
            )
        )
    }
    val persistedState = uiStore?.getCodeState(stateKey) ?: localFallbackState
    fun updateCodeState(transform: (com.example.ui.screens.main.output.SparkCodeBlockUiState) -> com.example.ui.screens.main.output.SparkCodeBlockUiState) {
        if (uiStore != null) {
            uiStore.updateCodeState(stateKey) { cur ->
                val base = if (cur.fontSizeSp <= 0f) cur.copy(fontSizeSp = codeTypo.codeSizeSp) else cur
                transform(base)
            }
        } else {
            localFallbackState = transform(localFallbackState)
        }
    }

    val wrapLines = persistedState.wrapLines
    val expandedInline = persistedState.expandedInline
    val showLineNumbers = persistedState.showLineNumbers
    val activeFontSizeSp = if (persistedState.fontSizeSp > 0f) persistedState.fontSizeSp else codeTypo.codeSizeSp

    val context = LocalContext.current
    val chatTier = com.example.ui.screens.customize.CustomizeMotionManager.resolveChatTier(context)
    val collapsedPreviewLines = 10
    val isCollapsible = codeLines.size > collapsedPreviewLines + 3
    val isCollapsed = isCollapsible && !expandedInline
    val visibleLineCount = if (isCollapsed) collapsedPreviewLines else codeLines.size
    val displayedTrimmedCode = remember(trimmedCode, isCollapsed) {
        if (isCollapsed) {
            codeLines.take(collapsedPreviewLines).joinToString("\n")
        } else {
            trimmedCode
        }
    }

    var highlightedCode by remember(displayedTrimmedCode, isLightTheme) {
        mutableStateOf(
            SparkCodeHighlightCache.get(displayedTrimmedCode, isLightTheme)
                ?: AnnotatedString(displayedTrimmedCode)
        )
    }
    LaunchedEffect(displayedTrimmedCode, isLightTheme, isStreaming, codeTextColor) {
        highlightedCode = SparkCodeHighlightCache.highlightAsync(
            code = displayedTrimmedCode,
            baseColor = codeTextColor,
            isLightTheme = isLightTheme,
            isStreaming = isStreaming
        )
    }

    val copyMorphProgress by animateFloatAsState(
        targetValue = if (copied) 1f else 0f,
        animationSpec = com.example.ui.screens.customize.CustomizeMotionSpec.bouncyIconSpring(chatTier),
        label = "code_copy_check_morph"
    )
    val isolateHorizontalScroll = remember { createHorizontalScrollIsolationConnection() }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(panelBg)
            .border(1.dp, borderColor, RoundedCornerShape(14.dp))
            .testTag("markdown_code_block_$blockIndex")
    ) {
        // Header: language badge + line count + 48dp accessible controls (Copy, Wrap, Expand, Preview)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(headerBg)
                .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(buttonBg)
                        .border(0.75.dp, borderColor, RoundedCornerShape(6.dp))
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = language.ifBlank { "code" }.lowercase(),
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.5.sp,
                        color = buttonTextColor
                    )
                }
                Text(
                    text = "${codeLines.size} lines",
                    fontFamily = InterFont,
                    fontSize = 11.5.sp,
                    color = labelColor,
                    maxLines = 1
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                // Copy button (48dp touch target, morphing checkmark for 1.2s)
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            clipboardManager.setText(AnnotatedString(code))
                            copied = true
                        }
                        .testTag("code_copy_button_$blockIndex"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = LucideIcons.Copy,
                        contentDescription = "Copy code",
                        tint = buttonTextColor,
                        modifier = Modifier
                            .size(16.dp)
                            .graphicsLayer {
                                val p = (1f - copyMorphProgress).coerceIn(0f, 1f)
                                alpha = p
                                scaleX = 0.6f + 0.4f * p
                                scaleY = 0.6f + 0.4f * p
                            }
                    )
                    Icon(
                        imageVector = LucideIcons.Check,
                        contentDescription = "Copied code",
                        tint = accentBlue,
                        modifier = Modifier
                            .size(16.dp)
                            .graphicsLayer {
                                val p = copyMorphProgress.coerceIn(0f, 1.15f)
                                alpha = p.coerceIn(0f, 1f)
                                scaleX = 0.5f + 0.5f * p
                                scaleY = 0.5f + 0.5f * p
                            }
                    )
                }

                // Wrap toggle (48dp touch target, persisted in session store)
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            updateCodeState { it.copy(wrapLines = !it.wrapLines) }
                        }
                        .testTag("code_wrap_button_$blockIndex"),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (wrapLines) accentBlue.copy(alpha = 0.16f) else Color.Transparent)
                            .padding(horizontal = 6.dp, vertical = 5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.WrapText,
                            contentDescription = if (wrapLines) "Disable line wrap" else "Wrap lines",
                            tint = if (wrapLines) accentBlue else buttonTextColor,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }

                // Fullscreen Expand button (48dp touch target)
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            showFullscreenViewer = true
                        }
                        .testTag("code_expand_button_$blockIndex"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.OpenInFull,
                        contentDescription = "Open fullscreen code viewer",
                        tint = buttonTextColor,
                        modifier = Modifier.size(16.dp)
                    )
                }

                if (canPreview) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                showPreviewModal = true
                            }
                            .testTag("code_preview_button_$blockIndex"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = "Preview HTML code",
                            tint = accentBlue,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }
        }

        HorizontalDivider(thickness = 1.dp, color = borderColor)

        Box(modifier = Modifier.fillMaxWidth()) {
            val codeBodyModifier = Modifier
                .fillMaxWidth()
                .then(
                    if (wrapLines) {
                        Modifier
                    } else {
                        Modifier
                            .nestedScroll(isolateHorizontalScroll)
                            .horizontalScroll(rememberScrollState())
                    }
                )
                .padding(horizontal = 14.dp, vertical = 12.dp)

            Row(modifier = codeBodyModifier) {
                if (showLineNumbers) {
                    val lineNumsText = remember(visibleLineCount) {
                        (1..visibleLineCount).joinToString("\n")
                    }
                    Text(
                        text = lineNumsText,
                        fontFamily = codeTypo.codeFontFamily,
                        fontSize = activeFontSizeSp.sp,
                        lineHeight = (activeFontSizeSp * 1.48f).sp,
                        color = labelColor.copy(alpha = 0.65f),
                        textAlign = TextAlign.End,
                        modifier = Modifier.padding(end = 12.dp)
                    )
                }
                Text(
                    text = highlightedCode,
                    fontFamily = codeTypo.codeFontFamily,
                    fontSize = activeFontSizeSp.sp,
                    lineHeight = (activeFontSizeSp * 1.48f).sp,
                    color = codeTextColor,
                    softWrap = wrapLines
                )
            }

            if (isCollapsed) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(34.dp)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, panelBg.copy(alpha = 0.94f))
                            )
                        )
                )
            }
        }

        if (isCollapsible) {
            HorizontalDivider(thickness = 0.75.dp, color = borderColor)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .background(headerBg.copy(alpha = 0.75f))
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        updateCodeState { it.copy(expandedInline = !it.expandedInline) }
                    }
                    .padding(vertical = 12.dp)
                    .testTag("code_show_all_button_$blockIndex"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (isCollapsed) "Show all (${codeLines.size} lines)" else "Show fewer lines",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.5.sp,
                    color = accentBlue
                )
            }
        }
    }

    if (showFullscreenViewer) {
        SparkFullscreenCodeViewerDialog(
            language = language,
            code = code,
            isLightTheme = isLightTheme,
            uiState = persistedState.copy(fontSizeSp = activeFontSizeSp),
            onUpdateUiState = ::updateCodeState,
            onDismiss = { showFullscreenViewer = false }
        )
    }

    if (showPreviewModal && canPreview) {
        SparkWebCodePreviewDialog(
            language = language,
            code = code,
            siblingCodeBlocks = siblingCodeBlocks,
            isLightTheme = isLightTheme,
            onDismiss = { showPreviewModal = false }
        )
    }
}

/**
 * Builds an isolated HTML document for previewing HTML, CSS, or JavaScript code blocks inside the sandboxed WebView.
 * Supports standalone HTML, HTML with embedded/companion CSS & JS, standalone CSS, and standalone JS with console/DOM output.
 */
internal fun buildSandboxedPreviewHtml(
    language: String,
    code: String,
    siblingCodeBlocks: List<MarkdownBlock.CodeBlock>
): String {
    val normLang = language.trim().lowercase()
    val siblingCss = siblingCodeBlocks
        .filter { it.language.trim().equals("css", ignoreCase = true) && it.code != code }
        .joinToString("\n") { it.code }
    val siblingJs = siblingCodeBlocks
        .filter {
            val l = it.language.trim().lowercase()
            (l == "javascript" || l == "js") && it.code != code
        }
        .joinToString("\n") { it.code }
    val siblingHtml = siblingCodeBlocks
        .firstOrNull {
            val l = it.language.trim().lowercase()
            (l == "html" || l == "htm") && it.code != code
        }?.code

    val errorTrapScript = """
        <script>
        window.addEventListener('error', function(e) {
            var errBox = document.getElementById('__spark_preview_error');
            if (!errBox) {
                errBox = document.createElement('div');
                errBox.id = '__spark_preview_error';
                errBox.style.cssText = 'margin:12px 0;padding:10px 12px;border-radius:8px;background:#FEF2F2;border:1px solid #FECACA;color:#DC2626;font-family:monospace;font-size:12px;white-space:pre-wrap;';
                document.body.appendChild(errBox);
            }
            errBox.textContent = 'Preview Error: ' + (e.message || 'Unknown error');
        });
        </script>
    """.trimIndent()

    return when {
        normLang == "html" || normLang == "htm" || normLang == "svg" || (normLang.isEmpty() && code.contains("<", ignoreCase = true)) -> {
            var html = code
            if (!html.contains("<html", ignoreCase = true)) {
                html = """
                    <!DOCTYPE html>
                    <html>
                    <head>
                        <meta charset="utf-8">
                        <meta name="viewport" content="width=device-width, initial-scale=1.0">
                        <style>
                            body { font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif; margin: 16px; color: #111114; background: #FFFFFF; }
                            $siblingCss
                        </style>
                        $errorTrapScript
                    </head>
                    <body>
                        $html
                        ${if (siblingJs.isNotBlank()) "<script>\n$siblingJs\n</script>" else ""}
                    </body>
                    </html>
                """.trimIndent()
            } else {
                if (siblingCss.isNotBlank() && !html.contains(siblingCss.take(32))) {
                    html = if (html.contains("</head>", ignoreCase = true)) {
                        html.replaceFirst(Regex("</head>", RegexOption.IGNORE_CASE), "<style>\n$siblingCss\n</style>\n$errorTrapScript\n</head>")
                    } else {
                        "<style>\n$siblingCss\n</style>\n$errorTrapScript\n$html"
                    }
                } else {
                    html = "$errorTrapScript\n$html"
                }
                if (siblingJs.isNotBlank() && !html.contains(siblingJs.take(32))) {
                    html = if (html.contains("</body>", ignoreCase = true)) {
                        html.replaceFirst(Regex("</body>", RegexOption.IGNORE_CASE), "<script>\n$siblingJs\n</script>\n</body>")
                    } else {
                        "$html\n<script>\n$siblingJs\n</script>"
                    }
                }
            }
            html
        }

        normLang == "css" -> {
            val bodyMarkup = siblingHtml ?: """
                <div class="preview-container card box container">
                    <h1>CSS Preview</h1>
                    <p>This preview renders your stylesheet on common HTML elements.</p>
                    <button>Sample Button</button>
                </div>
            """.trimIndent()
            """
                <!DOCTYPE html>
                <html>
                <head>
                    <meta charset="utf-8">
                    <meta name="viewport" content="width=device-width, initial-scale=1.0">
                    <style>
                        body { font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif; margin: 16px; color: #111114; background: #FFFFFF; }
                        $code
                    </style>
                    $errorTrapScript
                </head>
                <body>
                    $bodyMarkup
                    ${if (siblingJs.isNotBlank()) "<script>\n$siblingJs\n</script>" else ""}
                </body>
                </html>
            """.trimIndent()
        }

        normLang == "javascript" || normLang == "js" -> {
            if (siblingHtml != null) {
                buildSandboxedPreviewHtml("html", siblingHtml, siblingCodeBlocks)
            } else {
                """
                    <!DOCTYPE html>
                    <html>
                    <head>
                        <meta charset="utf-8">
                        <meta name="viewport" content="width=device-width, initial-scale=1.0">
                        <style>
                            body { font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif; margin: 16px; color: #111114; background: #FFFFFF; }
                            #__spark_console { margin-top: 12px; padding: 12px; border-radius: 10px; background: #F8F8FA; border: 1px solid #E8E8ED; font-family: monospace; font-size: 12.5px; line-height: 1.5; white-space: pre-wrap; color: #111114; }
                            #__spark_console:empty { display: none; }
                            .log-line { padding: 2px 0; border-bottom: 1px solid #F3F3F6; }
                            .log-error { color: #DC2626; }
                            $siblingCss
                        </style>
                        $errorTrapScript
                    </head>
                    <body>
                        <div id="app"></div>
                        <div id="root"></div>
                        <div id="__spark_console"></div>
                        <script>
                        (function() {
                            var out = document.getElementById('__spark_console');
                            function writeLine(prefix, args, isErr) {
                                var line = document.createElement('div');
                                line.className = isErr ? 'log-line log-error' : 'log-line';
                                var text = Array.prototype.slice.call(args).map(function(a) {
                                    try { return typeof a === 'object' ? JSON.stringify(a, null, 2) : String(a); }
                                    catch(e) { return String(a); }
                                }).join(' ');
                                line.textContent = (prefix ? prefix + ': ' : '') + text;
                                out.appendChild(line);
                            }
                            console.log = function() { writeLine('', arguments, false); };
                            console.info = function() { writeLine('info', arguments, false); };
                            console.warn = function() { writeLine('warn', arguments, false); };
                            console.error = function() { writeLine('error', arguments, true); };
                        })();
                        </script>
                        <script>
                        $code
                        </script>
                    </body>
                    </html>
                """.trimIndent()
            }
        }

        else -> code
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun SparkWebCodePreviewDialog(
    language: String,
    code: String,
    siblingCodeBlocks: List<MarkdownBlock.CodeBlock>,
    isLightTheme: Boolean,
    onDismiss: () -> Unit
) {
    val clipboardManager = LocalClipboardManager.current
    val haptic = LocalHapticFeedback.current
    var refreshKey by remember { mutableIntStateOf(0) }
    var copied by remember { mutableStateOf(false) }
    val consoleErrors = remember { mutableStateListOf<String>() }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1800)
            copied = false
        }
    }

    val previewTitle = remember(language) {
        when (language.trim().lowercase()) {
            "html", "htm" -> "HTML Preview"
            "css" -> "CSS Preview"
            "javascript", "js" -> "JavaScript Preview"
            "svg" -> "SVG Preview"
            else -> "Web Preview"
        }
    }

    val htmlPayload = remember(language, code, siblingCodeBlocks, refreshKey) {
        buildSandboxedPreviewHtml(language, code, siblingCodeBlocks)
    }

    val bgPrimary = if (isLightTheme) Color(0xFFFFFFFF) else Color(0xFF11131A)
    val bgSecondary = if (isLightTheme) Color(0xFFF8F8FA) else Color(0xFF181C26)
    val textPrimary = if (isLightTheme) Color(0xFF111114) else Color(0xFFF8FAFC)
    val textSecondary = if (isLightTheme) Color(0xFF777780) else Color(0xFF94A3B8)
    val borderColor = if (isLightTheme) Color(0xFFE8E8ED) else Color.White.copy(alpha = 0.12f)
    val subtleSurface = if (isLightTheme) Color(0xFFF3F3F6) else Color(0xFF222836)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 12.dp)
                .testTag("web_code_preview_dialog"),
            shape = RoundedCornerShape(22.dp),
            color = bgPrimary,
            border = androidx.compose.foundation.BorderStroke(1.dp, borderColor),
            shadowElevation = 12.dp
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(bgPrimary)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = previewTitle,
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.5.sp,
                            color = textPrimary
                        )
                        Text(
                            text = "Sandboxed WebView preview",
                            fontFamily = InterFont,
                            fontSize = 11.5.sp,
                            color = textSecondary
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Refresh button
                        Box(
                            modifier = Modifier
                                .height(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(subtleSurface)
                                .border(1.dp, borderColor, RoundedCornerShape(10.dp))
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    consoleErrors.clear()
                                    refreshKey++
                                }
                                .padding(horizontal = 10.dp)
                                .testTag("preview_refresh_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = "Refresh preview",
                                    tint = textPrimary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Refresh",
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 12.sp,
                                    color = textPrimary
                                )
                            }
                        }

                        // Copy button
                        Box(
                            modifier = Modifier
                                .height(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(subtleSurface)
                                .border(1.dp, borderColor, RoundedCornerShape(10.dp))
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    clipboardManager.setText(AnnotatedString(code))
                                    copied = true
                                }
                                .padding(horizontal = 10.dp)
                                .testTag("preview_copy_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (copied) "Copied" else "Copy",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = 12.sp,
                                color = if (copied) Color(0xFF16A34A) else textPrimary
                            )
                        }

                        // Close / Return to conversation button
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(subtleSurface)
                                .border(1.dp, borderColor, CircleShape)
                                .clickable(onClick = onDismiss)
                                .testTag("preview_close_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Back to conversation",
                                tint = textPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                HorizontalDivider(thickness = 1.dp, color = borderColor)

                // Graceful error banner if any runtime/rendering error occurred
                AnimatedVisibility(visible = consoleErrors.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFFFEF2F2))
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = consoleErrors.lastOrNull().orEmpty(),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.5.sp,
                            color = Color(0xFFDC2626),
                            maxLines = 3
                        )
                    }
                }

                // Isolated Sandboxed WebView
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(bgSecondary)
                        .padding(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White)
                            .border(1.dp, borderColor, RoundedCornerShape(14.dp))
                    ) {
                        key(refreshKey) {
                            AndroidView(
                                factory = { ctx ->
                                    WebView(ctx).apply {
                                        // Strict sandbox configuration: no file/content/storage/bridge access
                                        settings.javaScriptEnabled = true
                                        settings.allowFileAccess = false
                                        settings.allowContentAccess = false
                                        @Suppress("DEPRECATION")
                                        settings.allowFileAccessFromFileURLs = false
                                        @Suppress("DEPRECATION")
                                        settings.allowUniversalAccessFromFileURLs = false
                                        settings.domStorageEnabled = false
                                        @Suppress("DEPRECATION")
                                        settings.databaseEnabled = false
                                        @Suppress("DEPRECATION")
                                        settings.saveFormData = false
                                        settings.setSupportMultipleWindows(false)
                                        settings.loadWithOverviewMode = true
                                        settings.useWideViewPort = true

                                        removeJavascriptInterface("searchBoxJavaBridge_")
                                        removeJavascriptInterface("accessibility")
                                        removeJavascriptInterface("accessibilityTraversal")

                                        webChromeClient = object : WebChromeClient() {
                                            override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                                                if (consoleMessage?.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                                                    val msg = consoleMessage.message().orEmpty()
                                                    if (msg.isNotBlank() && !consoleErrors.contains(msg)) {
                                                        consoleErrors.add("Line ${consoleMessage.lineNumber()}: $msg")
                                                    }
                                                }
                                                return true
                                            }
                                        }

                                        webViewClient = object : WebViewClient() {
                                            override fun shouldOverrideUrlLoading(
                                                view: WebView?,
                                                request: WebResourceRequest?
                                            ): Boolean {
                                                // Block all external navigation from sandboxed preview
                                                return true
                                            }

                                            override fun onReceivedError(
                                                view: WebView?,
                                                request: WebResourceRequest?,
                                                error: WebResourceError?
                                            ) {
                                                if (request?.isForMainFrame == true) {
                                                    val desc = error?.description?.toString().orEmpty()
                                                    if (desc.isNotBlank()) {
                                                        consoleErrors.add("Render error: $desc")
                                                    }
                                                }
                                            }
                                        }

                                        loadDataWithBaseURL(
                                            "about:blank",
                                            htmlPayload,
                                            "text/html",
                                            "utf-8",
                                            null
                                        )
                                    }
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
            }
        }
    }
}


/**
 * PART C: Animated Emoji Sticker (96dp, pop-in).
 * Types: happy, celebrate, thinking, love, wow, ok.
 */
@Composable
fun SparkAnimatedSticker(
    stickerKey: String,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "sticker_bobbing")
    val bobOffset by infiniteTransition.animateFloat(
        initialValue = -3f,
        targetValue = 3f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "sticker_bob"
    )
    val glowPulse by infiniteTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.85f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "sticker_glow"
    )

    var appeared by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        appeared = true
    }

    val popScale by animateFloatAsState(
        targetValue = if (appeared) 1f else 0.2f,
        animationSpec = spring(
            dampingRatio = 0.52f, // spring pop-in with pleasant overshoot
            stiffness = Spring.StiffnessMedium
        ),
        label = "sticker_pop_scale"
    )

    val (emoji, accentColor, auraColor) = when (stickerKey.lowercase()) {
        "celebrate" -> Triple("🥳", Color(0xFFF59E0B), Color(0x3DFBBF24))
        "thinking" -> Triple("🤔", Color(0xFF38BDF8), Color(0x3D38BDF8))
        "love" -> Triple("❤️", Color(0xFFF43F5E), Color(0x3DF43F5E))
        "wow" -> Triple("🤩", Color(0xFF8B5CF6), Color(0x3D8B5CF6))
        "ok" -> Triple("👍", Color(0xFF10B981), Color(0x3D10B981))
        else -> Triple("😊", Color(0xFF38BDF8), Color(0x3D38BDF8)) // happy default
    }

    Box(
        modifier = modifier
            .size(96.dp)
            .graphicsLayer {
                scaleX = popScale
                scaleY = popScale
                translationY = bobOffset
            }
            .testTag("spark_sticker_$stickerKey"),
        contentAlignment = Alignment.Center
    ) {
        // Soft aura glow
        Canvas(modifier = Modifier.size(92.dp)) {
            val center = Offset(size.width / 2f, size.height / 2f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        auraColor.copy(alpha = glowPulse * 0.7f),
                        auraColor.copy(alpha = 0.1f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = size.width * 0.48f
                ),
                radius = size.width * 0.48f,
                center = center
            )
        }

        Text(
            text = emoji,
            fontSize = 58.sp,
            textAlign = TextAlign.Center
        )
    }
}

private val IMAGE_LINE_REGEX = Regex("^!\\[([^\\]]*)\\]\\((https?://[^)\\s]+)\\)$")

private fun parseStandaloneSectionHeading(trimmed: String, nextLine: String?): Pair<Int, String>? {
    val unbolded = trimmed
        .removePrefix("**")
        .removeSuffix("**")
        .trim()
    if (unbolded.length !in 3..72) return null
    // Must not end with sentence punctuation (., !, ?)
    if (unbolded.endsWith(".") || unbolded.endsWith("!") || unbolded.endsWith("?")) return null

    val category = detectHeadingCategory(unbolded)
    val isFullyBoldedLine = trimmed.startsWith("**") && trimmed.endsWith("**") && trimmed.indexOf("**", 2) == trimmed.length - 2
    val nextTrimmed = nextLine?.trim().orEmpty()
    val followedByListOrTable = nextTrimmed.startsWith("- ") ||
        nextTrimmed.startsWith("* ") ||
        nextTrimmed.startsWith("• ") ||
        nextTrimmed.startsWith("|") ||
        Regex("^\\d+\\.\\s+").containsMatchIn(nextTrimmed)

    if (category != HeadingCategory.NONE && (isFullyBoldedLine || unbolded.endsWith(":") || followedByListOrTable)) {
        val level = when (category) {
            HeadingCategory.COMPARISON, HeadingCategory.CAPABILITIES -> 2
            else -> 3
        }
        return level to unbolded
    }
    return null
}

internal fun parseMarkdownBlocks(markdown: String): List<MarkdownBlock> {
    if (markdown.isBlank()) return emptyList()
    val lines = markdown.replace("\r\n", "\n").lines()
    val blocks = mutableListOf<MarkdownBlock>()

    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        val trimmed = line.trim()

        // 1. Fenced code block ```
        if (trimmed.startsWith("```")) {
            val lang = trimmed.removePrefix("```").trim()
            val codeBuilder = StringBuilder()
            i++
            while (i < lines.size && !lines[i].trim().startsWith("```")) {
                if (codeBuilder.isNotEmpty()) codeBuilder.append('\n')
                codeBuilder.append(lines[i])
                i++
            }
            if (i < lines.size && lines[i].trim().startsWith("```")) {
                i++
            }
            blocks.add(MarkdownBlock.CodeBlock(language = lang, code = codeBuilder.toString()))
            continue
        }

        // 2. Empty lines & explicit horizontal dividers (---, ***, ___)
        val hrRegex = Regex("^([-*_])\\s*\\1\\s*\\1[-*_\\s]*$")
        if (trimmed.isEmpty()) {
            i++
            continue
        }
        if (hrRegex.matches(trimmed)) {
            // The next paragraph already supplies vertical spacing between sections.
            i++
            continue
        }

        // 2b. Standalone Markdown Image(s) ![alt](url) -> ImageGallery block
        val imgMatch = IMAGE_LINE_REGEX.find(trimmed)
        if (imgMatch != null) {
            val images = mutableListOf<Pair<String, String>>()
            while (i < lines.size) {
                val t = lines[i].trim()
                if (t.isEmpty()) {
                    i++
                    continue
                }
                val m = IMAGE_LINE_REGEX.find(t)
                if (m != null) {
                    images.add(m.groupValues[1].trim() to m.groupValues[2].trim())
                    i++
                } else {
                    break
                }
            }
            if (images.isNotEmpty()) {
                blocks.add(MarkdownBlock.ImageGallery(images))
                continue
            }
        }

        // 3. Table (| col1 | col2 |)
        if (trimmed.startsWith("|") && trimmed.endsWith("|") && i + 1 < lines.size && lines[i + 1].trim().contains("---")) {
            val headers = trimmed.split("|")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            i += 2 // skip header and divider
            val rows = mutableListOf<List<String>>()
            while (i < lines.size && lines[i].trim().startsWith("|") && lines[i].trim().endsWith("|")) {
                val rowCells = lines[i].trim().split("|")
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                if (rowCells.isNotEmpty()) rows.add(rowCells)
                i++
            }
            blocks.add(MarkdownBlock.Table(headers = headers, rows = rows))
            continue
        }

        // 4. Blockquotes (> ...)
        if (trimmed.startsWith(">")) {
            val quoteBuilder = StringBuilder(trimmed.removePrefix(">").trim())
            i++
            while (i < lines.size && lines[i].trim().startsWith(">")) {
                quoteBuilder.append(' ').append(lines[i].trim().removePrefix(">").trim())
                i++
            }
            blocks.add(MarkdownBlock.Quote(quoteBuilder.toString()))
            continue
        }

        // 5. Explicit Headings (#, ##, ###, ####) or Implicit Standalone Section Headings
        val headingMatch = Regex("^(#{1,4})\\s+(.*)$").find(trimmed)
        val implicitHeading = if (headingMatch == null) {
            val nextNonBlank = ((i + 1) until lines.size).firstOrNull { lines[it].isNotBlank() }?.let { lines[it] }
            val numberTitle = Regex("""^\d{1,2}\.\s+(.{3,68})$""").matchEntire(trimmed)?.groupValues?.get(1)
            val isolated = (i == 0 || lines[i - 1].isBlank()) &&
                lines.getOrNull(i + 1)?.isBlank() == true && nextNonBlank != null
            val titleWords = numberTitle.orEmpty().split(' ')
            if (isolated && numberTitle != null && titleWords.size in 2..8 &&
                titleWords.count { it.firstOrNull()?.isUpperCase() == true } >= 2 &&
                numberTitle.last().isLetterOrDigit() &&
                !Regex("""^\d+\.\s""").containsMatchIn(nextNonBlank.orEmpty().trim())) {
                3 to trimmed
            } else parseStandaloneSectionHeading(trimmed, nextNonBlank)
        } else null

        if (headingMatch != null || implicitHeading != null) {
            val level = headingMatch?.groupValues?.get(1)?.length ?: implicitHeading!!.first
            val headingText = headingMatch?.groupValues?.get(2)?.trim()?.removeSurrounding("**")
                ?: implicitHeading!!.second
            val category = detectHeadingCategory(headingText)
            i++

            // If this is a Recommendation heading followed by bullets, group into a Recommendation block
            if (category == HeadingCategory.RECOMMENDATION) {
                var peek = i
                while (peek < lines.size && lines[peek].trim().isEmpty()) peek++
                if (peek < lines.size) {
                    val peekTrim = lines[peek].trim()
                    if (peekTrim.startsWith("- ") || peekTrim.startsWith("* ") || peekTrim.startsWith("• ")) {
                        i = peek
                        val recItems = mutableListOf<String>()
                        while (i < lines.size) {
                            val t = lines[i].trim()
                            if (t.startsWith("- ") || t.startsWith("* ") || t.startsWith("• ")) {
                                recItems.add(t.substring(2).trim())
                                i++
                            } else {
                                break
                            }
                        }
                        blocks.add(
                            MarkdownBlock.Recommendation(
                                title = headingText,
                                items = recItems
                            )
                        )
                        continue
                    }
                }
            }

            blocks.add(MarkdownBlock.Heading(level = level, text = headingText, category = category))
            continue
        }

        // 6. Bullet lists (-, *, •)
        if (trimmed.startsWith("- ") || trimmed.startsWith("* ") || trimmed.startsWith("• ")) {
            val items = mutableListOf<String>()
            while (i < lines.size) {
                val rawLine = lines[i]
                val t = rawLine.trim()
                if (t.startsWith("- ") || t.startsWith("* ") || t.startsWith("• ")) {
                    val indentPrefix = if (rawLine.startsWith("  ") || rawLine.startsWith("\t")) "  " else ""
                    items.add(indentPrefix + t.substring(2).trim())
                    i++
                } else {
                    break
                }
            }
            blocks.add(MarkdownBlock.BulletList(items))
            continue
        }

        // 7. Numbered lists (1. , 2. , etc.)
        val numRegex = Regex("^(\\d+\\.)\\s+(.*)$")
        if (numRegex.matches(trimmed)) {
            val items = mutableListOf<Pair<String, String>>()
            while (i < lines.size) {
                val m = numRegex.find(lines[i].trim())
                if (m != null) {
                    items.add(m.groupValues[1] to m.groupValues[2].trim())
                    i++
                } else {
                    break
                }
            }
            blocks.add(MarkdownBlock.NumberedList(items))
            continue
        }

        // 8. Standard paragraph
        val paraBuilder = StringBuilder(trimmed)
        i++
        while (i < lines.size) {
            val nextTrimmed = lines[i].trim()
            val nextNext = ((i + 1) until lines.size).firstOrNull { lines[it].isNotBlank() }?.let { lines[it] }
            if (nextTrimmed.isEmpty() ||
                hrRegex.matches(nextTrimmed) ||
                IMAGE_LINE_REGEX.matches(nextTrimmed) ||
                nextTrimmed.startsWith("```") ||
                nextTrimmed.startsWith("#") ||
                nextTrimmed.startsWith(">") ||
                nextTrimmed.startsWith("- ") ||
                nextTrimmed.startsWith("* ") ||
                nextTrimmed.startsWith("• ") ||
                nextTrimmed.startsWith("|") ||
                numRegex.matches(nextTrimmed) ||
                parseStandaloneSectionHeading(nextTrimmed, nextNext) != null
            ) {
                break
            }
            paraBuilder.append('\n').append(nextTrimmed)
            i++
        }
        blocks.add(MarkdownBlock.Paragraph(paraBuilder.toString()))
    }

    return blocks
}

private fun formatMathExpressions(input: String): String {
    if (!input.contains('$') && !input.contains('\\')) return input
    var s = input
    // Strip display and inline math delimiters ($...$ / $$...$$) while preserving inner content
    s = s.replace(Regex("\\$\\$([^$]+)\\$\\$")) { it.groupValues[1].trim() }
    s = s.replace(Regex("(?<!\\$)\\$([^$\\n]+)\\$(?!\\$)")) { it.groupValues[1].trim() }
    // Common LaTeX math symbols
    s = s.replace("\\times", "×")
        .replace("\\div", "÷")
        .replace("\\pm", "±")
        .replace("\\approx", "≈")
        .replace("\\neq", "≠")
        .replace("\\leq", "≤")
        .replace("\\geq", "≥")
        .replace("\\infty", "∞")
        .replace("\\pi", "π")
        .replace("\\alpha", "α")
        .replace("\\beta", "β")
        .replace("\\theta", "θ")
        .replace("\\Delta", "Δ")
        .replace("\\rightarrow", "→")
        .replace("\\Rightarrow", "⇒")
        .replace(Regex("\\\\sqrt\\{([^}]+)\\}")) { "√(${it.groupValues[1]})" }
        .replace(Regex("\\\\frac\\{([^}]+)\\}\\{([^}]+)\\}")) { "(${it.groupValues[1]})/(${it.groupValues[2]})" }
    return s
}

@Composable
private fun parseInlineMarkdown(
    rawText: String,
    defaultColor: Color,
    isLightTheme: Boolean,
    linkColorOverride: Color
): AnnotatedString = bindCitations(
    parseInlineSpans(rawText, defaultColor, isLightTheme, linkColorOverride),
    isLightTheme
)

internal fun parseInlineSpans(
    rawText: String,
    defaultColor: Color,
    isLightTheme: Boolean = false,
    linkColorOverride: Color = if (isLightTheme) Color(0xFF171717) else Color.White
): AnnotatedString {
    // Prevent entire paragraphs (>90 chars) from being wrapped in outer **...** bold
    val unbolded = if (
        rawText.length > 90 &&
        rawText.startsWith("**") &&
        rawText.endsWith("**") &&
        rawText.indexOf("**", 2) == rawText.length - 2
    ) {
        rawText.substring(2, rawText.length - 2)
    } else {
        rawText
    }
    val text = formatMathExpressions(unbolded)

    val cacheKey = "${isLightTheme}_${defaultColor.value}_${linkColorOverride.value}_$text"
    inlineAnnotatedCache.get(cacheKey)?.let { return it }

    // Unified Design System Tokens (#F5F5F7 subtle surface for inline code, #252525 soft charcoal primary text)
    val inlineCodeBg = if (isLightTheme) Color(0xFFF4F3F0) else Color(0xFF1C1C20)
    val inlineCodeFg = if (isLightTheme) Color(0xFF252525) else Color(0xFFF2F4F8)
    val boldColor = if (isLightTheme) Color(0xFF1E1E22) else Color.White

    val built = buildAnnotatedString {
        var idx = 0
        val len = text.length
        while (idx < len) {
            when {
                // Inline backtick code `...`
                text.startsWith("`", idx) -> {
                    val end = text.indexOf('`', idx + 1)
                    if (end != -1) {
                        val snippet = text.substring(idx + 1, end)
                        if (isRealCodeSnippet(snippet)) {
                            withStyle(
                                SpanStyle(
                                    fontFamily = FontFamily.Monospace,
                                    background = inlineCodeBg,
                                    color = inlineCodeFg,
                                    fontSize = 13.5.sp
                                )
                            ) {
                                append(" $snippet ")
                            }
                        } else {
                            withStyle(SpanStyle(color = defaultColor)) {
                                append(snippet)
                            }
                        }
                        idx = end + 1
                    } else {
                        append('`')
                        idx++
                    }
                }
                // Bold **...**
                text.startsWith("**", idx) -> {
                    val end = text.indexOf("**", idx + 2)
                    if (end != -1) {
                        withStyle(
                            SpanStyle(
                                fontWeight = FontWeight.SemiBold,
                                color = boldColor
                            )
                        ) {
                            append(text.substring(idx + 2, end))
                        }
                        idx = end + 2
                    } else {
                        append("**")
                        idx += 2
                    }
                }
                // Italic *...*
                text.startsWith("*", idx) -> {
                    val end = text.indexOf('*', idx + 1)
                    if (end != -1 && end > idx + 1) {
                        withStyle(
                            SpanStyle(
                                fontStyle = FontStyle.Italic,
                                color = defaultColor
                            )
                        ) {
                            append(text.substring(idx + 1, end))
                        }
                        idx = end + 1
                    } else {
                        append('*')
                        idx++
                    }
                }
                // Markdown link [label](url)
                text[idx] == '[' -> {
                    val closeBracket = text.indexOf(']', idx + 1)
                    if (closeBracket != -1 && closeBracket + 1 < len && text[closeBracket + 1] == '(') {
                        val closeParen = text.indexOf(')', closeBracket + 2)
                        if (closeParen != -1) {
                            val linkLabel = text.substring(idx + 1, closeBracket)
                            withStyle(
                                SpanStyle(
                                    color = linkColorOverride,
                                    fontWeight = FontWeight.SemiBold,
                                    textDecoration = TextDecoration.Underline
                                )
                            ) {
                                append(linkLabel)
                            }
                            idx = closeParen + 1
                            continue
                        }
                    }
                    // Inline citation [1], [2], etc.
                    val citationContent = if (closeBracket != -1 && closeBracket - idx <= 5) {
                        text.substring(idx + 1, closeBracket)
                    } else null
                    if (citationContent != null && citationContent.isNotEmpty() && citationContent.all { it.isDigit() }) {
                        withStyle(
                            SpanStyle(
                                color = if (isLightTheme) Color(0xFF777777) else Color(0xFF94A3B8),
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.5.sp
                            )
                        ) {
                            val begin = length
                            append("[$citationContent]")
                            addStringAnnotation(NUMBERED_SOURCE, citationContent, begin, length)
                        }
                        idx = closeBracket + 1
                    } else {
                        append(text[idx])
                        idx++
                    }
                }
                else -> {
                    append(text[idx])
                    idx++
                }
            }
        }
    }
    inlineAnnotatedCache.put(cacheKey, built)
    return built
}
