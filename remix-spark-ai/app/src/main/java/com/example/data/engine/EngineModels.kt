package com.example.data.engine

import android.graphics.Bitmap
import com.example.data.gemini.ResolvedInlineAttachment
import com.example.data.gemini.SparkAiModel
import com.example.data.gemini.WebSourceChip
import java.util.UUID

/**
 * High-level intent detected by [IntentDetectionService].
 */
enum class RequestIntent {
    NORMAL_CHAT,
    WEB_SEARCH,
    PRODUCT_RESEARCH,
    LIVE_NEWS,
    ONLINE_PRICE_RESEARCH,
    VISION_ANALYSIS,
    DATA_EXTRACTION_DASHBOARD
}

/**
 * Execution status for real-time backend activity events.
 */
enum class ExecutionStatus(val wireName: String) {
    PENDING("Pending"),
    RUNNING("Running"),
    COMPLETED("Completed"),
    FAILED("Failed"),
    SKIPPED("Skipped"),
    CANCELLED("Cancelled")
}

/**
 * Real-time activity event representing an actual backend operation.
 */
data class ActivityEvent(
    val eventId: String = UUID.randomUUID().toString(),
    val conversationId: String,
    val researchTaskId: String,
    val timestamp: Long = System.currentTimeMillis(),
    val agentName: String,
    val toolName: String,
    val operation: String,
    val status: ExecutionStatus,
    val metadata: Map<String, String> = emptyMap()
)

/**
 * Decision produced by [SearchDecisionEngine].
 */
data class SearchDecision(
    val shouldSearch: Boolean,
    val intent: RequestIntent,
    val reason: String,
    val generatedQueries: List<String>,
    val freshnessTtlMs: Long = 15 * 60 * 1000L,
    val requiresBrowserInspection: Boolean = false,
    val isProductResearch: Boolean = false,
    val isNewsSearch: Boolean = false
)

/**
 * Model routing decision produced by [AiModelRouter].
 */
data class ModelRoute(
    val selectedModel: SparkAiModel,
    val restPrimaryModel: String,
    val restFallbackModel: String,
    val firebasePrimaryModel: String,
    val firebaseFallbackModel: String,
    val requiresVision: Boolean,
    val requiresStructuredExtraction: Boolean,
    val reason: String
)

/**
 * Normalized web search result from [SearchService].
 */
data class NormalizedSearchResult(
    val title: String,
    val url: String,
    val snippet: String,
    val domain: String,
    val publishedDate: String? = null,
    val imageUrl: String? = null,
    val relevanceScore: Double = 0.0,
    val isVerifiedSource: Boolean = false,
    val queryUsed: String = ""
) {
    fun toWebSourceChip(): WebSourceChip = WebSourceChip(
        title = title.ifBlank { domain },
        uri = url,
        domain = domain,
        snippet = snippet.take(250)
    )
}

/**
 * Extracted content from an actual inspected webpage by [BrowserAgent].
 */
data class WebPageExtract(
    val url: String,
    val finalUrl: String,
    val domain: String,
    val httpStatus: Int,
    val title: String,
    val description: String,
    val sanitizedText: String,
    val ogImageUrl: String? = null,
    val publishedDate: String? = null,
    val extractedPrices: List<String> = emptyList(),
    val extractedSpecs: Map<String, String> = emptyMap(),
    val inspectionSucceeded: Boolean,
    val screenshotCaptured: Boolean = false,
    val errorReason: String? = null
)

/**
 * Price verification status for product research.
 */
enum class PriceVerificationStatus {
    VERIFIED,
    ESTIMATED,
    UNAVAILABLE
}

/**
 * Real extracted product research data.
 */
data class ProductResearchItem(
    val productName: String,
    val brand: String,
    val imageUrl: String? = null,
    val currentPrice: String? = null,
    val numericPriceInr: Double? = null,
    val priceVerificationStatus: PriceVerificationStatus = PriceVerificationStatus.UNAVAILABLE,
    val specifications: Map<String, String> = emptyMap(),
    val advantages: List<String> = emptyList(),
    val limitations: List<String> = emptyList(),
    val sourceName: String,
    val productUrl: String
)

/**
 * Validated image payload prepared by [VisionService].
 */
data class ValidatedVisionImage(
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val base64Data: String,
    val bitmap: Bitmap?,
    val rawBytes: ByteArray
)

/**
 * Decoded & validated vision bundle for a single turn.
 */
data class VisionAnalysisInput(
    val userQuestion: String,
    val images: List<ValidatedVisionImage>,
    val isScreenshotLikely: Boolean,
    val requiresTextExtraction: Boolean
)

/**
 * Trend direction for [DataAnalysisService].
 */
enum class TrendDirection {
    UPWARD,
    DOWNWARD,
    STABLE,
    INSUFFICIENT_DATA
}

/**
 * Individual calculated or extracted metric.
 */
