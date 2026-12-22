package com.example.ui.screens.main

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingFlat
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.outlined.AutoGraph
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.example.data.engine.ExecutionStatus
import com.example.data.engine.ExtractedMetric
import com.example.data.engine.PriceVerificationStatus
import com.example.data.engine.StructuredCard
import com.example.data.engine.StructuredCitation
import com.example.data.engine.StructuredResponsePayload
import com.example.data.engine.TrendDirection
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalSparkTokens
import com.example.util.UiPrefs
import java.text.NumberFormat
import java.util.Locale
import kotlinx.coroutines.delay

data class ProductVisualCardItem(
    val title: String,
    val subtitle: String,
    val imageUrl: String,
    val targetUrl: String?
)

/**
 * Renders a ChatGPT-style horizontal product/image carousel (2 to 5 cards) above comparison or product answers
 * when real verified image URLs exist in [StructuredResponsePayload].
 */
@Composable
fun HorizontalProductImageCarousel(
    payload: StructuredResponsePayload?,
    modifier: Modifier = Modifier
) {
    if (payload == null) return
    val uiPrefs by UiPrefs.stateFlow.collectAsState()
    if (!uiPrefs.visualResponsesEnabled) return

    val items = remember(payload.cards) {
        val list = mutableListOf<ProductVisualCardItem>()
        payload.cards.forEach { card ->
            when (card) {
                is StructuredCard.ProductCard -> {
                    val img = card.imageUrl?.trim().orEmpty()
                    if (img.startsWith("http", ignoreCase = true)) {
                        list.add(
                            ProductVisualCardItem(
                                title = card.productName,
                                subtitle = card.currentPrice.takeIf { it.isNotBlank() } ?: card.brand,
                                imageUrl = img,
                                targetUrl = card.productUrl.takeIf { it.isNotBlank() }
                            )
                        )
                    }
                }
                is StructuredCard.ComparisonCard -> {
                    card.products.forEach { prod ->
                        val img = prod.imageUrl?.trim().orEmpty()
                        if (img.startsWith("http", ignoreCase = true)) {
                            list.add(
                                ProductVisualCardItem(
                                    title = prod.productName,
                                    subtitle = prod.currentPrice.takeIf { it.isNotBlank() } ?: prod.brand,
                                    imageUrl = img,
                                    targetUrl = prod.productUrl.takeIf { it.isNotBlank() }
                                )
                            )
                        }
                    }
                }
                else -> Unit
            }
        }
        list.distinctBy { it.imageUrl }.take(5)
    }

    if (items.isEmpty()) return

    val context = LocalContext.current
    val tokens = LocalSparkTokens.current
    val cardBg = if (tokens.isDark) Color(0xFF151924) else Color(0xFFF5F5F7)
    val borderColor = if (tokens.isDark) Color.White.copy(alpha = 0.12f) else Color(0xFFE5E5EA)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(bottom = 10.dp)
            .testTag("horizontal_product_image_carousel"),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items.forEachIndexed { idx, item ->
            Box(
                modifier = Modifier
                    .width(if (items.size == 2) 168.dp else 158.dp)
                    .height(172.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(cardBg)
                    .border(1.dp, borderColor, RoundedCornerShape(16.dp))
                    .clickable(enabled = !item.targetUrl.isNullOrBlank()) {
                        item.targetUrl?.let { url ->
                            try {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                            } catch (_: Exception) {
                            }
                        }
                    }
                    .testTag("product_carousel_card_$idx")
            ) {
                SubcomposeAsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(item.imageUrl)
                        .crossfade(true)
                        .build(),
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )

                // Subtle bottom gradient scrim for clean title legibility
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.68f)
                                )
                            )
                        )
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Column {
                        Text(
                            text = item.title,
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            lineHeight = 15.sp,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (item.subtitle.isNotBlank()) {
                            Text(
                                text = item.subtitle,
                                fontFamily = InterFont,
                                fontWeight = FontWeight.Normal,
                                fontSize = 11.sp,
                                color = Color.White.copy(alpha = 0.85f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 4, 5, 6, 7 & 8. COMPLETE STRUCTURED RESPONSE CARDS RENDERER
 * Connects all 10 [StructuredCard] types from [StructuredResponsePayload] + expandable citations
 * to clean, white-surface Material 3 / iOS-inspired Compose cards.
 */
@Composable
fun StructuredResponseCardsSection(
    payload: StructuredResponsePayload,
    modifier: Modifier = Modifier,
    onDevicePrompt: ((String) -> Unit)? = null
) {
    val uiPrefs by UiPrefs.stateFlow.collectAsState()
    val hasAlwaysVisibleActionCard = remember(payload.cards) {
        payload.cards.any {
            it is StructuredCard.CallActionCard || it is StructuredCard.DeviceControlCard
        }
    }
    if (!uiPrefs.visualResponsesEnabled && !hasAlwaysVisibleActionCard) return

    // Filter out redundant CodeCards if they are already rendered inline in MarkdownTextContent,
    // keeping Product, Comparison, Statistics, Chart, Information, Timeline, Progress, Recommendation, CallAction, DeviceControl, and Source cards.
    val visibleCards = remember(payload.cards, uiPrefs.visualResponsesEnabled) {
        payload.cards
            .filterNot { it is StructuredCard.CodeCard }
            .filter {
                uiPrefs.visualResponsesEnabled ||
                    it is StructuredCard.CallActionCard ||
                    it is StructuredCard.DeviceControlCard
            }
    }
    val sourceCards = remember(visibleCards) {
        visibleCards.filterIsInstance<StructuredCard.ResearchSourceCard>()
    }
    val primaryCards = remember(visibleCards) {
        visibleCards.filterNot { it is StructuredCard.ResearchSourceCard }
    }

    if (primaryCards.isEmpty() && sourceCards.isEmpty() && payload.citations.isEmpty()) return

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("structured_response_cards_section"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        primaryCards.forEach { card ->
            when (card) {
                is StructuredCard.ProductCard -> ProductCardUi(card = card)
                is StructuredCard.ComparisonCard -> ComparisonCardUi(card = card)
                is StructuredCard.StatisticsCard -> StatisticsCardUi(card = card)
                is StructuredCard.ChartCard -> ChartCardUi(card = card)
                is StructuredCard.ProgressCard -> ProgressCardUi(card = card)
                is StructuredCard.TimelineCard -> TimelineCardUi(card = card)
                is StructuredCard.InformationCard -> InformationCardUi(card = card)
                is StructuredCard.RecommendationCard -> RecommendationCardUi(card = card)
                is StructuredCard.CodeCard -> CodeCardUi(card = card)
                is StructuredCard.ResearchSourceCard -> ResearchSourceCardUi(card = card)
                is StructuredCard.CallActionCard -> CallActionCardUi(card = card)
                is StructuredCard.DeviceControlCard -> DeviceControlCardUi(
                    card = card,
                    onActionPrompt = onDevicePrompt
                )
            }
        }

        // Expandable Citation & Source Cards section
        if (sourceCards.isNotEmpty() || payload.citations.isNotEmpty()) {
            ExpandableCitationsDrawer(
                sourceCards = sourceCards,
                citations = payload.citations
            )
        }
    }
}

// ============================================================================
// 1. PRODUCT CARD UI (Real Product Image, Price Badge, Specs, Pros/Cons, Link)
// ============================================================================
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProductCardUi(
    card: StructuredCard.ProductCard,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val tokens = LocalSparkTokens.current
    val cardBg = if (tokens.isDark) Color(0xFF131722) else Color.White
    val borderColor = if (tokens.isDark) Color.White.copy(alpha = 0.12f) else Color(0xFFE5E7EB)
    val primaryText = if (tokens.isDark) Color(0xFFF3F4F6) else Color(0xFF111827)
    val secondaryText = if (tokens.isDark) Color(0xFF9CA3AF) else Color(0xFF6B7280)

    val (priceBadgeBg, priceBadgeText, priceStatusLabel) = when (card.priceStatus) {
        PriceVerificationStatus.VERIFIED -> Triple(
            if (tokens.isDark) Color(0xFF10B981).copy(alpha = 0.16f) else Color(0xFFECFDF5),
            Color(0xFF059669),
            "Verified price"
        )
        PriceVerificationStatus.ESTIMATED -> Triple(
            if (tokens.isDark) Color(0xFFF59E0B).copy(alpha = 0.16f) else Color(0xFFFFFBEB),
            Color(0xFFD97706),
            "Estimated price"
        )
        PriceVerificationStatus.UNAVAILABLE -> Triple(
            if (tokens.isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFF3F4F6),
            secondaryText,
            "Check live store price"
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = if (tokens.isDark) 0.dp else 3.dp,
                shape = RoundedCornerShape(18.dp),
                ambientColor = Color.Black.copy(alpha = 0.05f),
                spotColor = Color.Black.copy(alpha = 0.07f)
            )
            .clip(RoundedCornerShape(18.dp))
            .background(cardBg)
            .border(1.dp, borderColor, RoundedCornerShape(18.dp))
            .padding(14.dp)
            .testTag("structured_product_card"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Product Image (Sourced from verified retail/manufacturer page or clean fallback)
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (tokens.isDark) Color(0xFF1E2434) else Color(0xFFF8FAFC))
                    .border(1.dp, borderColor, RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (!card.imageUrl.isNullOrBlank()) {
                    SubcomposeAsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(card.imageUrl)
                            .crossfade(true)
                            .build(),
                        contentDescription = card.productName,
                        contentScale = ContentScale.Crop,
                        loading = {
                            ProductPlaceholderIcon(tint = secondaryText)
                        },
                        error = {
                            ProductPlaceholderIcon(tint = secondaryText)
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(14.dp))
                    )
                } else {
                    ProductPlaceholderIcon(tint = secondaryText)
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (card.brand.isNotBlank() && !card.brand.equals("Unknown", ignoreCase = true)) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (tokens.isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFF3F4F6))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = card.brand.uppercase(),
                                fontFamily = InterFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp,
                                color = secondaryText
                            )
                        }
                    }

                    Text(
                        text = card.sourceName,
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 11.sp,
                        color = secondaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Text(
                    text = card.productName,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    color = primaryText,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                // Price + Verification status pill
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = card.currentPrice,
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.5.sp,
                        color = if (card.priceStatus == PriceVerificationStatus.UNAVAILABLE) secondaryText else primaryText
                    )

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(priceBadgeBg)
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = priceStatusLabel,
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 10.5.sp,
                            color = priceBadgeText
                        )
                    }
                }
            }
        }

        // Specifications Chips
        if (card.specifications.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                card.specifications.entries.take(5).forEach { (key, value) ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (tokens.isDark) Color.White.copy(alpha = 0.06f) else Color(0xFFF9FAFB))
                            .border(1.dp, borderColor, RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "$key: $value",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 11.5.sp,
                            color = primaryText
                        )
                    }
                }
            }
        }

        // Advantages & Limitations
        if (card.advantages.isNotEmpty() || card.limitations.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                card.advantages.take(2).forEach { pro ->
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "+",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.5.sp,
                            color = Color(0xFF10B981)
                        )
                        Text(
                            text = pro,
                            fontFamily = InterFont,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            color = secondaryText,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                card.limitations.take(1).forEach { con ->
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "–",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.5.sp,
                            color = Color(0xFFF59E0B)
                        )
                        Text(
                            text = con,
                            fontFamily = InterFont,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            color = secondaryText,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Action Footer: Clickable Product Link
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(if (tokens.isDark) Color.White.copy(alpha = 0.06f) else Color(0xFFF3F4F6))
                .clickable {
                    try {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(card.productUrl)))
                    } catch (_: Exception) {
                    }
                }
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .testTag("product_card_open_link"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "View on ${card.sourceName}",
                fontFamily = InterFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.5.sp,
                color = primaryText
            )
            Icon(
                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                contentDescription = "Open source link",
                tint = secondaryText,
                modifier = Modifier.size(15.dp)
            )
        }
    }
}

