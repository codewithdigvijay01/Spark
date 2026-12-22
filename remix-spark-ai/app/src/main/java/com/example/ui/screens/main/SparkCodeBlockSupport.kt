package com.example.ui.screens.main

import android.content.Intent
import android.util.LruCache
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.FormatListNumbered
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.TextDecrease
import androidx.compose.material.icons.outlined.TextIncrease
import androidx.compose.material.icons.outlined.WrapText
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.screens.main.output.SparkCodeBlockUiState
import com.example.ui.theme.InterFont
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Bounded LRU cache for syntax-highlighted code blocks (max 64 entries).
 * Highlighting executes on [Dispatchers.Default] and caches completed-line prefixes
 * during streaming so scrolling and streaming never choke the main thread.
 */
object SparkCodeHighlightCache {
    private const val MAX_ENTRIES = 64
    private val cache = object : LruCache<String, AnnotatedString>(MAX_ENTRIES) {}

    fun buildKey(code: String, isLightTheme: Boolean): String =
        "${if (isLightTheme) 'L' else 'D'}_${code.length}_${code.hashCode()}"

    fun get(code: String, isLightTheme: Boolean): AnnotatedString? =
        cache.get(buildKey(code, isLightTheme))

    fun put(code: String, isLightTheme: Boolean, value: AnnotatedString) {
        if (code.isNotEmpty()) {
            cache.put(buildKey(code, isLightTheme), value)
        }
    }

    fun size(): Int = cache.size()

    fun clear() {
        cache.evictAll()
    }

    suspend fun highlightAsync(
        code: String,
        baseColor: Color,
        isLightTheme: Boolean,
        isStreaming: Boolean = false
    ): AnnotatedString {
        if (code.isEmpty()) return AnnotatedString("")
        get(code, isLightTheme)?.let { return it }

        return withContext(Dispatchers.Default) {
            if (isStreaming) {
                val lastNewline = code.lastIndexOf('\n')
                if (lastNewline > 0) {
                    val completedPrefix = code.substring(0, lastNewline)
                    val trailingPartial = code.substring(lastNewline)
                    val prefixAnnotated = get(completedPrefix, isLightTheme)
                        ?: highlightSyntaxPure(completedPrefix, baseColor, isLightTheme).also {
                            put(completedPrefix, isLightTheme, it)
                        }
                    return@withContext buildAnnotatedString {
                        append(prefixAnnotated)
                        withStyle(SpanStyle(color = baseColor)) {
                            append(trailingPartial)
                        }
                    }
                }
            }
            highlightSyntaxPure(code, baseColor, isLightTheme).also {
                put(code, isLightTheme, it)
            }
        }
    }
}

private val sparkCodeKeywords = setOf(
    "fun", "val", "var", "class", "interface", "object", "return", "if", "else", "when", "for", "while",
    "import", "package", "private", "public", "internal", "protected", "override", "suspend", "data",
    "sealed", "enum", "companion", "const", "true", "false", "null", "def", "function", "let", "async",
    "await", "try", "catch", "finally", "throw", "new", "void", "int", "string", "boolean", "from", "export"
)

internal fun highlightSyntaxPure(
    code: String,
    baseColor: Color,
    isLightTheme: Boolean
): AnnotatedString {
    if (code.isEmpty()) return AnnotatedString("")
    val keywordColor = if (isLightTheme) Color(0xFF7650F5) else Color(0xFFC084FC)
    val stringColor = if (isLightTheme) Color(0xFF0D9488) else Color(0xFF5EEAD4)
    val commentColor = if (isLightTheme) Color(0xFF777780) else Color(0xFF94A3B8)
    val numberColor = if (isLightTheme) Color(0xFF2563EB) else Color(0xFF60A5FA)

    return buildAnnotatedString {
        val lines = code.lines()
        lines.forEachIndexed { lineIdx, line ->
            val trimmed = line.trimStart()
            if (trimmed.startsWith("//") || trimmed.startsWith("#")) {
                withStyle(SpanStyle(color = commentColor, fontStyle = FontStyle.Italic)) {
                    append(line)
                }
            } else {
                var i = 0
                while (i < line.length) {
                    val ch = line[i]
                    when {
                        ch == '/' && i + 1 < line.length && line[i + 1] == '/' -> {
                            withStyle(SpanStyle(color = commentColor, fontStyle = FontStyle.Italic)) {
                                append(line.substring(i))
                            }
                            i = line.length
                        }
                        ch == '"' || ch == '\'' -> {
                            val quote = ch
                            var end = i + 1
                            while (end < line.length && line[end] != quote) {
                                if (line[end] == '\\' && end + 1 < line.length) end += 2 else end++
                            }
                            if (end < line.length) end++
                            withStyle(SpanStyle(color = stringColor)) {
                                append(line.substring(i, end))
                            }
                            i = end
                        }
                        ch.isLetter() || ch == '_' || ch == '@' -> {
                            var end = i + 1
                            while (end < line.length && (line[end].isLetterOrDigit() || line[end] == '_')) {
                                end++
                            }
                            val word = line.substring(i, end)
                            if (word.startsWith("@") || sparkCodeKeywords.contains(word)) {
                                withStyle(SpanStyle(color = keywordColor, fontWeight = FontWeight.SemiBold)) {
                                    append(word)
                                }
                            } else {
                                withStyle(SpanStyle(color = baseColor)) {
                                    append(word)
                                }
                            }
                            i = end
                        }
                        ch.isDigit() -> {
                            var end = i + 1
                            while (end < line.length && (line[end].isDigit() || line[end] == '.')) {
                                end++
                            }
                            withStyle(SpanStyle(color = numberColor)) {
                                append(line.substring(i, end))
                            }
                            i = end
                        }
                        else -> {
                            withStyle(SpanStyle(color = baseColor)) {
                                append(ch)
                            }
                            i++
                        }
                    }
                }
            }
            if (lineIdx < lines.lastIndex) {
                append('\n')
            }
        }
    }
}