data class ExtractedMetric(
    val key: String,
    val label: String,
    val value: Double?,
    val formattedValue: String,
    val unit: String = "",
    val previousValue: Double? = null,
    val growthPercent: Double? = null,
    val trend: TrendDirection = TrendDirection.INSUFFICIENT_DATA,
    val isMissing: Boolean = false
)

/**
 * YouTube channel analytics report produced by [DataAnalysisService].
 */
data class YouTubeAnalyticsReport(
    val subscribers: ExtractedMetric,
    val views: ExtractedMetric,
    val watchTimeHours: ExtractedMetric,
    val impressions: ExtractedMetric,
    val ctrPercent: ExtractedMetric,
    val additionalMetrics: List<ExtractedMetric> = emptyList(),
    val missingFields: List<String> = emptyList(),
    val calculatedInsights: List<String> = emptyList()
)

/**
 * Structured citation item managed by [CitationManager].
 */
data class StructuredCitation(
    val index: Int,
    val title: String,
    val url: String,
    val domain: String,
    val snippet: String = "",
    val publishedDate: String? = null,
    val verified: Boolean = true,
    /** Only true when the browser actually obtained readable page content. */
    val pageRead: Boolean = false
)

/**
 * Sealed hierarchy of the 10 reusable, schema-validated structured response cards.
 */
sealed interface StructuredCard {
    val cardType: String

    // 1. Product Card
    data class ProductCard(
        val productName: String,
        val brand: String,
        val imageUrl: String? = null,
        val currentPrice: String,
        val priceStatus: PriceVerificationStatus,
        val specifications: Map<String, String>,
        val advantages: List<String>,
        val limitations: List<String>,
        val sourceName: String,
        val productUrl: String
    ) : StructuredCard {
        override val cardType: String = "product_card"
    }

    // 2. Comparison Card
    data class ComparisonCard(
        val title: String,
        val criteria: List<String>,
        val products: List<ProductCard>,
        val summaryVerdict: String
    ) : StructuredCard {
        override val cardType: String = "comparison_card"
    }

    // 3. Research Source Card
    data class ResearchSourceCard(
        val citationIndex: Int,
        val title: String,
        val url: String,
        val domain: String,
        val snippet: String,
        val publishedDate: String? = null,
        val isVerified: Boolean = true
    ) : StructuredCard {
        override val cardType: String = "research_source_card"
    }

    // 4. Statistics Card
    data class StatisticsCard(
        val title: String,
        val subtitle: String? = null,
        val metrics: List<ExtractedMetric>,
        val missingDataNotes: List<String> = emptyList()
    ) : StructuredCard {
        override val cardType: String = "statistics_card"
    }

    // 5. Progress Card
    data class ProgressCard(
        val title: String,
        val completedSteps: Int,
        val totalSteps: Int,
        val steps: List<ProgressStepItem>
    ) : StructuredCard {
        override val cardType: String = "progress_card"
    }

    // 6. Timeline Card
    data class TimelineCard(
        val title: String,
        val events: List<TimelineEventItem>
    ) : StructuredCard {
        override val cardType: String = "timeline_card"
    }

    // 7. Code Card
    data class CodeCard(
        val title: String,
        val language: String,
        val code: String,
        val explanation: String = ""
    ) : StructuredCard {
        override val cardType: String = "code_card"
    }

    // 8. Information Card
    data class InformationCard(
        val title: String,
        val summary: String,
        val keyPoints: List<String>,
        val category: String = "general"
    ) : StructuredCard {
        override val cardType: String = "information_card"
    }

    // 9. Recommendation Card
    data class RecommendationCard(
        val title: String,
        val recommendedOption: String,
        val priceOrBadge: String? = null,
        val rationale: String,
        val alternatives: List<String> = emptyList(),
        val sourceUrl: String? = null
    ) : StructuredCard {
        override val cardType: String = "recommendation_card"
    }

    // 10. Chart Card
    data class ChartCard(
        val title: String,
        val chartType: String, // "bar", "line", "comparison"
        val labels: List<String>,
        val values: List<Double>,
        val unit: String = ""
    ) : StructuredCard {
        override val cardType: String = "chart_card"
    }

    // 11. Contact Call Action Card (Jarvis dialer action)
    data class CallActionCard(
        val title: String,
        val subtitle: String = "",
        val contactName: String = "",
        val phoneNumber: String = "",
        val candidates: List<CallCandidateItem> = emptyList(),
        val requiresContactsSetup: Boolean = false
    ) : StructuredCard {
        override val cardType: String = "call_action_card"
    }

    // 12. Real AI Phone Control Card (Status, Grant/Retry permissions, Uninstall confirm, Contact call picker, Undo)
    data class DeviceControlCard(
        val featureId: String,
        val title: String,
        val actionSummary: String,
        val verifiedStateText: String = "",
        val isSuccess: Boolean,
        val missingPermissionWireId: String = "none",
        val permissionButtonLabel: String = "",
        val originalCommand: String = "",
        val needsUninstallConfirm: Boolean = false,
        val uninstallPackageName: String = "",
        val uninstallAppName: String = "",
        val contactCandidates: List<CallCandidateItem> = emptyList(),
        val activityEntryId: String = "",
        val canUndo: Boolean = false,
        val cannotUndoReason: String = ""
    ) : StructuredCard {
        override val cardType: String = "device_control_card"
    }
}