@Composable
private fun ProductPlaceholderIcon(tint: Color) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Outlined.ShoppingBag,
            contentDescription = "Product",
            tint = tint.copy(alpha = 0.7f),
            modifier = Modifier.size(24.dp)
        )
    }
}

// ============================================================================
// 2. COMPARISON CARD UI (Side-by-Side Responsive Product Comparison Table)
// ============================================================================
@Composable
fun ComparisonCardUi(
    card: StructuredCard.ComparisonCard,
    modifier: Modifier = Modifier
) {
    val tokens = LocalSparkTokens.current
    val cardBg = if (tokens.isDark) Color(0xFF131722) else Color.White
    val borderColor = if (tokens.isDark) Color.White.copy(alpha = 0.12f) else Color(0xFFE5E7EB)
    val primaryText = if (tokens.isDark) Color(0xFFF3F4F6) else Color(0xFF111827)
    val secondaryText = if (tokens.isDark) Color(0xFF9CA3AF) else Color(0xFF6B7280)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = if (tokens.isDark) 0.dp else 2.dp,
                shape = RoundedCornerShape(18.dp),
                ambientColor = Color.Black.copy(alpha = 0.04f),
                spotColor = Color.Black.copy(alpha = 0.06f)
            )
            .clip(RoundedCornerShape(18.dp))
            .background(cardBg)
            .border(1.dp, borderColor, RoundedCornerShape(18.dp))
            .padding(14.dp)
            .testTag("structured_comparison_card"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = card.title,
            fontFamily = InterFont,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
            color = primaryText
        )

        // Horizontal Scrollable Comparison Matrix
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            card.products.forEach { product ->
                Column(
                    modifier = Modifier
                        .width(190.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (tokens.isDark) Color.White.copy(alpha = 0.04f) else Color(0xFFF9FAFB))
                        .border(1.dp, borderColor, RoundedCornerShape(12.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = product.productName,
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = primaryText,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    HorizontalDivider(thickness = 1.dp, color = borderColor)
                    ComparisonFieldRow("Price", product.currentPrice, primaryText, secondaryText)
                    ComparisonFieldRow("Status", product.priceStatus.name.lowercase().replaceFirstChar { it.uppercase() }, primaryText, secondaryText)
                    product.specifications["Processor"]?.let {
                        ComparisonFieldRow("Processor", it, primaryText, secondaryText)
                    }
                    product.specifications["RAM"]?.let {
                        ComparisonFieldRow("Memory", it, primaryText, secondaryText)
                    }
                    product.specifications["Storage"]?.let {
                        ComparisonFieldRow("Storage", it, primaryText, secondaryText)
                    }
                    ComparisonFieldRow("Source", product.sourceName, primaryText, secondaryText)
                }
            }
        }

        if (card.summaryVerdict.isNotBlank()) {
            Text(
                text = card.summaryVerdict,
                fontFamily = InterFont,
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
                color = secondaryText
            )
        }
    }
}

