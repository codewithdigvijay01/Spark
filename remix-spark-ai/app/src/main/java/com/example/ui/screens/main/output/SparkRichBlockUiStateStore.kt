package com.example.ui.screens.main.output

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateMapOf
import com.example.data.chat.output.SparkChartType

/**
 * Session-scoped UI state store for rich Chat message blocks (charts, code blocks, UI previews).
 * Stored in ChatViewModel (not list-item-local `remember`) so LazyColumn scrolling,
 * item recycling, and tab switches NEVER reset Wrap, Expand, Chart type, Legend toggles,
 * zoom/pan, or fullscreen font size.
 */
data class SparkChartUiState(
    val selectedType: SparkChartType? = null,
    val showAsTable: Boolean = false,
    val selectedIndex: Int = -1,
    val hiddenSeriesIndices: Set<Int> = emptySet(),
    val paletteName: String = "Ocean",
    val zoomFactor: Float = 1f,
    val panOffsetRatio: Float = 0f,
    val editedTitle: String? = null
)

data class SparkCodeBlockUiState(
    val expandedInline: Boolean = false,
    val wrapLines: Boolean = false,
    val showLineNumbers: Boolean = false,
    val fontSizeSp: Float = 13f
)

data class SparkUiPreviewUiState(
    val showCode: Boolean = false,
    val isDarkPreview: Boolean? = null,
    val isInteractEnabled: Boolean = false
) {
    val isPreviewDark: Boolean get() = isDarkPreview ?: false
}

class SparkRichBlockUiStateStore(
    private val maxEntriesPerKind: Int = 96
) {
    private val chartStates = mutableStateMapOf<String, SparkChartUiState>()
    private val codeStates = mutableStateMapOf<String, SparkCodeBlockUiState>()
    private val uiPreviewStates = mutableStateMapOf<String, SparkUiPreviewUiState>()

    fun chartKey(messageId: String, blockId: String): String = "${messageId.ifBlank { "anon" }}::$blockId"
    fun codeKey(messageId: String, blockIndex: Int): String = "${messageId.ifBlank { "anon" }}::code_$blockIndex"
    fun uiKey(messageId: String, blockId: String): String = "${messageId.ifBlank { "anon" }}::ui_$blockId"
    fun uiPreviewKey(messageId: String, blockIndex: Int, blockId: String): String =
        "${messageId.ifBlank { "anon" }}::ui_${blockIndex}_$blockId"

    fun getChartState(key: String): SparkChartUiState = chartStates[key] ?: SparkChartUiState()

    fun updateChartState(key: String, transform: (SparkChartUiState) -> SparkChartUiState) {
        if (!chartStates.containsKey(key) && chartStates.size >= maxEntriesPerKind) {
            chartStates.keys.firstOrNull()?.let { chartStates.remove(it) }
        }
        chartStates[key] = transform(chartStates[key] ?: SparkChartUiState())
    }

    fun getCodeState(key: String): SparkCodeBlockUiState = codeStates[key] ?: SparkCodeBlockUiState()

    fun updateCodeState(key: String, transform: (SparkCodeBlockUiState) -> SparkCodeBlockUiState) {
        if (!codeStates.containsKey(key) && codeStates.size >= maxEntriesPerKind) {
            codeStates.keys.firstOrNull()?.let { codeStates.remove(it) }
        }
        codeStates[key] = transform(codeStates[key] ?: SparkCodeBlockUiState())
    }

    fun getUiPreviewState(key: String): SparkUiPreviewUiState = uiPreviewStates[key] ?: SparkUiPreviewUiState()

    fun getUiPreviewState(key: String, defaultDark: Boolean): SparkUiPreviewUiState {
        val current = uiPreviewStates[key] ?: SparkUiPreviewUiState(isDarkPreview = defaultDark)
        return if (current.isDarkPreview == null) current.copy(isDarkPreview = defaultDark) else current
    }

    fun updateUiPreviewState(key: String, transform: (SparkUiPreviewUiState) -> SparkUiPreviewUiState) {
        if (!uiPreviewStates.containsKey(key) && uiPreviewStates.size >= maxEntriesPerKind) {
            uiPreviewStates.keys.firstOrNull()?.let { uiPreviewStates.remove(it) }
        }
        uiPreviewStates[key] = transform(uiPreviewStates[key] ?: SparkUiPreviewUiState())
    }

    fun clearAll() {
        chartStates.clear()
        codeStates.clear()
        uiPreviewStates.clear()
    }
}

val LocalSparkRichBlockUiStateStore = compositionLocalOf<SparkRichBlockUiStateStore?> { null }