data class CallCandidateItem(
    val displayName: String,
    val phoneNumber: String
)

data class ProgressStepItem(
    val label: String,
    val status: ExecutionStatus,
    val detail: String = ""
)

data class TimelineEventItem(
    val timestampLabel: String,
    val title: String,
    val description: String
)

/**
 * Validated container of structured cards and citations attached to a response.
 */
data class StructuredResponsePayload(
    val intent: RequestIntent,
    val cards: List<StructuredCard> = emptyList(),
    val citations: List<StructuredCitation> = emptyList(),
    val validationWarnings: List<String> = emptyList()
)

/**
 * Subtask managed by [ResearchPlanner].
 */
data class ResearchSubTask(
    val subTaskId: String = UUID.randomUUID().toString(),
    val description: String,
    val toolName: String,
    val status: ExecutionStatus = ExecutionStatus.PENDING
)

/**
 * Truthful classification of how a web research visual artifact was captured.
 * Never misrepresents harvested page media as a rendered browser screenshot.
 */
enum class ResearchVisualCaptureKind(
    val wireKey: String,
    val badgeLabel: String
) {
    CLOUD_BROWSER_SCREENSHOT("cloud_browser_screenshot", "Page Screenshot"),
    ON_DEVICE_WEBVIEW_SCREENSHOT("on_device_webview_screenshot", "Live Page Capture"),
    VERIFIED_PAGE_MEDIA("verified_page_media", "Source Visual");

    companion object {
        fun fromWireKey(raw: String?): ResearchVisualCaptureKind {
            return entries.firstOrNull { it.wireKey.equals(raw, ignoreCase = true) } ?: VERIFIED_PAGE_MEDIA
        }
    }
}

/**
 * Verified visual evidence captured during web research (either a rendered webpage screenshot
 * or a validated image harvested from an inspected page), persisted locally with SHA-256 hash
 * and optional Gemini multimodal visual findings.
 */
data class ResearchVisualEvidence(
    val id: String = UUID.randomUUID().toString(),
    val sourceUrl: String,
    val domain: String,
    val pageTitle: String,
    val captureKind: ResearchVisualCaptureKind,
    val localFilePath: String,
    val remoteImageUrl: String? = null,
    val mimeType: String = "image/jpeg",
    val sha256: String = "",
    val byteSize: Long = 0L,
    val width: Int = 0,
    val height: Int = 0,
    val altText: String = "",
    val visualSummary: String = "",
    val extractedFacts: List<String> = emptyList(),
    val capturedAtMs: Long = System.currentTimeMillis()
)

/**
 * Complete state of an autonomous research sandbox execution.
 */
data class ResearchTaskState(
    val taskId: String,
    val conversationId: String,
    val userQuery: String,
    val intent: RequestIntent,
    val subTasks: List<ResearchSubTask>,
    val searchQueries: List<String>,
    val searchResults: List<NormalizedSearchResult>,
    val inspectedPages: List<WebPageExtract>,
    val extractedProducts: List<ProductResearchItem>,
    val structuredCards: List<StructuredCard>,
    val citations: List<StructuredCitation>,
    val status: ExecutionStatus,
    val synthesizedContextForAi: String,
    val visualEvidence: List<ResearchVisualEvidence> = emptyList(),
    val visualCapabilityNotice: String? = null
)

/**
 * Stream events emitted by [ChatOrchestrator].
 */
sealed interface OrchestratorStreamEvent {
    data class ActivityUpdated(
        val latestEvent: ActivityEvent,
        val allEvents: List<ActivityEvent>,
        val stageSummary: String
    ) : OrchestratorStreamEvent

    data class TextDelta(
        val delta: String,
        val accumulatedText: String,
        val searchQueries: List<String>,
        val sources: List<WebSourceChip>
    ) : OrchestratorStreamEvent

    data class ActionDialRequested(
        val contactName: String,
        val phoneNumber: String
    ) : OrchestratorStreamEvent

    data class Completed(
        val fullText: String,
        val searchQueries: List<String>,
        val sources: List<WebSourceChip>,
        val usedWebSearch: Boolean,
        val intent: RequestIntent,
        val modelRoute: ModelRoute,
        val activityEvents: List<ActivityEvent>,
        val structuredPayload: StructuredResponsePayload,
        val usedMemoryIds: List<String> = emptyList(),
        val isFastAnswer: Boolean = false,
        val visualEvidence: List<ResearchVisualEvidence> = emptyList(),
        val visualCapabilityNotice: String? = null
    ) : OrchestratorStreamEvent
}