@Composable
private fun ComparisonFieldRow(
    label: String,
    value: String,
    primaryText: Color,
    secondaryText: Color
) {
    Column {
        Text(
            text = label,
            fontFamily = InterFont,
            fontWeight = FontWeight.Medium,
            fontSize = 10.5.sp,
            color = secondaryText
        )
        Text(
            text = value,
            fontFamily = InterFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            color = primaryText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

// ============================================================================
// 3. RESEARCH SOURCE CARD UI & EXPANDABLE CITATIONS DRAWER
// ============================================================================
@Composable
fun ResearchSourceCardUi(
    card: StructuredCard.ResearchSourceCard,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val tokens = LocalSparkTokens.current
    val cardBg = if (tokens.isDark) Color(0xFF131722) else Color.White
    val borderColor = if (tokens.isDark) Color.White.copy(alpha = 0.12f) else Color(0xFFE5E7EB)
    val primaryText = if (tokens.isDark) Color(0xFFF3F4F6) else Color(0xFF111827)
    val secondaryText = if (tokens.isDark) Color(0xFF9CA3AF) else Color(0xFF6B7280)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(cardBg)
            .border(1.dp, borderColor, RoundedCornerShape(14.dp))
            .clickable {
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(card.url)))
                } catch (_: Exception) {
                }
            }
            .padding(12.dp)
            .testTag("structured_research_source_card"),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF2563EB).copy(alpha = 0.12f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "[${card.citationIndex}]",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    color = Color(0xFF2563EB)
                )
            }
            Text(
                text = card.domain,
                fontFamily = InterFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.5.sp,
                color = secondaryText,
                modifier = Modifier.weight(1f)
            )
            if (card.publishedDate != null) {
                Text(
                    text = card.publishedDate,
                    fontFamily = InterFont,
                    fontSize = 11.sp,
                    color = secondaryText
                )
            }
            if (card.isVerified) {
                Icon(
                    imageVector = Icons.Default.Verified,
                    contentDescription = "Verified source",
                    tint = Color(0xFF10B981),
                    modifier = Modifier.size(14.dp)
                )
            }
        }

        Text(
            text = card.title,
            fontFamily = InterFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.5.sp,
            color = primaryText,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )

        if (card.snippet.isNotBlank()) {
            Text(
                text = card.snippet,
                fontFamily = InterFont,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                color = secondaryText,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ExpandableCitationsDrawer(
    sourceCards: List<StructuredCard.ResearchSourceCard>,
    citations: List<StructuredCitation>
) {
    val tokens = LocalSparkTokens.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    val resolvedSources = remember(sourceCards, citations) {
        if (sourceCards.isNotEmpty()) {
            sourceCards
        } else {
            citations.map {
                StructuredCard.ResearchSourceCard(
                    citationIndex = it.index,
                    title = it.title,
                    url = it.url,
                    domain = it.domain,
                    snippet = it.snippet,
                    publishedDate = it.publishedDate,
                    isVerified = it.verified
                )
            }
        }
    }

    if (resolvedSources.isEmpty()) return

    val cardBg = if (tokens.isDark) Color(0xFF131722) else Color.White
    val borderColor = if (tokens.isDark) Color.White.copy(alpha = 0.12f) else Color(0xFFE5E7EB)
    val primaryText = if (tokens.isDark) Color(0xFFF3F4F6) else Color(0xFF111827)
    val secondaryText = if (tokens.isDark) Color(0xFF9CA3AF) else Color(0xFF6B7280)

    val arrowRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        label = "sources_drawer_arrow"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(cardBg)
            .border(1.dp, borderColor, RoundedCornerShape(14.dp))
            .testTag("citations_expandable_drawer")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .testTag("citations_drawer_header"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = SfChatIcons.Globe,
                    contentDescription = null,
                    tint = Color(0xFF2563EB),
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = "Verified Sources (${resolvedSources.size})",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = primaryText
                )
            }
            Icon(
                imageVector = Icons.Default.KeyboardArrowDown,
                contentDescription = if (expanded) "Hide sources" else "Show sources",
                tint = secondaryText,
                modifier = Modifier
                    .size(18.dp)
                    .graphicsLayer { rotationZ = arrowRotation }
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(tween(200)) + fadeIn(tween(160)),
            exit = shrinkVertically(tween(160)) + fadeOut(tween(120))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                resolvedSources.forEach { src ->
                    ResearchSourceCardUi(card = src)
                }
            }
        }
    }
}

// ============================================================================
// 4. STATISTICS CARD UI (YouTube Channel Growth & KPI Tiles Dashboard — Matches Reference Screenshot 4)
// ============================================================================
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StatisticsCardUi(
    card: StructuredCard.StatisticsCard,
    modifier: Modifier = Modifier
) {
    val tokens = LocalSparkTokens.current
    val cardBg = if (tokens.isDark) Color(0xFF131722) else Color.White
    val borderColor = if (tokens.isDark) Color.White.copy(alpha = 0.12f) else Color(0xFFE5E7EB)
    val primaryText = if (tokens.isDark) Color(0xFFF3F4F6) else Color(0xFF0F172A)
    val secondaryText = if (tokens.isDark) Color(0xFF9CA3AF) else Color(0xFF64748B)
    val greenHighlight = if (tokens.isDark) Color(0xFF34D399) else Color(0xFF15803D)

    val avgDurationMetric = remember(card.metrics) {
        card.metrics.firstOrNull {
            it.key == "avg_view_duration_sec" || it.label.contains("Average view duration", ignoreCase = true)
        }
    }
    val gridMetrics = remember(card.metrics, avgDurationMetric) {
        if (avgDurationMetric != null && card.metrics.size > 2) {
            card.metrics.filterNot { it.key == avgDurationMetric.key }
        } else {
            card.metrics
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = if (tokens.isDark) 0.dp else 2.dp,
                shape = RoundedCornerShape(20.dp),
                ambientColor = Color.Black.copy(alpha = 0.04f),
                spotColor = Color.Black.copy(alpha = 0.06f)
            )
            .clip(RoundedCornerShape(20.dp))
            .background(cardBg)
            .border(1.dp, borderColor, RoundedCornerShape(20.dp))
            .padding(16.dp)
            .testTag("structured_statistics_card"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (card.title.isNotBlank()) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = card.title,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = primaryText
                )
                if (!card.subtitle.isNullOrBlank()) {
                    Text(
                        text = card.subtitle,
                        fontFamily = InterFont,
                        fontSize = 12.5.sp,
                        color = secondaryText
                    )
                }
            }
        }

        // 2x2 KPI Metric Tiles Grid (Matching Reference Screenshot 4)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            maxItemsInEachRow = 2
        ) {
            gridMetrics.forEach { metric ->
                MetricTileItem(
                    metric = metric,
                    isDark = tokens.isDark,
                    primaryText = primaryText,
                    secondaryText = secondaryText,
                    greenHighlight = greenHighlight,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Bottom Summary Row for Average view duration (e.g., "Average view duration    30 sec")
        if (avgDurationMetric != null && !avgDurationMetric.isMissing) {
            HorizontalDivider(
                thickness = 1.dp,
                color = if (tokens.isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFF1F5F9)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp, bottom = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = avgDurationMetric.label,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.5.sp,
                    color = primaryText
                )
                val durationDisplay = avgDurationMetric.formattedValue.ifBlank {
                    val v = avgDurationMetric.value?.toLong() ?: 0L
                    "$v sec"
                }
                Text(
                    text = durationDisplay,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    color = greenHighlight
                )
            }
        }

        // Missing data disclosure notes (Never invent missing statistics)
        if (card.missingDataNotes.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (tokens.isDark) Color.White.copy(alpha = 0.04f) else Color(0xFFF8FAFC))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = "Missing Metrics Notice",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.5.sp,
                    color = secondaryText
                )
                card.missingDataNotes.forEach { note ->
                    Text(
                        text = "• $note",
                        fontFamily = InterFont,
                        fontSize = 11.5.sp,
                        color = secondaryText
                    )
                }
            }
        }
    }
}

@Composable
private fun MetricTileItem(
    metric: ExtractedMetric,
    isDark: Boolean,
    primaryText: Color,
    secondaryText: Color,
    greenHighlight: Color,
    modifier: Modifier = Modifier
) {
    val numberFormat = remember { NumberFormat.getNumberInstance(Locale.US) }
    val formattedValue = remember(metric) {
        if (metric.isMissing || metric.value == null) {
            "Not provided"
        } else if (metric.formattedValue.isNotBlank()) {
            metric.formattedValue
        } else {
            val v = metric.value
            val numStr = if (v % 1.0 == 0.0) {
                numberFormat.format(v.toLong())
            } else {
                String.format(Locale.US, "%.1f", v)
            }
            if (metric.unit == "%") "$numStr%" else if (metric.unit.isNotBlank()) "$numStr ${metric.unit}" else numStr
        }
    }

    val isPercentageOrRate = metric.unit == "%" ||
        metric.key == "ctr_percent" ||
        metric.key == "audience_retention_percent" ||
        formattedValue.endsWith("%")

    val valueColor = when {
        metric.isMissing -> secondaryText
        isPercentageOrRate -> greenHighlight
        else -> primaryText
    }

    val tileBg = if (isDark) Color.White.copy(alpha = 0.06f) else Color(0xFFF4F6F9)

    Column(
        modifier = modifier
            .widthIn(min = 135.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(tileBg)
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = formattedValue,
            fontFamily = InterFont,
            fontWeight = if (metric.isMissing) FontWeight.Medium else FontWeight.Bold,
            fontSize = if (metric.isMissing) 14.sp else 24.sp,
            color = valueColor
        )

        Text(
            text = metric.label,
            fontFamily = InterFont,
            fontWeight = FontWeight.Normal,
            fontSize = 12.5.sp,
            color = secondaryText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

// ============================================================================
// 5. PROGRESS CARD UI (Animated Progress Bar & Step Breakdown)
// ============================================================================
@Composable
fun ProgressCardUi(
    card: StructuredCard.ProgressCard,
    modifier: Modifier = Modifier
) {
    val tokens = LocalSparkTokens.current
    val cardBg = if (tokens.isDark) Color(0xFF131722) else Color.White
    val borderColor = if (tokens.isDark) Color.White.copy(alpha = 0.12f) else Color(0xFFE5E7EB)
    val primaryText = if (tokens.isDark) Color(0xFFF3F4F6) else Color(0xFF111827)
    val secondaryText = if (tokens.isDark) Color(0xFF9CA3AF) else Color(0xFF6B7280)

    val fraction = remember(card.completedSteps, card.totalSteps) {
        if (card.totalSteps <= 0) 1f else (card.completedSteps.toFloat() / card.totalSteps.toFloat()).coerceIn(0f, 1f)
    }
    var animatedTarget by remember { mutableStateOf(0f) }
    LaunchedEffect(fraction) {
        animatedTarget = fraction
    }
    val animatedFraction by animateFloatAsState(
        targetValue = animatedTarget,
        animationSpec = tween(durationMillis = 550, easing = FastOutSlowInEasing),
        label = "progress_card_bar"
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(cardBg)
            .border(1.dp, borderColor, RoundedCornerShape(16.dp))
            .padding(14.dp)
            .testTag("structured_progress_card"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = card.title,
                fontFamily = InterFont,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                color = primaryText
            )
            Text(
                text = "${card.completedSteps}/${card.totalSteps} completed",
                fontFamily = InterFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                color = Color(0xFF10B981)
            )
        }

        // Animated Progress Bar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(7.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(if (tokens.isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFF3F4F6))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(animatedFraction)
                    .height(7.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(Color(0xFF2563EB), Color(0xFF10B981))
                        )
                    )
            )
        }
    }
}

