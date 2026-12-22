package com.example.ui.screens.main.output

import com.example.ui.components.horizontalAlphaEdgeFade

import android.annotation.SuppressLint
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.data.chat.output.CleanedSparkSource
import com.example.data.chat.output.RawSourceInput
import com.example.data.chat.output.SparkLinksPayload
import com.example.data.chat.output.SparkSourceCategory
import com.example.data.chat.output.SparkSourceFilter
import com.example.data.engine.HumanizedTimelineStep
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalSparkTokens
import com.example.util.SparkHaptics

/**
 * §5 S1 — Sources Strip v2 (fixes E3):
 * - 48dp accessible touch height, crisp 40dp visual row.
 * - Left: stacked pile of <=3 favicons (22dp circles, -8dp overlap, 2dp surface ring) + "N sources ›" -> sheet.
 * - Right: snapping LazyRow of 32dp chips (16dp favicon + middle-ellipsized domain, max 120dp, 8dp gap),
 *   end padding + right-edge fade so the trailing chip never clips.
 * - Tapping a chip opens a crisp citation popover (title, snippet, Open).
 */
@Composable
fun SparkAnswerSourcesStrip(
    sources: List<CleanedSparkSource>,
    onOpenSourcesSheet: (highlightIndex: Int?) -> Unit,
    onOpenUrl: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    if (sources.isEmpty()) return
    val tokens = LocalSparkTokens.current
    val context = LocalContext.current
    val chatTokens = remember(tokens.isDark) { com.example.ui.components.SparkChatColorTokens.resolve(tokens.isDark) }
    val surfaceBg = chatTokens.bgApp
    val chipBg = chatTokens.surfaceTint
    val chipBorder = chatTokens.hairline
    val primaryText = chatTokens.textPrimary
    val secondaryText = chatTokens.textSecondary

    var activePopoverSource by remember { mutableStateOf<CleanedSparkSource?>(null) }
    var inAppReaderUrl by remember { mutableStateOf<Pair<String, String>?>(null) }
    val uniqueDomainSources = remember(sources) { sources.distinctBy { it.domain } }
    val listState = rememberLazyListState()
    val snapFling = rememberSnapFlingBehavior(lazyListState = listState)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(top = 4.dp, bottom = 2.dp)
            .testTag("spark_sources_chip_strip"),
        contentAlignment = Alignment.CenterStart
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clickable {
                        SparkHaptics.tick(context)
                        onOpenSourcesSheet(null)
                    }
                    .padding(end = 10.dp)
                    .semantics { contentDescription = "View all ${sources.size} sources" }
                    .testTag("spark_sources_pill_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy((-8).dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    sources.distinctBy { it.domain }.take(3).forEach { src ->
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(surfaceBg)
                                .padding(2.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            SourceFaviconAvatar(
                                faviconUrl = src.faviconUrl,
                                domain = src.domain,
                                sizeDp = 20,
                                pageIconUrl = src.pageIconUrl,
                                fallbackUrl = src.faviconFallbackUrl
                            )
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "${sources.size} ${if (sources.size == 1) "source" else "sources"}",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = primaryText,
                        maxLines = 1
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                        contentDescription = null,
                        tint = secondaryText,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                LazyRow(
                    state = listState,
                    flingBehavior = snapFling,
                    contentPadding = PaddingValues(start = 4.dp, end = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalAlphaEdgeFade(rightEdge = 24.dp)
                ) {
                    items(uniqueDomainSources, key = { "strip_${it.index}_${it.domain}" }) { src ->
                        val shortDomain = remember(src.domain) {
                            SparkSourceFilter.middleEllipsizeDomain(src.domain, maxChars = 15)
                        }
                        Box(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clickable {
                                    SparkHaptics.tick(context)
                                    activePopoverSource = src
                                }
                                .semantics { contentDescription = "Source ${src.domain}: ${src.title}" },
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                modifier = Modifier
                                    .height(32.dp)
                                    .widthIn(max = 124.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(chipBg)
                                    .border(0.75.dp, chipBorder, RoundedCornerShape(999.dp))
                                    .padding(horizontal = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                SourceFaviconAvatar(
                                    faviconUrl = src.faviconUrl,
                                    domain = src.domain,
                                    sizeDp = 16,
                                    pageIconUrl = src.pageIconUrl,
                                    fallbackUrl = src.faviconFallbackUrl
                                )
                                Text(
                                    text = shortDomain,
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 12.sp,
                                    color = secondaryText,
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

    activePopoverSource?.let { src ->
        SparkCitationPopoverDialog(
            source = src,
            onDismiss = { activePopoverSource = null },
            onOpenUrl = { url ->
                if (onOpenUrl != null) {
                    onOpenUrl(url)
                } else {
                    inAppReaderUrl = src.title to url
                }
            },
            onViewAllSources = {
                activePopoverSource = null
                onOpenSourcesSheet(src.index)
            }
        )
    }

    inAppReaderUrl?.let { (readerTitle, readerUrl) ->
        SparkInAppLinkBrowserDialog(
            title = readerTitle,
            url = readerUrl,
            onDismiss = { inAppReaderUrl = null }
        )
    }
}

/**
 * §5 S5 — Verified Rich `links` Block with strict hallucination guard.
 */
@Composable
fun SparkLinksBlockCard(
    payload: SparkLinksPayload,
    allowedSources: List<CleanedSparkSource>,
    onOpenUrl: ((String) -> Unit)? = null,
    onSaveToLibrary: ((title: String, url: String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val verifiedPairs = remember(payload, allowedSources) {
        SparkSourceFilter.filterVerifiedLinks(payload.items, allowedSources)
    }
    if (verifiedPairs.isEmpty()) return

    val tokens = LocalSparkTokens.current
    val context = LocalContext.current
    val cardBg = if (tokens.isDark) Color(0xFF141419) else Color(0xFFF7F8FA)
    val borderColor = if (tokens.isDark) Color(0xFF282834) else Color(0xFFE4E6EC)
    val primaryText = if (tokens.isDark) Color(0xFFF3F4F6) else Color(0xFF111216)
    val secondaryText = if (tokens.isDark) Color(0xFFA0A5B2) else Color(0xFF5A606D)
    val accentBlue = if (tokens.isDark) Color(0xFF5AC8FA) else Color(0xFF007AFF)

    var readerTarget by remember { mutableStateOf<Pair<String, String>?>(null) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("spark_links_block"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (payload.title.isNotBlank()) {
            Text(
                text = payload.title,
                fontFamily = InterFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.5.sp,
                color = secondaryText
            )
        }
        verifiedPairs.forEach { (item, src) ->
            val displayTitle = item.title?.takeIf { it.isNotBlank() } ?: src.title
            val displayDesc = item.why?.takeIf { it.isNotBlank() } ?: src.snippet
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(cardBg)
                    .border(0.75.dp, borderColor, RoundedCornerShape(16.dp))
                    .clickable {
                        SparkHaptics.tick(context)
                        readerTarget = displayTitle to src.url
                    }
                    .padding(12.dp)
                    .semantics { contentDescription = "Open $displayTitle on ${src.domain}" },
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SourceFaviconAvatar(
                            faviconUrl = src.faviconUrl,
                            domain = src.domain,
                            sizeDp = 16,
                            pageIconUrl = src.pageIconUrl,
                            fallbackUrl = src.faviconFallbackUrl
                        )
                        Text(
                            text = src.domain,
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.sp,
                            color = secondaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        SourceCategoryPill(category = src.category, isDark = tokens.isDark)
                    }
                    Text(
                        text = displayTitle,
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.5.sp,
                        lineHeight = 19.5.sp,
                        color = primaryText,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (displayDesc.isNotBlank()) {
                        Text(
                            text = displayDesc,
                            fontFamily = InterFont,
                            fontSize = 12.5.sp,
                            lineHeight = 17.5.sp,
                            color = secondaryText,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (!src.ogImageUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = src.ogImageUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(68.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(borderColor.copy(alpha = 0.4f))
                    )
                } else {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                        contentDescription = "Open link",
                        tint = accentBlue,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }

    readerTarget?.let { (t, u) ->
        SparkInAppLinkBrowserDialog(
            title = t,
            url = u,
            onDismiss = { readerTarget = null },
            onOpenExternal = onOpenUrl?.let { fn -> { fn(u) } },
            onSaveToLibrary = onSaveToLibrary?.let { fn -> { fn(t, u) } }
        )
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun SparkInAppLinkBrowserDialog(
    title: String,
    url: String,
    onDismiss: () -> Unit,
    onOpenExternal: (() -> Unit)? = null,
    onSaveToLibrary: (() -> Unit)? = null
) {
    val tokens = LocalSparkTokens.current
    val context = LocalContext.current
    val topBg = if (tokens.isDark) Color(0xFF0E0E13) else Color(0xFFFFFFFF)
    val primaryText = if (tokens.isDark) Color(0xFFF3F4F6) else Color(0xFF111216)
    val secondaryText = if (tokens.isDark) Color(0xFF9CA3AF) else Color(0xFF5F636E)
    val borderColor = if (tokens.isDark) Color(0xFF252530) else Color(0xFFE5E7EC)
    var savedBadge by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(topBg)
                .statusBarsPadding()
                .navigationBarsPadding()
                .testTag("spark_in_app_browser_dialog")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            SparkHaptics.tick(context)
                            onDismiss()
                        }
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Back to Spark",
                        tint = primaryText,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Back to Spark",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = primaryText
                    )
                }

                Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                    Text(
                        text = title.ifBlank { SparkSourceFilter.extractDomain(url) },
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = primaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = SparkSourceFilter.extractDomain(url),
                        fontFamily = InterFont,
                        fontSize = 11.sp,
                        color = secondaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .clickable {
                            SparkHaptics.tick(context)
                            SparkMediaExportUtil.copyPlainText(context, url, "Link")
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy link", tint = primaryText, modifier = Modifier.size(18.dp))
                }
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .clickable {
                            SparkHaptics.tick(context)
                            SparkMediaExportUtil.sharePlainText(context, "$title\n$url")
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Outlined.Share, contentDescription = "Share link", tint = primaryText, modifier = Modifier.size(18.dp))
                }
                if (onSaveToLibrary != null) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .clickable {
                                SparkHaptics.tick(context)
                                savedBadge = true
                                onSaveToLibrary()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Outlined.BookmarkBorder,
                            contentDescription = "Save to Library",
                            tint = if (savedBadge) Color(0xFF10B981) else primaryText,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                if (onOpenExternal != null) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .clickable {
                                SparkHaptics.tick(context)
                                onDismiss()
                                onOpenExternal()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = "Open in browser", tint = primaryText, modifier = Modifier.size(18.dp))
                    }
                }
            }
            HorizontalDivider(color = borderColor, thickness = 0.75.dp)
            AndroidView(
                modifier = Modifier.fillMaxWidth().weight(1f),
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                val target = request?.url?.toString().orEmpty()
                                return !(target.startsWith("https://") || target.startsWith("http://"))
                            }
                        }
                        loadUrl(url)
                    }
                },
                onRelease = { webView ->
                    webView.stopLoading()
                    webView.destroy()
                }
            )
        }
    }
}

@Composable
fun SparkCitationPopoverDialog(
    source: CleanedSparkSource,
    onDismiss: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onViewAllSources: () -> Unit
) {
    val tokens = LocalSparkTokens.current
    val context = LocalContext.current
    val cardBg = if (tokens.isDark) Color(0xFF141418) else Color(0xFFFFFFFF)
    val borderColor = if (tokens.isDark) Color(0xFF282832) else Color(0xFFE5E7EC)
    val primaryText = if (tokens.isDark) Color(0xFFF5F6FA) else Color(0xFF111216)
    val secondaryText = if (tokens.isDark) Color(0xFFA0A4B0) else Color(0xFF5F636E)
    val accentBlue = if (tokens.isDark) Color(0xFF5AC8FA) else Color(0xFF007AFF)

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(cardBg)
                .border(1.dp, borderColor, RoundedCornerShape(22.dp))
                .padding(16.dp)
                .testTag("citation_popover_dialog"),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    SourceFaviconAvatar(
                        faviconUrl = source.faviconUrl,
                        domain = source.domain,
                        sizeDp = 22,
                        pageIconUrl = source.pageIconUrl,
                        fallbackUrl = source.faviconFallbackUrl
                    )
                    Text(
                        text = "[${source.index}] ${source.domain}",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.5.sp,
                        color = secondaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    SourceCategoryPill(category = source.category, isDark = tokens.isDark)
                }
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Close citation",
                        tint = secondaryText,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Text(
                text = source.title,
                fontFamily = InterFont,
                fontWeight = FontWeight.Bold,
                fontSize = 15.5.sp,
                lineHeight = 21.sp,
                color = primaryText,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )

            if (source.snippet.isNotBlank()) {
                Text(
                    text = source.snippet,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Normal,
                    fontSize = 13.5.sp,
                    lineHeight = 19.5.sp,
                    color = secondaryText,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(accentBlue)
                        .clickable {
                            SparkHaptics.tick(context)
                            onDismiss()
                            onOpenUrl(source.url)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                            contentDescription = "Open source",
                            tint = Color.White,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Open",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.5.sp,
                            color = Color.White
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .border(1.dp, borderColor, RoundedCornerShape(12.dp))
                        .clickable {
                            SparkHaptics.tick(context)
                            SparkMediaExportUtil.copyPlainText(context, source.url, "Source link")
                            onDismiss()
                        }
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Copy",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = primaryText
                    )
                }
                Box(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .border(1.dp, borderColor, RoundedCornerShape(12.dp))
                        .clickable {
                            SparkHaptics.tick(context)
                            onDismiss()
                            onViewAllSources()
                        }
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "All",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = primaryText
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SparkSourcesAndSummarySheetV2(
    title: String,
    answerText: String,
    steps: List<HumanizedTimelineStep>,
    sources: List<CleanedSparkSource>,
    hiddenJunkSources: List<RawSourceInput> = emptyList(),
    initialTab: Int = 0,
    highlightedSourceIndex: Int? = null,
    onDismiss: () -> Unit,
    onOpenUrl: (String) -> Unit
) {
    val tokens = LocalSparkTokens.current
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val hasSteps = steps.isNotEmpty()
    val tabs = remember(hasSteps, sources.size) {
        buildList {
            add("Summary")
            if (hasSteps) add("Steps (${steps.size})")
            add("Sources (${sources.size})")
        }
    }
    var selectedTabIndex by remember(initialTab, hasSteps) {
        val resolved = when {
            initialTab == 2 || highlightedSourceIndex != null -> tabs.lastIndex
            initialTab == 1 && hasSteps -> 1
            else -> 0
        }
        mutableIntStateOf(resolved.coerceIn(0, tabs.lastIndex))
    }
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategoryFilter by remember { mutableStateOf<SparkSourceCategory?>(null) }
    var groupByDomain by remember { mutableStateOf(false) }
    var showHiddenJunk by remember { mutableStateOf(false) }
    var toastMsg by remember { mutableStateOf<String?>(null) }

    val sheetBg = if (tokens.isDark) Color(0xFF0E0E11) else Color(0xFFFFFFFF)
    val surfaceBg = if (tokens.isDark) Color(0xFF17171D) else Color(0xFFF5F6F8)
    val primaryText = if (tokens.isDark) Color(0xFFF5F6FA) else Color(0xFF111216)
    val secondaryText = if (tokens.isDark) Color(0xFF9CA3AF) else Color(0xFF5F636E)
    val borderColor = if (tokens.isDark) Color(0xFF26262F) else Color(0xFFE5E7EC)
    val accentBlue = if (tokens.isDark) Color(0xFF5AC8FA) else Color(0xFF007AFF)

    val summaryBullets = remember(answerText, sources) {
        extractSummaryKeyFacts(answerText, sources)
    }
    val filteredSources = remember(sources, searchQuery, selectedCategoryFilter) {
        val q = searchQuery.trim().lowercase()
        sources.filter { src ->
            val catOk = when (selectedCategoryFilter) {
                null -> true
                SparkSourceCategory.DOCS -> src.category == SparkSourceCategory.DOCS || src.category == SparkSourceCategory.OFFICIAL
                else -> src.category == selectedCategoryFilter
            }
            val queryOk = q.isEmpty() ||
                src.title.lowercase().contains(q) ||
                src.domain.lowercase().contains(q) ||
                src.snippet.lowercase().contains(q)
            catOk && queryOk
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = sheetBg
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.86f)
                .navigationBarsPadding()
                .testTag("spark_sources_summary_sheet_v2")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(surfaceBg)
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Close sheet",
                        tint = primaryText,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = title.ifBlank { "Research & Sources" },
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = primaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 12.dp)
                )
                if (toastMsg != null) {
                    Text(
                        text = toastMsg.orEmpty(),
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.5.sp,
                        color = accentBlue
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(surfaceBg)
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                tabs.forEachIndexed { idx, tabLabel ->
                    val selected = idx == selectedTabIndex
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 42.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(if (selected) sheetBg else Color.Transparent)
                            .clickable {
                                SparkHaptics.tick(context)
                                selectedTabIndex = idx
                            }
                            .testTag("sources_sheet_tab_$idx"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = tabLabel,
                            fontFamily = InterFont,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 13.sp,
                            color = if (selected) primaryText else secondaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            HorizontalDivider(color = borderColor, thickness = 0.75.dp)

            val activeTabName = tabs.getOrElse(selectedTabIndex) { "Summary" }
            when {
                activeTabName.startsWith("Summary") -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        contentPadding = PaddingValues(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item {
                            Text(
                                text = "TL;DR & Key Facts",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = primaryText
                            )
                        }
                        if (summaryBullets.isEmpty()) {
                            item {
                                Text(
                                    text = "This response has ${sources.size} source links. Open a link to check its context.",
                                    fontFamily = InterFont,
                                    fontSize = 14.sp,
                                    color = secondaryText
                                )
                            }
                        } else {
                            items(summaryBullets) { fact ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(surfaceBg)
                                        .padding(12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .padding(top = 6.dp)
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(accentBlue)
                                    )
                                    Text(
                                        text = fact,
                                        fontFamily = InterFont,
                                        fontWeight = FontWeight.Normal,
                                        fontSize = 14.sp,
                                        lineHeight = 20.5.sp,
                                        color = primaryText
                                    )
                                }
                            }
                        }

                        if (sources.isNotEmpty()) {
                            item {
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "Sources",
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = secondaryText
                                )
                            }
                            items(sources.take(4), key = { "sum_src_${it.index}_${it.canonicalUrl}" }) { src ->
                                SourceCardRowV2(
                                    source = src,
                                    isHighlighted = highlightedSourceIndex == src.index,
                                    surfaceBg = surfaceBg,
                                    borderColor = borderColor,
                                    primaryText = primaryText,
                                    secondaryText = secondaryText,
                                    accentBlue = accentBlue,
                                    isDark = tokens.isDark,
                                    onOpen = { onOpenUrl(src.url) },
                                    onCopy = {
                                        SparkMediaExportUtil.copyPlainText(context, src.url, "Source URL")
                                        toastMsg = "Link copied"
                                    },
                                    onShare = {
                                        SparkMediaExportUtil.sharePlainText(context, "${src.title}\n${src.url}")
                                    }
                                )
                            }
                        }
                    }
                }

                activeTabName.startsWith("Steps") -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        contentPadding = PaddingValues(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(steps, key = { it.id }) { step ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(surfaceBg)
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Box(
                                    modifier = Modifier
                                        .padding(top = 5.dp)
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (step.dotState == com.example.data.engine.HumanizedStepDotState.ERROR) {
                                                Color(0xFFEF4444)
                                            } else {
                                                accentBlue
                                            }
                                        )
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(
                                        text = step.primaryText,
                                        fontFamily = InterFont,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp,
                                        color = primaryText
                                    )
                                    if (!step.secondaryText.isNullOrBlank()) {
                                        Text(
                                            text = step.secondaryText,
                                            fontFamily = InterFont,
                                            fontSize = 12.5.sp,
                                            color = secondaryText
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                else -> {
                    Column(modifier = Modifier.fillMaxWidth().weight(1f)) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 42.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(surfaceBg)
                                    .border(0.75.dp, borderColor, RoundedCornerShape(12.dp))
                                    .padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Search,
                                    contentDescription = "Search sources",
                                    tint = secondaryText,
                                    modifier = Modifier.size(16.dp)
                                )
                                Box(modifier = Modifier.weight(1f)) {
                                    if (searchQuery.isEmpty()) {
                                        Text(
                                            text = "Search titles, domains, snippets…",
                                            fontFamily = InterFont,
                                            fontSize = 13.5.sp,
                                            color = secondaryText
                                        )
                                    }
                                    BasicTextField(
                                        value = searchQuery,
                                        onValueChange = { searchQuery = it },
                                        singleLine = true,
                                        textStyle = TextStyle(
                                            fontFamily = InterFont,
                                            fontSize = 13.5.sp,
                                            color = primaryText
                                        ),
                                        cursorBrush = SolidColor(accentBlue),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                val filterOptions = listOf(
                                    null to "All",
                                    SparkSourceCategory.NEWS to "News",
                                    SparkSourceCategory.VIDEO to "Video",
                                    SparkSourceCategory.DOCS to "Docs",
                                    SparkSourceCategory.FORUM to "Forum"
                                )
                                filterOptions.forEach { (cat, label) ->
                                    SmallSheetPill(
                                        label = label,
                                        active = selectedCategoryFilter == cat,
                                        accentBlue = accentBlue,
                                        surfaceBg = surfaceBg,
                                        primaryText = primaryText,
                                        onClick = { selectedCategoryFilter = cat }
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SmallSheetPill(
                                    label = if (groupByDomain) "Grouped by domain" else "Group by domain",
                                    active = groupByDomain,
                                    accentBlue = accentBlue,
                                    surfaceBg = surfaceBg,
                                    primaryText = primaryText,
                                    onClick = { groupByDomain = !groupByDomain }
                                )
                                SmallSheetPill(
                                    label = "Copy all links",
                                    active = false,
                                    accentBlue = accentBlue,
                                    surfaceBg = surfaceBg,
                                    primaryText = primaryText,
                                    onClick = {
                                        val allLinks = filteredSources.joinToString("\n") { "[${it.index}] ${it.title} — ${it.url}" }
                                        SparkMediaExportUtil.copyPlainText(context, allLinks, "All Sources")
                                        toastMsg = "Copied ${filteredSources.size} links"
                                    }
                                )
                                SmallSheetPill(
                                    label = "Export Markdown",
                                    active = false,
                                    accentBlue = accentBlue,
                                    surfaceBg = surfaceBg,
                                    primaryText = primaryText,
                                    onClick = {
                                        val md = filteredSources.joinToString("\n") {
                                            "- [${it.index}] [${it.title}](${it.url}) (${it.domain})"
                                        }
                                        SparkMediaExportUtil.sharePlainText(context, md, "Export Sources Markdown")
                                    }
                                )
                            }
                        }

                        val start = filteredSources.indexOfFirst { it.index == highlightedSourceIndex }
                        val sourceScroll = rememberLazyListState(initialFirstVisibleItemIndex = start.coerceAtLeast(0))
                        LazyColumn(
                            state = sourceScroll,
                            modifier = Modifier.fillMaxWidth().weight(1f),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (groupByDomain) {
                                val grouped = filteredSources.groupBy { it.domain }
                                grouped.forEach { (domain, domainSources) ->
                                    item(key = "domain_hdr_$domain") {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier.padding(top = 4.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Folder,
                                                contentDescription = null,
                                                tint = secondaryText,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Text(
                                                text = "$domain (${domainSources.size})",
                                                fontFamily = InterFont,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp,
                                                color = secondaryText
                                            )
                                        }
                                    }
                                    items(domainSources, key = { "grp_${it.index}_${it.canonicalUrl}" }) { src ->
                                        SourceCardRowV2(
                                            source = src,
                                            isHighlighted = highlightedSourceIndex == src.index,
                                            surfaceBg = surfaceBg,
                                            borderColor = borderColor,
                                            primaryText = primaryText,
                                            secondaryText = secondaryText,
                                            accentBlue = accentBlue,
                                            isDark = tokens.isDark,
                                            onOpen = { onOpenUrl(src.url) },
                                            onCopy = {
                                                SparkMediaExportUtil.copyPlainText(context, src.url, "Source URL")
                                                toastMsg = "Link copied"
                                            },
                                            onShare = {
                                                SparkMediaExportUtil.sharePlainText(context, "${src.title}\n${src.url}")
                                            }
                                        )
                                    }
                                }
                            } else {
                                items(filteredSources, key = { "src_${it.index}_${it.canonicalUrl}" }) { src ->
                                    SourceCardRowV2(
                                        source = src,
                                        isHighlighted = highlightedSourceIndex == src.index,
                                        surfaceBg = surfaceBg,
                                        borderColor = borderColor,
                                        primaryText = primaryText,
                                        secondaryText = secondaryText,
                                        accentBlue = accentBlue,
                                        isDark = tokens.isDark,
                                        onOpen = { onOpenUrl(src.url) },
                                        onCopy = {
                                            SparkMediaExportUtil.copyPlainText(context, src.url, "Source URL")
                                            toastMsg = "Link copied"
                                        },
                                        onShare = {
                                            SparkMediaExportUtil.sharePlainText(context, "${src.title}\n${src.url}")
                                        }
                                    )
                                }
                            }

                            if (hiddenJunkSources.isNotEmpty()) {
                                item(key = "hidden_junk_toggle") {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(surfaceBg)
                                            .border(0.75.dp, borderColor, RoundedCornerShape(14.dp))
                                            .padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { showHiddenJunk = !showHiddenJunk },
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = "Hidden (${hiddenJunkSources.size}) — filtered low-signal pages",
                                                fontFamily = InterFont,
                                                fontWeight = FontWeight.Medium,
                                                fontSize = 12.5.sp,
                                                color = secondaryText
                                            )
                                            Icon(
                                                imageVector = if (showHiddenJunk) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                                contentDescription = "Toggle hidden sources",
                                                tint = secondaryText,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        if (showHiddenJunk) {
                                            hiddenJunkSources.forEach { junk ->
                                                Text(
                                                    text = "• ${junk.title.ifBlank { SparkSourceFilter.extractDomain(junk.url) }} (${SparkSourceFilter.extractDomain(junk.url)})",
                                                    fontFamily = InterFont,
                                                    fontSize = 12.sp,
                                                    color = secondaryText,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.clickable { onOpenUrl(junk.url) }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SourceCardRowV2(
    source: CleanedSparkSource,
    isHighlighted: Boolean,
    surfaceBg: Color,
    borderColor: Color,
    primaryText: Color,
    secondaryText: Color,
    accentBlue: Color,
    isDark: Boolean,
    onOpen: () -> Unit,
    onCopy: () -> Unit,
    onShare: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (isHighlighted) accentBlue.copy(alpha = if (isDark) 0.16f else 0.08f) else surfaceBg)
            .border(
                width = if (isHighlighted) 1.5.dp else 0.75.dp,
                color = if (isHighlighted) accentBlue else borderColor,
                shape = RoundedCornerShape(16.dp)
            )
            .clickable(onClick = onOpen)
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(accentBlue.copy(alpha = 0.16f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "[${source.index}]",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            color = accentBlue
                        )
                    }
                    SourceFaviconAvatar(
                        faviconUrl = source.faviconUrl,
                        domain = source.domain,
                        sizeDp = 18,
                        pageIconUrl = source.pageIconUrl,
                        fallbackUrl = source.faviconFallbackUrl
                    )
                    Text(
                        text = source.domain,
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.sp,
                        color = secondaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    SourceCategoryPill(category = source.category, isDark = isDark)
                }
                if (!source.publishedDate.isNullOrBlank()) {
                    Text(
                        text = source.publishedDate,
                        fontFamily = InterFont,
                        fontSize = 11.sp,
                        color = secondaryText
                    )
                }
            }

            Text(
                text = source.title,
                fontFamily = InterFont,
                fontWeight = FontWeight.Bold,
                fontSize = 14.5.sp,
                lineHeight = 20.sp,
                color = primaryText,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            if (source.snippet.isNotBlank()) {
                Text(
                    text = source.snippet,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Normal,
                    fontSize = 13.sp,
                    lineHeight = 18.5.sp,
                    color = secondaryText,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SourceMiniAction(icon = Icons.AutoMirrored.Outlined.OpenInNew, label = "Open", tint = accentBlue, onClick = onOpen)
                SourceMiniAction(icon = Icons.Outlined.ContentCopy, label = "Copy", tint = secondaryText, onClick = onCopy)
                SourceMiniAction(icon = Icons.Outlined.Share, label = "Share", tint = secondaryText, onClick = onShare)
            }
        }

        if (!source.ogImageUrl.isNullOrBlank()) {
            AsyncImage(
                model = source.ogImageUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(borderColor.copy(alpha = 0.35f))
            )
        }
    }
}

@Composable
fun SourceFaviconAvatar(
    faviconUrl: String,
    domain: String,
    sizeDp: Int,
    pageIconUrl: String? = null,
    fallbackUrl: String = ""
) {
    val initial = domain.firstOrNull()?.uppercaseChar()?.toString() ?: "W"
    val bgTint = remember(domain) {
        val palette = listOf(
            Color(0xFF2563EB), Color(0xFF0D9488), Color(0xFF7C3AED),
            Color(0xFFD97706), Color(0xFFDB2777), Color(0xFF059669)
        )
        palette[kotlin.math.abs(domain.hashCode()) % palette.size]
    }
    val candidateChain = remember(pageIconUrl, faviconUrl, fallbackUrl, domain) {
        buildList {
            if (!pageIconUrl.isNullOrBlank()) add(pageIconUrl)
            if (faviconUrl.isNotBlank()) add(faviconUrl)
            val ddg = fallbackUrl.ifBlank { SparkSourceFilter.ddgFaviconUrlForDomain(domain) }
            if (ddg.isNotBlank()) add(ddg)
        }.distinct()
    }
    var chainIndex by remember(candidateChain) { mutableIntStateOf(0) }
    val activeModel = candidateChain.getOrNull(chainIndex)

    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(bgTint.copy(alpha = 0.22f)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = initial,
            fontFamily = InterFont,
            fontWeight = FontWeight.Bold,
            fontSize = (sizeDp * 0.54f).sp,
            color = bgTint
        )
        if (activeModel != null) {
            AsyncImage(
                model = activeModel,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onError = {
                    if (chainIndex < candidateChain.lastIndex) {
                        chainIndex += 1
                    } else {
                        chainIndex = candidateChain.size
                    }
                },
                modifier = Modifier
                    .size(sizeDp.dp)
                    .clip(CircleShape)
            )
        }
    }
}

@Composable
private fun SourceCategoryPill(category: SparkSourceCategory, isDark: Boolean) {
    val tint = when (category) {
        SparkSourceCategory.OFFICIAL -> Color(0xFF10B981)
        SparkSourceCategory.NEWS -> Color(0xFF3B82F6)
        SparkSourceCategory.VIDEO -> Color(0xFFEF4444)
        SparkSourceCategory.FORUM -> Color(0xFFF59E0B)
        SparkSourceCategory.DOCS -> Color(0xFF8B5CF6)
        SparkSourceCategory.WEB -> if (isDark) Color(0xFF9CA3AF) else Color(0xFF6B7280)
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(tint.copy(alpha = 0.14f))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(
            text = category.badgeLabel,
            fontFamily = InterFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 10.sp,
            color = tint
        )
    }
}

@Composable
private fun SourceMiniAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(imageVector = icon, contentDescription = label, tint = tint, modifier = Modifier.size(13.dp))
        Text(text = label, fontFamily = InterFont, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = tint)
    }
}

@Composable
private fun SmallSheetPill(
    label: String,
    active: Boolean,
    accentBlue: Color,
    surfaceBg: Color,
    primaryText: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .heightIn(min = 34.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(if (active) accentBlue.copy(alpha = 0.16f) else surfaceBg)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontFamily = InterFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            color = if (active) accentBlue else primaryText
        )
    }
}

private fun extractSummaryKeyFacts(answerText: String, sources: List<CleanedSparkSource>): List<String> {
    val cleanText = answerText
        .replace(Regex("<spark-block[^>]*>[\\s\\S]*?</spark-block>", RegexOption.IGNORE_CASE), "")
        .trim()
    val lines = cleanText.lines()
        .map { it.trim() }
        .filter { it.length >= 24 && !it.startsWith("|") && !it.startsWith("```") }
    val bullets = lines
        .filter { it.startsWith("- ") || it.startsWith("* ") || it.startsWith("• ") || Regex("^\\d+\\.\\s+").containsMatchIn(it) }
        .map { it.replace(Regex("^([-*•]|\\d+\\.)\\s+"), "").replace("**", "").trim() }
        .take(5)
    if (bullets.isNotEmpty()) return bullets

    val sentences = cleanText
        .replace(Regex("#+\\s+"), "")
        .replace("**", "")
        .split(Regex("(?<=[.!?])\\s+"))
        .map { it.trim() }
        .filter { it.length in 28..240 }
        .take(4)
    if (sentences.isNotEmpty()) return sentences

    return sources.take(3).mapNotNull { it.snippet.takeIf { s -> s.isNotBlank() } }
}