/**
 * Prevents parent drawer gestures from intercepting horizontal scroll inside code blocks.
 */
internal fun createHorizontalScrollIsolationConnection(): NestedScrollConnection {
    return object : NestedScrollConnection {
        override fun onPostScroll(
            consumed: Offset,
            available: Offset,
            source: NestedScrollSource
        ): Offset {
            return Offset(x = available.x, y = 0f)
        }

        override suspend fun onPostFling(
            consumed: androidx.compose.ui.unit.Velocity,
            available: androidx.compose.ui.unit.Velocity
        ): androidx.compose.ui.unit.Velocity {
            return androidx.compose.ui.unit.Velocity(x = available.x, y = 0f)
        }
    }
}

/**
 * Fullscreen Virtualized Code Viewer Dialog with:
 * - LazyColumn line virtualization (handles >300-line code blocks at 60/120 Hz)
 * - Persistent Wrap, Line Numbers, and Font Size (−/+, 11.sp..20.sp) controls
 * - 48.dp accessible touch targets for Copy (morphing checkmark for 1.2s) and Share
 */
@Composable
fun SparkFullscreenCodeViewerDialog(
    language: String,
    code: String,
    isLightTheme: Boolean,
    uiState: SparkCodeBlockUiState,
    onUpdateUiState: ((SparkCodeBlockUiState) -> SparkCodeBlockUiState) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val haptic = LocalHapticFeedback.current
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1200L)
            copied = false
        }
    }

    val panelBg = if (isLightTheme) Color(0xFFF8F9FB) else Color(0xFF0B0B0E)
    val headerBg = if (isLightTheme) Color(0xFFECEEF3) else Color(0xFF14151A)
    val borderColor = if (isLightTheme) Color(0xFFE0E4EC) else Color(0xFF262832)
    val primaryText = if (isLightTheme) Color(0xFF111216) else Color(0xFFF2F4F8)
    val secondaryText = if (isLightTheme) Color(0xFF646976) else Color(0xFF9CA3AF)
    val accentBlue = if (isLightTheme) Color(0xFF007AFF) else Color(0xFF5AC8FA)

    val trimmedCode = remember(code) { code.trimEnd() }
    val rawLines = remember(trimmedCode) { trimmedCode.lines() }
    var highlightedLines by remember(trimmedCode, isLightTheme) {
        mutableStateOf<List<AnnotatedString>>(emptyList())
    }

    LaunchedEffect(trimmedCode, isLightTheme) {
        highlightedLines = withContext(Dispatchers.Default) {
            rawLines.map { line ->
                highlightSyntaxPure(line, primaryText, isLightTheme)
            }
        }
    }

    val copyMorph by animateFloatAsState(
        targetValue = if (copied) 1f else 0f,
        label = "fullscreen_code_copy_morph"
    )
    val horizontalScrollState = rememberScrollState()
    val isolateScroll = remember { createHorizontalScrollIsolationConnection() }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(panelBg)
                .statusBarsPadding()
                .navigationBarsPadding()
                .testTag("spark_fullscreen_code_viewer")
        ) {
            // Top Toolbar with >=48dp touch targets
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(headerBg)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onDismiss)
                            .testTag("fullscreen_code_close_btn"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close fullscreen code",
                            tint = primaryText,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column {
                        Text(
                            text = language.ifBlank { "code" }.lowercase(),
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = primaryText
                        )
                        Text(
                            text = "${rawLines.size} lines",
                            fontFamily = InterFont,
                            fontSize = 11.5.sp,
                            color = secondaryText
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onUpdateUiState { it.copy(fontSizeSp = (it.fontSizeSp - 1.5f).coerceAtLeast(11f)) }
                            }
                            .testTag("fullscreen_code_font_dec"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Outlined.TextDecrease, contentDescription = "Decrease font size", tint = primaryText, modifier = Modifier.size(19.dp))
                    }
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onUpdateUiState { it.copy(fontSizeSp = (it.fontSizeSp + 1.5f).coerceAtMost(20f)) }
                            }
                            .testTag("fullscreen_code_font_inc"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Outlined.TextIncrease, contentDescription = "Increase font size", tint = primaryText, modifier = Modifier.size(19.dp))
                    }
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(if (uiState.showLineNumbers) accentBlue.copy(alpha = 0.14f) else Color.Transparent)
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onUpdateUiState { it.copy(showLineNumbers = !it.showLineNumbers) }
                            }
                            .testTag("fullscreen_code_linenums_btn"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Outlined.FormatListNumbered,
                            contentDescription = "Toggle line numbers",
                            tint = if (uiState.showLineNumbers) accentBlue else secondaryText,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(if (uiState.wrapLines) accentBlue.copy(alpha = 0.14f) else Color.Transparent)
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onUpdateUiState { it.copy(wrapLines = !it.wrapLines) }
                            }
                            .testTag("fullscreen_code_wrap_btn"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Outlined.WrapText,
                            contentDescription = "Toggle wrap lines",
                            tint = if (uiState.wrapLines) accentBlue else secondaryText,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                clipboardManager.setText(AnnotatedString(code))
                                copied = true
                            }
                            .testTag("fullscreen_code_copy_btn"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = LucideIcons.Copy,
                            contentDescription = "Copy code",
                            tint = primaryText,
                            modifier = Modifier
                                .size(18.dp)
                                .graphicsLayer { alpha = (1f - copyMorph).coerceIn(0f, 1f) }
                        )
                        Icon(
                            imageVector = LucideIcons.Check,
                            contentDescription = "Copied code",
                            tint = accentBlue,
                            modifier = Modifier
                                .size(18.dp)
                                .graphicsLayer { alpha = copyMorph.coerceIn(0f, 1f) }
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable {
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, code)
                                }
                                runCatching {
                                    context.startActivity(Intent.createChooser(intent, "Share ${language.ifBlank { "code" }}"))
                                }
                            }
                            .testTag("fullscreen_code_share_btn"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Outlined.Share, contentDescription = "Share code", tint = primaryText, modifier = Modifier.size(18.dp))
                    }
                }
            }

            HorizontalDivider(thickness = 1.dp, color = borderColor)

            val fontSize = uiState.fontSizeSp.sp
            val lineHeight = (uiState.fontSizeSp * 1.48f).sp
            val codeTypo = com.example.ui.theme.LocalSparkTypography.current
            val numDigits = rawLines.size.toString().length.coerceAtLeast(2)

            val listModifier = if (uiState.wrapLines) {
                Modifier.fillMaxSize()
            } else {
                Modifier
                    .fillMaxSize()
                    .nestedScroll(isolateScroll)
                    .horizontalScroll(horizontalScrollState)
            }

            LazyColumn(
                modifier = listModifier,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
            ) {
                itemsIndexed(
                    items = rawLines,
                    key = { idx, _ -> idx }
                ) { idx, rawLine ->
                    val styledLine = highlightedLines.getOrNull(idx) ?: AnnotatedString(rawLine)
                    Row(
                        modifier = Modifier
                            .then(if (uiState.wrapLines) Modifier.fillMaxWidth() else Modifier)
                            .padding(vertical = 1.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        if (uiState.showLineNumbers) {
                            Text(
                                text = (idx + 1).toString().padStart(numDigits, ' '),
                                fontFamily = codeTypo.codeFontFamily,
                                fontSize = fontSize,
                                lineHeight = lineHeight,
                                color = secondaryText.copy(alpha = 0.58f),
                                textAlign = TextAlign.End,
                                modifier = Modifier.padding(end = 12.dp)
                            )
                        }
                        Text(
                            text = styledLine,
                            fontFamily = codeTypo.codeFontFamily,
                            fontSize = fontSize,
                            lineHeight = lineHeight,
                            color = primaryText,
                            softWrap = uiState.wrapLines
                        )
                    }
                }
            }
        }
    }
}