// ============================================================================
// 6. TIMELINE CARD UI (Connected Stage/Process Steps)
// ============================================================================
@Composable
fun TimelineCardUi(
    card: StructuredCard.TimelineCard,
    modifier: Modifier = Modifier
) {
    val tokens = LocalSparkTokens.current
    val cardBg = if (tokens.isDark) Color(0xFF131722) else Color.White
    val borderColor = if (tokens.isDark) Color.White.copy(alpha = 0.12f) else Color(0xFFE5E7EB)
    val primaryText = if (tokens.isDark) Color(0xFFF3F4F6) else Color(0xFF111827)
    val secondaryText = if (tokens.isDark) Color(0xFF9CA3AF) else Color(0xFF6B7280)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(cardBg)
            .border(1.dp, borderColor, RoundedCornerShape(16.dp))
            .padding(14.dp)
            .testTag("structured_timeline_card"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = card.title,
            fontFamily = InterFont,
            fontWeight = FontWeight.Bold,
            fontSize = 14.5.sp,
            color = primaryText
        )

        card.events.forEachIndexed { idx, item ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF2563EB).copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${idx + 1}",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            color = Color(0xFF2563EB)
                        )
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (item.timestampLabel.isNotBlank()) {
                        Text(
                            text = item.timestampLabel,
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp,
                            color = Color(0xFF2563EB)
                        )
                    }
                    Text(
                        text = item.title,
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.5.sp,
                        color = primaryText
                    )
                    if (item.description.isNotBlank()) {
                        Text(
                            text = item.description,
                            fontFamily = InterFont,
                            fontSize = 12.5.sp,
                            lineHeight = 17.sp,
                            color = secondaryText
                        )
                    }
                }
            }
        }
    }
}

// ============================================================================
// 7. CODE CARD UI
// ============================================================================
@Composable
fun CodeCardUi(
    card: StructuredCard.CodeCard,
    modifier: Modifier = Modifier
) {
    val tokens = LocalSparkTokens.current
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1800)
            copied = false
        }
    }

    val cardBg = if (tokens.isDark) Color(0xFF141417) else Color(0xFFF8FAFC)
    val borderColor = if (tokens.isDark) Color(0xFF26262B) else Color(0xFFE5E7EB)
    val primaryText = if (tokens.isDark) Color(0xFFF5F5F7) else Color(0xFF111114)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(cardBg)
            .border(1.dp, borderColor, RoundedCornerShape(14.dp))
            .testTag("structured_code_card")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(if (tokens.isDark) Color(0xFF1C1C20) else Color(0xFFF5F5F7))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = card.title,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                color = primaryText
            )
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.White)
                    .border(1.dp, Color(0xFFE5E7EB), RoundedCornerShape(8.dp))
                    .clickable {
                        clipboard.setText(AnnotatedString(card.code))
                        copied = true
                    }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = if (copied) Icons.Default.Check else Icons.Default.ContentCopy,
                    contentDescription = "Copy code",
                    tint = if (copied) Color(0xFF10B981) else Color(0xFF111827),
                    modifier = Modifier.size(12.dp)
                )
                Text(
                    text = if (copied) "Copied" else "Copy",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                    color = if (copied) Color(0xFF10B981) else Color(0xFF111827)
                )
            }
        }
        Text(
            text = card.code,
            fontFamily = FontFamily.Monospace,
            fontSize = 12.5.sp,
            lineHeight = 18.sp,
            color = primaryText,
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(12.dp)
        )
    }
}

// ============================================================================
// 8. INFORMATION CARD UI (Overall Performance Status Pills — Matches Reference Screenshot 1)
// ============================================================================
@Composable
fun InformationCardUi(
    card: StructuredCard.InformationCard,
    modifier: Modifier = Modifier
) {
    val tokens = LocalSparkTokens.current
    val cardBg = if (tokens.isDark) Color(0xFF131722) else Color.White
    val borderColor = if (tokens.isDark) Color.White.copy(alpha = 0.12f) else Color(0xFFE5E7EB)
    val primaryText = if (tokens.isDark) Color(0xFFF3F4F6) else Color(0xFF0F172A)
    val secondaryText = if (tokens.isDark) Color(0xFF9CA3AF) else Color(0xFF64748B)

    val isPerformanceVerdict = card.category.equals("performance_verdict", ignoreCase = true) ||
        card.title.equals("Overall performance", ignoreCase = true) ||
        card.keyPoints.any { it.contains("|") }

    if (isPerformanceVerdict) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .shadow(
                    elevation = if (tokens.isDark) 0.dp else 2.dp,
                    shape = RoundedCornerShape(20.dp),
                    ambientColor = Color.Black.copy(alpha = 0.04f),
                    spotColor = Color.Black.copy(alpha = 0.06f)
                )
                .clip(RoundedCornerShape(20.dp))
                .background(cardBg)
                .border(1.dp, borderColor, RoundedCornerShape(20.dp))
                .padding(horizontal = 18.dp, vertical = 18.dp)
                .testTag("structured_information_card"),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = card.title,
                fontFamily = InterFont,
                fontWeight = FontWeight.Bold,
                fontSize = 19.sp,
                color = primaryText
            )

            card.keyPoints.forEach { rawRow ->
                val parts = rawRow.split("|").map { it.trim() }
                val metricLabel = parts.getOrNull(0) ?: rawRow
                val badgeLabel = parts.getOrNull(1) ?: "Good"
                val tone = parts.getOrNull(2)?.lowercase() ?: if (
                    badgeLabel.contains("Need", ignoreCase = true) ||
                    badgeLabel.contains("Low", ignoreCase = true)
                ) "warning" else "positive"

                val (pillBg, pillText) = if (tone == "warning") {
                    (if (tokens.isDark) Color(0xFF9A3412).copy(alpha = 0.28f) else Color(0xFFFFEDD5)) to
                        (if (tokens.isDark) Color(0xFFFDBA74) else Color(0xFF9A3412))
                } else {
                    (if (tokens.isDark) Color(0xFF15803D).copy(alpha = 0.26f) else Color(0xFFDCFCE7)) to
                        (if (tokens.isDark) Color(0xFF86EFAC) else Color(0xFF15803D))
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = metricLabel,
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Normal,
                        fontSize = 15.5.sp,
                        color = primaryText
                    )

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(pillBg)
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = badgeLabel,
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.5.sp,
                            color = pillText
                        )
                    }
                }
            }
        }
        return
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = if (tokens.isDark) 0.dp else 2.dp,
                shape = RoundedCornerShape(16.dp),
                ambientColor = Color.Black.copy(alpha = 0.04f),
                spotColor = Color.Black.copy(alpha = 0.06f)
            )
            .clip(RoundedCornerShape(16.dp))
            .background(cardBg)
            .border(1.dp, borderColor, RoundedCornerShape(16.dp))
            .padding(14.dp)
            .testTag("structured_information_card"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Info,
                contentDescription = null,
                tint = Color(0xFF2563EB),
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = card.title,
                fontFamily = InterFont,
                fontWeight = FontWeight.Bold,
                fontSize = 14.5.sp,
                color = primaryText
            )
        }

        if (card.summary.isNotBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (tokens.isDark) Color(0xFF1C1C20) else Color(0xFFF5F5F7))
                    .border(1.dp, borderColor, RoundedCornerShape(10.dp))
                    .padding(10.dp)
            ) {
                Text(
                    text = card.summary,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = primaryText
                )
            }
        }

        card.keyPoints.forEach { point ->
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .padding(top = 6.dp)
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF2563EB))
                )
                Text(
                    text = point,
                    fontFamily = InterFont,
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp,
                    color = secondaryText
                )
            }
        }
    }
}

// ============================================================================
// 9. RECOMMENDATION CARD UI
// ============================================================================
@Composable
fun RecommendationCardUi(
    card: StructuredCard.RecommendationCard,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val tokens = LocalSparkTokens.current
    val cardBg = if (tokens.isDark) Color(0xFF131722) else Color.White
    val borderColor = if (tokens.isDark) Color(0xFF2563EB).copy(alpha = 0.35f) else Color(0xFFBFDBFE)
    val primaryText = if (tokens.isDark) Color(0xFFF3F4F6) else Color(0xFF111827)
    val secondaryText = if (tokens.isDark) Color(0xFF9CA3AF) else Color(0xFF6B7280)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(cardBg)
            .border(1.dp, borderColor, RoundedCornerShape(16.dp))
            .padding(14.dp)
            .testTag("structured_recommendation_card"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = Color(0xFF2563EB),
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = card.title.uppercase(),
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    color = Color(0xFF2563EB)
                )
            }

            if (!card.priceOrBadge.isNullOrBlank()) {
                Text(
                    text = card.priceOrBadge,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    color = primaryText
                )
            }
        }

        Text(
            text = card.recommendedOption,
            fontFamily = InterFont,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
            color = primaryText
        )

        if (card.rationale.isNotBlank()) {
            Text(
                text = card.rationale,
                fontFamily = InterFont,
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
                color = secondaryText
            )
        }

        if (!card.sourceUrl.isNullOrBlank()) {
            Row(
                modifier = Modifier
                    .padding(top = 4.dp)
                    .clickable {
                        try {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(card.sourceUrl)))
                        } catch (_: Exception) {
                        }
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "Open source page",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    color = Color(0xFF2563EB)
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                    contentDescription = null,
                    tint = Color(0xFF2563EB),
                    modifier = Modifier.size(13.dp)
                )
            }
        }
    }
}

// ============================================================================
// 10. CHART CARD UI (Supports 3 Reference Styles: Progress List, Retention Line Chart, Vertical Bar Chart)
// ============================================================================
@Composable
fun ChartCardUi(
    card: StructuredCard.ChartCard,
    modifier: Modifier = Modifier
) {
    when (card.chartType.lowercase()) {
        "progress_list" -> TrafficSourcesProgressChartCard(card = card, modifier = modifier)
        "line" -> AudienceRetentionLineChartCard(card = card, modifier = modifier)
        else -> VerticalRoundedBarChartCard(card = card, modifier = modifier)
    }
}

/**
 * Matches Reference Screenshot 4 ("Traffic Sources Analysis"):
 * Clean rounded white card, bold source name on left, bold percentage on right,
 * and full-width rounded progress track with distinct indigo/royal-blue/periwinkle/purple fill bars.
 */
@Composable
private fun TrafficSourcesProgressChartCard(
    card: StructuredCard.ChartCard,
    modifier: Modifier = Modifier
) {
    val tokens = LocalSparkTokens.current
    val cardBg = if (tokens.isDark) Color(0xFF131722) else Color.White
    val borderColor = if (tokens.isDark) Color.White.copy(alpha = 0.12f) else Color(0xFFE5E7EB)
    val primaryText = if (tokens.isDark) Color(0xFFF3F4F6) else Color(0xFF0F172A)
    val trackBg = if (tokens.isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFEDF0F5)

    var animateBars by remember { mutableStateOf(false) }
    LaunchedEffect(card) { animateBars = true }
    val barProgress by animateFloatAsState(
        targetValue = if (animateBars) 1f else 0f,
        animationSpec = tween(durationMillis = 600, easing = FastOutSlowInEasing),
        label = "traffic_sources_progress"
    )

    val barPalette = remember {
        listOf(
            Color(0xFF1E1B4B), // Deep navy-indigo (YouTube Search)
            Color(0xFF3B49DF), // Royal indigo-blue (Channel Pages)
            Color(0xFF818CF8), // Soft periwinkle (Browse Features)
            Color(0xFF9333EA), // Vivid purple (Suggested Videos)
            Color(0xFF2563EB)
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = if (tokens.isDark) 0.dp else 2.dp,
                shape = RoundedCornerShape(20.dp),
                ambientColor = Color.Black.copy(alpha = 0.04f),
                spotColor = Color.Black.copy(alpha = 0.06f)
            )
            .clip(RoundedCornerShape(20.dp))
            .background(cardBg)
            .border(1.dp, borderColor, RoundedCornerShape(20.dp))
            .padding(horizontal = 18.dp, vertical = 18.dp)
            .testTag("structured_chart_card"),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        card.labels.zip(card.values).forEachIndexed { idx, (label, value) ->
            val pctFraction = ((value / 100.0).toFloat().coerceIn(0.03f, 1f)) * barProgress
            val barColor = barPalette[idx % barPalette.size]
            val formattedPct = if (value % 1.0 == 0.0) {
                "${value.toInt()}%"
            } else {
                String.format(Locale.US, "%.1f%%", value)
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = label,
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.5.sp,
                        color = primaryText
                    )
                    Text(
                        text = formattedPct,
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        color = primaryText
                    )
                }

                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(trackBg)
                ) {
                    drawRoundRect(
                        color = barColor,
                        topLeft = Offset.Zero,
                        size = Size(width = size.width * pctFraction, height = size.height),
                        cornerRadius = CornerRadius(size.height / 2f, size.height / 2f)
                    )
                }
            }
        }
    }
}

/**
 * Matches Reference Screenshot 2 ("Audience retention"):
 * Header with "Audience retention" + green pill badge (e.g. "88.9%"),
 * large green hero duration ("0:30"), subtitle "Average view duration · Lifetime",
 * left blue vertical indicator bar ("Retention 68%"), and smooth blue cubic-bezier Line Chart.
 */
@Composable
private fun AudienceRetentionLineChartCard(
    card: StructuredCard.ChartCard,
    modifier: Modifier = Modifier
) {
    val tokens = LocalSparkTokens.current
    val cardBg = if (tokens.isDark) Color(0xFF131722) else Color.White
    val borderColor = if (tokens.isDark) Color.White.copy(alpha = 0.12f) else Color(0xFFE5E7EB)
    val primaryText = if (tokens.isDark) Color(0xFFF3F4F6) else Color(0xFF0F172A)
    val secondaryText = if (tokens.isDark) Color(0xFF9CA3AF) else Color(0xFF64748B)
    val greenHero = if (tokens.isDark) Color(0xFF34D399) else Color(0xFF15803D)
    val pillBg = if (tokens.isDark) Color(0xFF15803D).copy(alpha = 0.25f) else Color(0xFFDCFCE7)
    val lineBlue = Color(0xFF2563EB)

    // Parse unit metadata: "%|88.9%|0:30|68%"
    val metaParts = remember(card.unit) { card.unit.split("|") }
    val retentionBadgeText = metaParts.getOrNull(1)?.takeIf { it.isNotBlank() }
        ?: card.values.getOrNull(1)?.let { String.format(Locale.US, "%.1f%%", it) }
        ?: "88.9%"
    val durationHeroText = metaParts.getOrNull(2)?.takeIf { it.isNotBlank() } ?: "0:30"
    val endRetentionText = metaParts.getOrNull(3)?.takeIf { it.isNotBlank() }
        ?: card.values.lastOrNull()?.let { "${it.toInt()}%" }
        ?: "68%"

    Column(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = if (tokens.isDark) 0.dp else 2.dp,
                shape = RoundedCornerShape(20.dp),
                ambientColor = Color.Black.copy(alpha = 0.04f),
                spotColor = Color.Black.copy(alpha = 0.06f)
            )
            .clip(RoundedCornerShape(20.dp))
            .background(cardBg)
            .border(1.dp, borderColor, RoundedCornerShape(20.dp))
            .padding(horizontal = 18.dp, vertical = 18.dp)
            .testTag("structured_chart_card"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header row: "Audience retention" + green badge "88.9%"
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = card.title,
                fontFamily = InterFont,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                color = primaryText
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(pillBg)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = retentionBadgeText,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.5.sp,
                    color = greenHero
                )
            }
        }

        // Large green hero duration ("0:30")
        Text(
            text = durationHeroText,
            fontFamily = InterFont,
            fontWeight = FontWeight.Bold,
            fontSize = 28.sp,
            color = greenHero
        )

        Text(
            text = "Average view duration · Lifetime",
            fontFamily = InterFont,
            fontSize = 12.5.sp,
            color = secondaryText
        )

        Text(
            text = "Approximate visual reading of the retention graph in your screenshot.",
            fontFamily = InterFont,
            fontSize = 13.5.sp,
            lineHeight = 19.sp,
            color = secondaryText
        )

        // Left blue vertical indicator bar: "| Retention \n 68%"
        Row(
            modifier = Modifier.padding(top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(34.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(lineBlue)
            )
            Column {
                Text(
                    text = "Retention",
                    fontFamily = InterFont,
                    fontSize = 12.sp,
                    color = secondaryText
                )
                Text(
                    text = endRetentionText,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.5.sp,
                    color = primaryText
                )
            }
        }

        // Smooth Blue Line Chart with 100% -> 0% Y-axis, dashed grid lines, End vertical marker + dot
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp)
                .padding(top = 6.dp)
        ) {
            val points = if (card.values.size >= 2) card.values else listOf(100.0, 92.0, 90.0, 68.0)
            val gridColor = if (tokens.isDark) Color.White.copy(alpha = 0.10f) else Color(0xFFE5E7EB)
            val endMarkerColor = if (tokens.isDark) Color.White.copy(alpha = 0.45f) else Color(0xFF475569)

            // "End" label above top-right of chart
            Text(
                text = "End",
                fontFamily = InterFont,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                color = primaryText,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 2.dp)
            )

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 20.dp, bottom = 22.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Y-axis labels (100% ... 0%)
                Column(
                    modifier = Modifier
                        .width(42.dp)
                        .fillMaxSize(),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.End
                ) {
                    Text(
                        text = "100%",
                        fontFamily = InterFont,
                        fontSize = 11.5.sp,
                        color = secondaryText,
                        modifier = Modifier.padding(end = 6.dp)
                    )
                    Text(
                        text = "0%",
                        fontFamily = InterFont,
                        fontSize = 11.5.sp,
                        color = secondaryText,
                        modifier = Modifier.padding(end = 6.dp)
                    )
                }

                // Line Chart Canvas
                Canvas(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                ) {
                    val w = size.width
                    val h = size.height
                    val dashEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)

                    // 4 horizontal grid lines (top, 33%, 66%, bottom)
                    for (i in 0..3) {
                        val y = h * (i / 3f)
                        drawLine(
                            color = gridColor,
                            start = Offset(0f, y),
                            end = Offset(w, y),
                            strokeWidth = 1.dp.toPx(),
                            pathEffect = if (i in 1..2) dashEffect else null
                        )
                    }

                    // Right vertical "End" line
                    drawLine(
                        color = endMarkerColor,
                        start = Offset(w, 0f),
                        end = Offset(w, h),
                        strokeWidth = 1.3.dp.toPx()
                    )

                    // Compute curve coordinates
                    val coords = points.mapIndexed { idx, v ->
                        val x = w * (idx.toFloat() / (points.size - 1).coerceAtLeast(1))
                        val normalizedY = (1f - (v.toFloat() / 100f).coerceIn(0f, 1f)) * h
                        Offset(x, normalizedY)
                    }

                    // Smooth cubic bezier path
                    val path = Path().apply {
                        moveTo(coords.first().x, coords.first().y)
                        for (i in 0 until coords.size - 1) {
                            val p0 = coords[i]
                            val p1 = coords[i + 1]
                            val controlX1 = p0.x + (p1.x - p0.x) * 0.45f
                            val controlX2 = p0.x + (p1.x - p0.x) * 0.55f
                            cubicTo(controlX1, p0.y, controlX2, p1.y, p1.x, p1.y)
                        }
                    }

                    drawPath(
                        path = path,
                        color = lineBlue,
                        style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round)
                    )

                    // End blue dot with white halo
                    val lastPt = coords.last()
                    drawCircle(
                        color = cardBg,
                        radius = 6.dp.toPx(),
                        center = lastPt
                    )
                    drawCircle(
                        color = lineBlue,
                        radius = 4.5.dp.toPx(),
                        center = lastPt
                    )
                }
            }

            // X-axis labels (Start ... End)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .padding(start = 42.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Start",
                    fontFamily = InterFont,
                    fontSize = 11.5.sp,
                    color = secondaryText
                )
                Text(
                    text = "End",
                    fontFamily = InterFont,
                    fontSize = 11.5.sp,
                    color = secondaryText
                )
            }
        }
    }
}

/**
 * Matches Reference Screenshot 3 ("Impressions vs Views vs CTR"):
 * Clean vertical rounded royal-blue bar chart with left Y-axis ticks (0, 30, 60, 90, 120),
 * dashed horizontal grid lines, bold numeric values (110, 18, 30) on top of each bar,
 * and X-axis category labels below.
 */
@Composable
private fun VerticalRoundedBarChartCard(
    card: StructuredCard.ChartCard,
    modifier: Modifier = Modifier
) {
    val tokens = LocalSparkTokens.current
    val cardBg = if (tokens.isDark) Color(0xFF131722) else Color.White
    val borderColor = if (tokens.isDark) Color.White.copy(alpha = 0.12f) else Color(0xFFE5E7EB)
    val primaryText = if (tokens.isDark) Color(0xFFF3F4F6) else Color(0xFF0F172A)
    val secondaryText = if (tokens.isDark) Color(0xFF9CA3AF) else Color(0xFF64748B)
    val royalBlue = Color(0xFF2563EB)

    val rawMax = remember(card.values) { (card.values.maxOrNull() ?: 100.0).coerceAtLeast(10.0) }
    // Compute a clean Y-axis ceiling divisible by 4 (e.g., 120 for max=110)
    val axisMax = remember(rawMax) {
        val step = kotlin.math.ceil(rawMax / 4.0 / 10.0) * 10.0
        (step * 4.0).coerceAtLeast(40.0)
    }

    var animateBars by remember { mutableStateOf(false) }
    LaunchedEffect(card) { animateBars = true }
    val barProgress by animateFloatAsState(
        targetValue = if (animateBars) 1f else 0f,
        animationSpec = tween(durationMillis = 600, easing = FastOutSlowInEasing),
        label = "vertical_bar_chart_progress"
    )
    val numberFormat = remember { NumberFormat.getNumberInstance(Locale.US) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = if (tokens.isDark) 0.dp else 2.dp,
                shape = RoundedCornerShape(20.dp),
                ambientColor = Color.Black.copy(alpha = 0.04f),
                spotColor = Color.Black.copy(alpha = 0.06f)
            )
            .clip(RoundedCornerShape(20.dp))
            .background(cardBg)
            .border(1.dp, borderColor, RoundedCornerShape(20.dp))
            .padding(horizontal = 16.dp, vertical = 18.dp)
            .testTag("structured_chart_card"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (card.title.isNotBlank()) {
            Text(
                text = card.title,
                fontFamily = InterFont,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                color = primaryText
            )
        }

        val chartHeight = 200.dp
        val gridColor = if (tokens.isDark) Color.White.copy(alpha = 0.10f) else Color(0xFFE5E7EB)
        val baselineColor = if (tokens.isDark) Color.White.copy(alpha = 0.30f) else Color(0xFF64748B)

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(chartHeight),
            verticalAlignment = Alignment.Bottom
        ) {
            // Left Y-axis ticks (e.g., 120, 90, 60, 30, 0)
            Column(
                modifier = Modifier
                    .width(36.dp)
                    .fillMaxSize()
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.End
            ) {
                for (i in 4 downTo 0) {
                    val tickVal = ((axisMax / 4.0) * i).toLong()
                    Text(
                        text = numberFormat.format(tickVal),
                        fontFamily = InterFont,
                        fontSize = 11.5.sp,
                        color = secondaryText,
                        modifier = Modifier.padding(end = 6.dp)
                    )
                }
            }

            // Plot area with horizontal dashed grid lines + vertical rounded blue bars
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize()
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = 24.dp)
                ) {
                    val dashEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)
                    for (i in 0..4) {
                        val y = size.height * (i / 4f)
                        val isBottom = i == 4
                        drawLine(
                            color = if (isBottom) baselineColor else gridColor,
                            start = Offset(0f, y),
                            end = Offset(size.width, y),
                            strokeWidth = if (isBottom) 1.2.dp.toPx() else 1.dp.toPx(),
                            pathEffect = if (isBottom) null else dashEffect
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.Bottom
                ) {
                    card.labels.zip(card.values).forEach { (label, value) ->
                        val heightFraction = ((value / axisMax).toFloat() * barProgress).coerceIn(0.04f, 1f)
                        val formattedVal = if (value % 1.0 == 0.0) {
                            numberFormat.format(value.toLong())
                        } else {
                            String.format(Locale.US, "%.1f", value)
                        }

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Bottom
                        ) {
                            // Plot column (value label sits right above the rounded blue bar)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                contentAlignment = Alignment.BottomCenter
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Bottom
                                ) {
                                    Text(
                                        text = formattedVal,
                                        fontFamily = InterFont,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.5.sp,
                                        color = primaryText,
                                        modifier = Modifier.padding(bottom = 4.dp)
                                    )
                                    Box(
                                        modifier = Modifier
                                            .width(68.dp)
                                            .height(145.dp * heightFraction)
                                            .clip(RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp))
                                            .background(royalBlue)
                                    )
                                }
                            }

                            // X-axis label below baseline
                            Box(
                                modifier = Modifier
                                    .height(24.dp)
                                    .padding(top = 6.dp),
                                contentAlignment = Alignment.TopCenter
                            ) {
                                Text(
                                    text = label,
                                    fontFamily = InterFont,
                                    fontSize = 11.5.sp,
                                    color = primaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// ============================================================================
// 11. CONTACT CALL ACTION CARD (Jarvis ACTION_DIAL + Disambiguation)
// ============================================================================
@Composable
fun CallActionCardUi(
    card: StructuredCard.CallActionCard,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val tokens = LocalSparkTokens.current
    val cardBg = if (tokens.isDark) Color(0xFF131722) else Color.White
    val borderColor = if (tokens.isDark) Color.White.copy(alpha = 0.12f) else Color(0xFFE5E5EA)
    val primaryText = if (tokens.isDark) Color(0xFFF3F4F6) else Color(0xFF111111)
    val secondaryText = if (tokens.isDark) Color(0xFF9CA3AF) else Color(0xFF737780)
    val surfacePillBg = if (tokens.isDark) Color(0xFF1F2433) else Color(0xFFF5F5F7)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = 2.dp,
                shape = RoundedCornerShape(24.dp),
                ambientColor = Color.Black.copy(alpha = 0.04f),
                spotColor = Color.Black.copy(alpha = 0.06f)
            )
            .clip(RoundedCornerShape(24.dp))
            .background(cardBg)
            .border(0.75.dp, borderColor, RoundedCornerShape(24.dp))
            .padding(16.dp)
            .testTag("call_action_card"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF007AFF).copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Phone,
                    contentDescription = "Phone call",
                    tint = Color(0xFF007AFF),
                    modifier = Modifier.size(20.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = card.title,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = primaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (card.subtitle.isNotBlank()) {
                    Text(
                        text = card.subtitle,
                        fontFamily = InterFont,
                        fontSize = 13.sp,
                        color = secondaryText,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        if (card.candidates.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                card.candidates.forEach { candidate ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(surfacePillBg)
                            .clickable {
                                com.example.util.SparkHaptics.tick(context)
                                com.example.data.customize.SparkContactsResolver.launchDialer(
                                    context,
                                    candidate.phoneNumber
                                )
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = candidate.displayName,
                                fontFamily = InterFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                color = primaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = candidate.phoneNumber,
                                fontFamily = InterFont,
                                fontSize = 12.5.sp,
                                color = secondaryText
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (tokens.isDark) Color.White else Color(0xFF111111))
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = "Call",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                color = if (tokens.isDark) Color(0xFF111111) else Color.White
                            )
                        }
                    }
                }
            }
        } else if (card.phoneNumber.isNotBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(surfacePillBg)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = card.contactName.ifBlank { "Phone Number" },
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        color = primaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = card.phoneNumber,
                        fontFamily = InterFont,
                        fontSize = 13.sp,
                        color = secondaryText
                    )
                }

                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (tokens.isDark) Color.White else Color(0xFF111111))
                        .clickable {
                            com.example.util.SparkHaptics.tick(context)
                            com.example.data.customize.SparkContactsResolver.launchDialer(
                                context,
                                card.phoneNumber
                            )
                        }
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                        .testTag("call_action_dial_button")
                ) {
                    Text(
                        text = "Call now",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = if (tokens.isDark) Color(0xFF111111) else Color.White
                    )
                }
            }
        }
    }
}

// ============================================================================
// 11. DEVICE CONTROL CARD UI (Phone Control Status, Grant, Retry, Uninstall Confirm, Contact Pick)
// ============================================================================
@Composable
fun DeviceControlCardUi(
    card: StructuredCard.DeviceControlCard,
    onActionPrompt: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val tokens = LocalSparkTokens.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val hasActivityResultRegistry = LocalActivityResultRegistryOwner.current != null

    val cardBg = if (tokens.isDark) Color(0xFF131722) else Color.White
    val borderColor = if (tokens.isDark) Color.White.copy(alpha = 0.12f) else Color(0xFFE5E5EA)
    val primaryText = if (tokens.isDark) Color(0xFFF3F4F6) else Color(0xFF111111)
    val secondaryText = if (tokens.isDark) Color(0xFF9CA3AF) else Color(0xFF737780)
    val surfacePillBg = if (tokens.isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFF5F5F7)

    fun isMissingPermNowGranted(): Boolean {
        return when (card.missingPermissionWireId) {
            "call_phone" -> com.example.device.DeviceCapabilityRegistry.hasPermission(
                context,
                Manifest.permission.CALL_PHONE
            )
            "read_contacts" -> com.example.device.DeviceCapabilityRegistry.hasPermission(
                context,
                Manifest.permission.READ_CONTACTS
            )
            "write_settings" -> com.example.device.DeviceCapabilityRegistry.canWriteSystemSettings(context)
            "notification_policy" -> com.example.device.DeviceCapabilityRegistry.hasNotificationPolicyAccess(context)
            "accessibility_service" -> com.example.device.SparkDeviceControlAccessibilityService.isServiceEnabled(context)
            else -> false
        }
    }

    var permissionNowGranted by remember(card.missingPermissionWireId, card.featureId, card.originalCommand) {
        mutableStateOf(
            card.missingPermissionWireId != "none" && isMissingPermNowGranted()
        )
    }
    var showAccessibilityDisclosure by remember { mutableStateOf(false) }
    var uninstallDismissed by rememberSaveable(card.uninstallPackageName) { mutableStateOf(false) }
    var uninstallConfirmedSent by rememberSaveable(card.uninstallPackageName) { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner, card.missingPermissionWireId) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && card.missingPermissionWireId != "none") {
                com.example.device.DeviceCapabilityRegistry.refreshAll(context)
                permissionNowGranted = isMissingPermNowGranted()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val hasMissingPermission = card.missingPermissionWireId != "none" && !permissionNowGranted
    val showRetryPill = card.missingPermissionWireId != "none" &&
        permissionNowGranted &&
        card.originalCommand.isNotBlank() &&
        onActionPrompt != null

    val badgeBg = when {
        permissionNowGranted -> Color(0xFF34C759).copy(alpha = 0.14f)
        card.isSuccess -> Color(0xFF34C759).copy(alpha = 0.14f)
        hasMissingPermission -> Color(0xFF007AFF).copy(alpha = 0.12f)
        else -> Color(0xFFFF9500).copy(alpha = 0.14f)
    }
    val badgeFg = when {
        permissionNowGranted -> Color(0xFF1F9D48)
        card.isSuccess -> Color(0xFF1F9D48)
        hasMissingPermission -> Color(0xFF007AFF)
        else -> Color(0xFFD97706)
    }
    val badgeText = when {
        showRetryPill -> "Permission ready"
        card.verifiedStateText.isNotBlank() -> card.verifiedStateText
        card.isSuccess -> "Done"
        hasMissingPermission -> "Permission needed"
        else -> "Not completed"
    }

    fun openFallbackAppSettings() {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}")
        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        context.startActivity(intent)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .shadow(2.dp, RoundedCornerShape(22.dp))
            .clip(RoundedCornerShape(22.dp))
            .background(cardBg)
            .border(0.75.dp, borderColor, RoundedCornerShape(22.dp))
            .padding(16.dp)
            .testTag("device_control_card_${card.featureId}"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(badgeBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (card.featureId == "call") Icons.Filled.Phone else Icons.Filled.Memory,
                    contentDescription = card.title,
                    tint = badgeFg,
                    modifier = Modifier.size(19.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = card.title,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = primaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (card.actionSummary.isNotBlank()) {
                    Text(
                        text = card.actionSummary,
                        fontFamily = InterFont,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        color = secondaryText,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(badgeBg)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = badgeText,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.5.sp,
                    color = badgeFg,
                    maxLines = 1
                )
            }
        }

        // Permission Grant or post-grant Retry action
        if (hasMissingPermission) {
            when (card.missingPermissionWireId) {
                "call_phone", "read_contacts" -> {
                    val runtimePerm = if (card.missingPermissionWireId == "call_phone") {
                        Manifest.permission.CALL_PHONE
                    } else {
                        Manifest.permission.READ_CONTACTS
                    }
                    if (hasActivityResultRegistry) {
                        val launcher = rememberLauncherForActivityResult(
                            contract = ActivityResultContracts.RequestPermission()
                        ) { granted ->
                            com.example.device.DeviceCapabilityRegistry.refreshAll(context)
                            permissionNowGranted = granted || isMissingPermNowGranted()
                        }
                        DeviceControlPrimaryPillButton(
                            label = card.permissionButtonLabel.ifBlank { "Grant" },
                            isDark = tokens.isDark,
                            testTag = "device_control_grant_button",
                            onClick = {
                                com.example.util.SparkHaptics.tick(context)
                                launcher.launch(runtimePerm)
                            }
                        )
                    } else {
                        DeviceControlPrimaryPillButton(
                            label = card.permissionButtonLabel.ifBlank { "Grant" },
                            isDark = tokens.isDark,
                            testTag = "device_control_grant_button",
                            onClick = {
                                com.example.util.SparkHaptics.tick(context)
                                openFallbackAppSettings()
                            }
                        )
                    }
                }
                "write_settings" -> {
                    DeviceControlPrimaryPillButton(
                        label = card.permissionButtonLabel.ifBlank { "Grant Modify Settings" },
                        isDark = tokens.isDark,
                        testTag = "device_control_grant_button",
                        onClick = {
                            com.example.util.SparkHaptics.tick(context)
                            com.example.device.DeviceCapabilityRegistry.openWriteSettingsScreen(context)
                        }
                    )
                }
                "notification_policy" -> {
                    DeviceControlPrimaryPillButton(
                        label = card.permissionButtonLabel.ifBlank { "Grant Do Not Disturb" },
                        isDark = tokens.isDark,
                        testTag = "device_control_grant_button",
                        onClick = {
                            com.example.util.SparkHaptics.tick(context)
                            com.example.device.DeviceCapabilityRegistry.openNotificationPolicySettings(context)
                        }
                    )
                }
                "accessibility_service" -> {
                    DeviceControlPrimaryPillButton(
                        label = card.permissionButtonLabel.ifBlank { "Enable Accessibility" },
                        isDark = tokens.isDark,
                        testTag = "device_control_grant_button",
                        onClick = {
                            com.example.util.SparkHaptics.tick(context)
                            showAccessibilityDisclosure = true
                        }
                    )
                }
            }
        } else if (showRetryPill) {
            DeviceControlPrimaryPillButton(
                label = "Retry",
                isDark = tokens.isDark,
                testTag = "device_control_retry_button",
                onClick = {
                    com.example.util.SparkHaptics.tick(context)
                    com.example.device.DeviceCapabilityRegistry.clearPendingRetry()
                    onActionPrompt?.invoke(card.originalCommand)
                }
            )
        }

        // Uninstall explicit confirmation buttons
        if (card.needsUninstallConfirm && !uninstallDismissed && !uninstallConfirmedSent && onActionPrompt != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(CircleShape)
                        .background(if (tokens.isDark) Color.White else Color(0xFF111111))
                        .clickable {
                            com.example.util.SparkHaptics.tick(context)
                            uninstallConfirmedSent = true
                            val appLabel = card.uninstallAppName.ifBlank { card.uninstallPackageName }
                            onActionPrompt(
                                "Yes, confirm uninstall $appLabel (${card.uninstallPackageName})"
                            )
                        }
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .testTag("device_control_confirm_uninstall"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Confirm uninstall",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = if (tokens.isDark) Color(0xFF111111) else Color.White,
                        maxLines = 1
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(0.75f)
                        .clip(CircleShape)
                        .background(surfacePillBg)
                        .clickable {
                            com.example.util.SparkHaptics.tick(context)
                            uninstallDismissed = true
                        }
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .testTag("device_control_cancel_uninstall"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Cancel",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = primaryText,
                        maxLines = 1
                    )
                }
            }
        }

        // Call disambiguation candidate rows
        if (card.contactCandidates.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                card.contactCandidates.forEach { candidate ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(surfacePillBg)
                            .clickable {
                                com.example.util.SparkHaptics.tick(context)
                                val hasCallPerm = com.example.device.DeviceCapabilityRegistry.hasPermission(
                                    context,
                                    Manifest.permission.CALL_PHONE
                                )
                                val cleanNumber = com.example.data.customize.SparkContactsResolver
                                    .sanitizeDialNumber(candidate.phoneNumber)
                                if (hasCallPerm && cleanNumber.length >= 3) {
                                    try {
                                        val callIntent = Intent(Intent.ACTION_CALL, Uri.parse("tel:$cleanNumber")).apply {
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                        context.startActivity(callIntent)
                                    } catch (_: SecurityException) {
                                        com.example.data.customize.SparkContactsResolver.launchDialer(
                                            context,
                                            candidate.phoneNumber
                                        )
                                    }
                                } else {
                                    com.example.data.customize.SparkContactsResolver.launchDialer(
                                        context,
                                        candidate.phoneNumber
                                    )
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = candidate.displayName,
                                fontFamily = InterFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                color = primaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = candidate.phoneNumber,
                                fontFamily = InterFont,
                                fontSize = 12.5.sp,
                                color = secondaryText
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (tokens.isDark) Color.White else Color(0xFF111111))
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = "Call",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                color = if (tokens.isDark) Color(0xFF111111) else Color.White
                            )
                        }
                    }
                }
            }
        }

        // Step 6C: Reversible Undo chip or honest "Can't undo" tag
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        var undoCompleted by rememberSaveable(card.activityEntryId) { mutableStateOf(false) }
        var undoResultMessage by rememberSaveable(card.activityEntryId) { mutableStateOf("") }
        var undoInFlight by remember { mutableStateOf(false) }

        if (card.isSuccess && !hasMissingPermission && !card.needsUninstallConfirm) {
            if (undoCompleted) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(surfacePillBg)
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag("device_control_undone_banner_${card.featureId}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = undoResultMessage.ifBlank { "Action undone and previous state restored." },
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.5.sp,
                        color = primaryText,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "Undone",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.5.sp,
                        color = Color(0xFF1F9D48)
                    )
                }
            } else if (card.canUndo && card.activityEntryId.isNotBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (undoResultMessage.isNotBlank()) undoResultMessage else "Previous state saved",
                        fontFamily = InterFont,
                        fontSize = 12.sp,
                        color = secondaryText,
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(surfacePillBg)
                            .border(0.75.dp, borderColor, CircleShape)
                            .clickable(enabled = !undoInFlight) {
                                com.example.util.SparkHaptics.tick(context)
                                undoInFlight = true
                                scope.launch {
                                    val res = com.example.data.customize.SparkActivityLogManager.performUndo(
                                        context = context,
                                        entryId = card.activityEntryId
                                    )
                                    undoInFlight = false
                                    undoResultMessage = res.message
                                    if (res.success) {
                                        undoCompleted = true
                                    }
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                            .testTag("device_control_undo_chip_${card.featureId}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (undoInFlight) "Undoing…" else "Undo",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.5.sp,
                            color = primaryText
                        )
                    }
                }
            } else if (card.cannotUndoReason.isNotBlank() && card.featureId in setOf("call", "uninstall_app")) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.End
                ) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(surfacePillBg)
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                            .testTag("device_control_cannot_undo_${card.featureId}")
                    ) {
                        Text(
                            text = "Can't undo",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 11.sp,
                            color = secondaryText
                        )
                    }
                }
            }
        }
    }

    if (showAccessibilityDisclosure) {
        com.example.ui.screens.customize.AccessibilityDisclosureDialog(
            onDismiss = { showAccessibilityDisclosure = false },
            onContinueToSettings = {
                showAccessibilityDisclosure = false
                com.example.device.DeviceCapabilityRegistry.openAccessibilitySettings(context)
            }
        )
    }
}

@Composable
private fun DeviceControlPrimaryPillButton(
    label: String,
    isDark: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (isDark) Color.White else Color(0xFF111111))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontFamily = InterFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
            color = if (isDark) Color(0xFF111111) else Color.White,
            maxLines = 1
        )
    }
}


