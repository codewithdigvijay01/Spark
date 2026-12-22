package com.example.ui.screens.main.output

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ImageSearch
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateListOf
import com.example.data.chat.output.CleanedSparkSource
import com.example.data.chat.output.ImageBlockLayout
import com.example.data.chat.output.SparkArtifactLibrary
import com.example.data.chat.output.SparkImageServiceClient
import com.example.data.chat.output.SparkImagesPayload
import com.example.data.chat.output.SparkOutputAnalytics
import com.example.data.chat.output.SparkResolvedImage
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalSparkTokens
import com.example.util.SparkHaptics
import com.example.util.UiPrefs
import kotlinx.coroutines.launch

/**
 * F3 / §4 / §7 N1 — Rich Images Block, Full-Screen Gallery & Zoomable Viewer (`chat_output_v1` + `blocks_v11`).
 * - Zero-key 4-tier pipeline fed with `contextSources` (Tier-1 page images + Tier-2 Wikimedia/Openverse).
 * - In `blocks_v11`, hides cleanly (0dp, no red error box) if <1 usable images resolve (E2 fix).
 * - `"See all (N)"` opens Full-Screen Gallery with 2-column grid, source domain badges, `"Load more"`,
 *   and multi-select batch Download / Share.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SparkImagesBlock(
    payload: SparkImagesPayload,
    onOpenUrl: (String) -> Unit,
    onAskPrompt: (String) -> Unit,
    onToast: (String) -> Unit,
    contextSources: List<CleanedSparkSource> = emptyList(),
    modifier: Modifier = Modifier
) {
    val tokens = LocalSparkTokens.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val blocksV11 = UiPrefs.stateFlow.collectAsState().value.blocksV11Enabled

    var images by remember(payload) { mutableStateOf<List<SparkResolvedImage>>(emptyList()) }
    val failedUrls = remember(payload) { androidx.compose.runtime.mutableStateMapOf<String, Boolean>() }
    var currentPage by remember(payload) { mutableIntStateOf(1) }
    var isLoading by remember(payload) { mutableStateOf(true) }
    var isLoadingMore by remember(payload) { mutableStateOf(false) }
    var hasFailed by remember(payload) { mutableStateOf(false) }
    var retryNonce by remember { mutableIntStateOf(0) }
    var viewerStartIndex by remember { mutableStateOf<Int?>(null) }
    var showGallery by remember { mutableStateOf(false) }
    var contextMenuIndex by remember { mutableStateOf<Int?>(null) }

    val sourceChips = remember(contextSources) {
        contextSources.map { s ->
            com.example.data.gemini.WebSourceChip(title = s.title, uri = s.url, domain = s.domain)
        }
    }

    LaunchedEffect(payload, retryNonce, sourceChips.size) {
        isLoading = true
        hasFailed = false
        failedUrls.clear()
        currentPage = 1
        val fetched = SparkImageServiceClient.resolveImages(
            payload = payload,
            contextSources = sourceChips,
            page = 1
        )
        images = fetched
        isLoading = false
        hasFailed = fetched.isEmpty()
        if (fetched.isNotEmpty()) {
            SparkOutputAnalytics.log("block_rendered", "type" to "images", "layout" to payload.layout.name, "count" to fetched.size.toString())
            SparkArtifactLibrary.upsertImagesArtifact(context, payload)
        }
    }

    val surfaceBg = if (tokens.isDark) Color(0xFF141418) else Color(0xFFF3F4F7)
    val borderColor = if (tokens.isDark) Color(0xFF26262F) else Color(0xFFE5E7EC)
    val primaryText = if (tokens.isDark) Color(0xFFF5F6FA) else Color(0xFF111216)
    val secondaryText = if (tokens.isDark) Color(0xFF9CA3AF) else Color(0xFF5F636E)
    val accentBlue = if (tokens.isDark) Color(0xFF5AC8FA) else Color(0xFF007AFF)

    if (isLoading) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .height(210.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(surfaceBg)
                .border(0.75.dp, borderColor, RoundedCornerShape(18.dp))
                .testTag("spark_images_skeleton"),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(modifier = Modifier.weight(2f).fillMaxHeight().background(surfaceBg))
            Column(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth().background(surfaceBg.copy(alpha = 0.7f)))
                Box(modifier = Modifier.weight(1f).fillMaxWidth().background(surfaceBg.copy(alpha = 0.7f)))
            }
        }
        return
    }

    val displayImages = remember(images, failedUrls.size) {
        images.filter { failedUrls[it.url] != true }
    }

    if (hasFailed || displayImages.isEmpty()) {
        // Silent collapse: never show empty grey boxes when images fail
        return
    }

    // Adaptive layout selection by resolved count (1=HERO, 2=PAIR side-by-side, 3=MOSAIC, 4+=2x2/THUMBS/CAROUSEL)
    val effectiveLayout = when (displayImages.size) {
        1 -> ImageBlockLayout.HERO
        2 -> if (payload.layout == ImageBlockLayout.THUMBS) ImageBlockLayout.THUMBS else ImageBlockLayout.PAIR
        else -> payload.layout
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("spark_images_block"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        when (effectiveLayout) {
            ImageBlockLayout.MOSAIC -> {
                if (displayImages.size >= 4) {
                    // 2x2 grid with +N badge on 4th tile
                    val extraCount = (displayImages.size - 4).coerceAtLeast(0)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .border(0.75.dp, borderColor, RoundedCornerShape(18.dp)),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().height(132.dp),
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            displayImages.take(2).forEachIndexed { idx, img ->
                                ImageTileWithMenu(
                                    image = img,
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                    showMenu = contextMenuIndex == idx,
                                    onTap = { viewerStartIndex = idx },
                                    onLongPress = { contextMenuIndex = idx },
                                    onDismissMenu = { contextMenuIndex = null },
                                    onImageError = { failedUrls[img.url] = true },
                                    onDownload = { chosen ->
                                        scope.launch {
                                            val r = SparkMediaExportUtil.downloadRemoteImageToGallery(context, chosen.url, chosen.title)
                                            SparkOutputAnalytics.log("image_downloaded", "provider" to chosen.provider)
                                            onToast(if (r.isSuccess) "Saved to Photos (${chosen.author})" else "Could not save image")
                                        }
                                    },
                                    onCopyLink = { chosen ->
                                        SparkMediaExportUtil.copyPlainText(context, chosen.sourceUrl, "Image link")
                                        onToast("Image link copied")
                                    },
                                    onAskAbout = { chosen -> onAskPrompt("Tell me more about this image: ${chosen.title} (${chosen.domain})") }
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().height(132.dp),
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            val img2 = displayImages[2]
                            ImageTileWithMenu(
                                image = img2,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                showMenu = contextMenuIndex == 2,
                                onTap = { viewerStartIndex = 2 },
                                onLongPress = { contextMenuIndex = 2 },
                                onDismissMenu = { contextMenuIndex = null },
                                onImageError = { failedUrls[img2.url] = true },
                                onDownload = { chosen ->
                                    scope.launch {
                                        val r = SparkMediaExportUtil.downloadRemoteImageToGallery(context, chosen.url, chosen.title)
                                        onToast(if (r.isSuccess) "Saved to Photos (${chosen.author})" else "Could not save image")
                                    }
                                },
                                onCopyLink = { chosen ->
                                    SparkMediaExportUtil.copyPlainText(context, chosen.sourceUrl, "Image link")
                                    onToast("Image link copied")
                                },
                                onAskAbout = { chosen -> onAskPrompt("Tell me more about this image: ${chosen.title}") }
                            )
                            val img3 = displayImages[3]
                            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                ImageTileWithMenu(
                                    image = img3,
                                    modifier = Modifier.fillMaxSize(),
                                    showMenu = contextMenuIndex == 3,
                                    onTap = { viewerStartIndex = 3 },
                                    onLongPress = { contextMenuIndex = 3 },
                                    onDismissMenu = { contextMenuIndex = null },
                                    onImageError = { failedUrls[img3.url] = true },
                                    onDownload = { chosen ->
                                        scope.launch {
                                            val r = SparkMediaExportUtil.downloadRemoteImageToGallery(context, chosen.url, chosen.title)
                                            onToast(if (r.isSuccess) "Saved to Photos (${chosen.author})" else "Could not save image")
                                        }
                                    },
                                    onCopyLink = { chosen ->
                                        SparkMediaExportUtil.copyPlainText(context, chosen.sourceUrl, "Image link")
                                        onToast("Image link copied")
                                    },
                                    onAskAbout = { chosen -> onAskPrompt("Tell me more about this image: ${chosen.title}") }
                                )
                                if (extraCount > 0) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(Color.Black.copy(alpha = 0.48f))
                                            .clickable { viewerStartIndex = 3 },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "+$extraCount",
                                            fontFamily = InterFont,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 20.sp,
                                            color = Color.White
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    val extraCount = (displayImages.size - 3).coerceAtLeast(0)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .border(0.75.dp, borderColor, RoundedCornerShape(18.dp)),
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        ImageTileWithMenu(
                            image = displayImages[0],
                            modifier = Modifier.weight(2f).fillMaxHeight(),
                            showMenu = contextMenuIndex == 0,
                            onTap = { viewerStartIndex = 0 },
                            onLongPress = { contextMenuIndex = 0 },
                            onDismissMenu = { contextMenuIndex = null },
                            onImageError = { failedUrls[displayImages[0].url] = true },
                        onDownload = { img ->
                            scope.launch {
                                val r = SparkMediaExportUtil.downloadRemoteImageToGallery(context, img.url, img.title)
                                SparkOutputAnalytics.log("image_downloaded", "provider" to img.provider)
                                onToast(if (r.isSuccess) "Saved to Photos (${img.author} · ${img.licence})" else "Could not save image")
                            }
                        },
                        onCopyLink = { img ->
                            SparkMediaExportUtil.copyPlainText(context, img.sourceUrl, "Image link")
                            onToast("Image link copied")
                        },
                        onAskAbout = { img -> onAskPrompt("Tell me more about this image: ${img.title} (${img.domain})") }
                    )
                        Column(
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            displayImages.getOrNull(1)?.let { img1 ->
                                ImageTileWithMenu(
                                    image = img1,
                                    modifier = Modifier.weight(1f).fillMaxWidth(),
                                    showMenu = contextMenuIndex == 1,
                                    onTap = { viewerStartIndex = 1 },
                                    onLongPress = { contextMenuIndex = 1 },
                                    onDismissMenu = { contextMenuIndex = null },
                                    onImageError = { failedUrls[img1.url] = true },
                                    onDownload = { img ->
                                        scope.launch {
                                            val r = SparkMediaExportUtil.downloadRemoteImageToGallery(context, img.url, img.title)
                                            onToast(if (r.isSuccess) "Saved to Photos (${img.author})" else "Save failed")
                                        }
                                    },
                                    onCopyLink = { img ->
                                        SparkMediaExportUtil.copyPlainText(context, img.sourceUrl, "Image link")
                                        onToast("Image link copied")
                                    },
                                    onAskAbout = { img -> onAskPrompt("Tell me more about this image: ${img.title}") }
                                )
                            }
                            displayImages.getOrNull(2)?.let { img2 ->
                                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                    ImageTileWithMenu(
                                        image = img2,
                                        modifier = Modifier.fillMaxSize(),
                                        showMenu = contextMenuIndex == 2,
                                        onTap = { viewerStartIndex = 2 },
                                        onLongPress = { contextMenuIndex = 2 },
                                        onDismissMenu = { contextMenuIndex = null },
                                        onImageError = { failedUrls[img2.url] = true },
                                        onDownload = { img ->
                                            scope.launch {
                                                val r = SparkMediaExportUtil.downloadRemoteImageToGallery(context, img.url, img.title)
                                                onToast(if (r.isSuccess) "Saved to Photos (${img.author})" else "Save failed")
                                            }
                                        },
                                        onCopyLink = { img ->
                                            SparkMediaExportUtil.copyPlainText(context, img.sourceUrl, "Image link")
                                            onToast("Image link copied")
                                        },
                                        onAskAbout = { img -> onAskPrompt("Tell me more about this image: ${img.title}") }
                                    )
                                    if (extraCount > 0) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(Color.Black.copy(alpha = 0.48f))
                                                .clickable { viewerStartIndex = 2 },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = "+$extraCount",
                                                fontFamily = InterFont,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 20.sp,
                                                color = Color.White
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            ImageBlockLayout.HERO -> {
                val hero = displayImages.first()
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 180.dp, max = 260.dp)
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(18.dp))
                        .border(0.75.dp, borderColor, RoundedCornerShape(18.dp))
                ) {
                    ImageTileWithMenu(
                        image = hero,
                        modifier = Modifier.fillMaxSize(),
                        showMenu = contextMenuIndex == 0,
                        onTap = { viewerStartIndex = 0 },
                        onLongPress = { contextMenuIndex = 0 },
                        onDismissMenu = { contextMenuIndex = null },
                        onImageError = { failedUrls[hero.url] = true },
                        onDownload = { img ->
                            scope.launch {
                                val r = SparkMediaExportUtil.downloadRemoteImageToGallery(context, img.url, img.title)
                                onToast(if (r.isSuccess) "Saved to Photos (${img.author})" else "Save failed")
                            }
                        },
                        onCopyLink = { img ->
                            SparkMediaExportUtil.copyPlainText(context, img.sourceUrl, "Image link")
                            onToast("Image link copied")
                        },
                        onAskAbout = { img -> onAskPrompt("Tell me more about this image: ${img.title}") }
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.65f))))
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = hero.title,
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.5.sp,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            ImageBlockLayout.PAIR -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    displayImages.take(2).forEachIndexed { idx, img ->
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(16.dp))
                                .background(surfaceBg)
                                .border(0.75.dp, borderColor, RoundedCornerShape(16.dp))
                                .clickable { viewerStartIndex = idx }
                        ) {
                            AsyncImage(
                                model = img.thumbUrl,
                                contentDescription = img.title,
                                contentScale = ContentScale.Crop,
                                onError = { failedUrls[img.url] = true },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(4f / 3f)
                            )
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = img.title,
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = primaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = img.caption ?: img.domain,
                                    fontFamily = InterFont,
                                    fontSize = 11.5.sp,
                                    lineHeight = 15.5.sp,
                                    color = secondaryText,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            ImageBlockLayout.THUMBS -> {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (payload.title.isNotBlank()) {
                        Text(
                            text = payload.title.uppercase(),
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            letterSpacing = 0.8.sp,
                            color = accentBlue,
                            modifier = Modifier.padding(horizontal = 2.dp)
                        )
                    }
                    displayImages.take(8).forEachIndexed { idx, img ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(surfaceBg)
                                .border(0.75.dp, borderColor, RoundedCornerShape(16.dp))
                                .clickable { viewerStartIndex = idx }
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AsyncImage(
                                model = img.thumbUrl,
                                contentDescription = img.title,
                                contentScale = ContentScale.Crop,
                                onError = { failedUrls[img.url] = true },
                                modifier = Modifier
                                    .size(84.dp)
                                    .clip(RoundedCornerShape(12.dp))
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = img.title,
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    lineHeight = 19.sp,
                                    color = primaryText,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = img.caption?.takeIf { it.isNotBlank() } ?: "${img.author} · ${img.domain}",
                                    fontFamily = InterFont,
                                    fontSize = 12.5.sp,
                                    lineHeight = 17.sp,
                                    color = secondaryText,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(accentBlue.copy(alpha = 0.12f))
                                            .clickable { onOpenUrl(img.sourceUrl) }
                                            .padding(horizontal = 7.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = img.domain,
                                            fontFamily = InterFont,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 11.sp,
                                            color = accentBlue,
                                            maxLines = 1
                                        )
                                    }
                                    if (img.author.isNotBlank() && !img.author.equals(img.domain, ignoreCase = true)) {
                                        Text(
                                            text = img.author,
                                            fontFamily = InterFont,
                                            fontSize = 11.sp,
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

            ImageBlockLayout.CAROUSEL -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    displayImages.forEachIndexed { idx, img ->
                        Box(
                            modifier = Modifier
                                .width(240.dp)
                                .height(160.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .border(0.75.dp, borderColor, RoundedCornerShape(16.dp))
                                .clickable { viewerStartIndex = idx }
                        ) {
                            AsyncImage(
                                model = img.thumbUrl,
                                contentDescription = img.title,
                                contentScale = ContentScale.Crop,
                                onError = { failedUrls[img.url] = true },
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .fillMaxWidth()
                                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.65f))))
                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = img.title,
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.5.sp,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // Attribution row + §7 N1 "See all (N)" Gallery trigger
        val providers = remember(displayImages) { displayImages.map { it.domain }.distinct().take(2).joinToString(" · ") }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Photos via $providers",
                fontFamily = InterFont,
                fontSize = 11.5.sp,
                color = secondaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (blocksV11 && displayImages.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(accentBlue.copy(alpha = 0.13f))
                        .clickable {
                            SparkHaptics.tick(context)
                            showGallery = true
                        }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag("spark_images_see_all_btn"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.GridView,
                        contentDescription = "See all images",
                        tint = accentBlue,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "See all (${displayImages.size})",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        color = accentBlue
                    )
                }
            }
        }
    }

    if (showGallery) {
        SparkImageGalleryDialog(
            title = payload.title,
            images = displayImages,
            isLoadingMore = isLoadingMore,
            onDismiss = { showGallery = false },
            onOpenImage = { idx -> viewerStartIndex = idx },
            onLoadMore = {
                if (!isLoadingMore) {
                    isLoadingMore = true
                    scope.launch {
                        val nextPage = currentPage + 1
                        val more = SparkImageServiceClient.resolveImages(
                            payload = payload,
                            contextSources = sourceChips,
                            page = nextPage
                        )
                        val existingUrls = images.map { it.url }.toHashSet()
                        val uniqueNew = more.filter { existingUrls.add(it.url) }
                        if (uniqueNew.isNotEmpty()) {
                            images = images + uniqueNew
                            currentPage = nextPage
                        } else {
                            onToast("No more images found")
                        }
                        isLoadingMore = false
                    }
                }
            },
            onToast = onToast
        )
    }

    viewerStartIndex?.let { startIdx ->
        SparkImageFullscreenViewer(
            images = displayImages,
            initialIndex = startIdx.coerceIn(0, (displayImages.size - 1).coerceAtLeast(0)),
            onDismiss = { viewerStartIndex = null },
            onOpenUrl = onOpenUrl,
            onAskAboutImage = { img ->
                viewerStartIndex = null
                onAskPrompt("Tell me more about this image: ${img.title} (${img.domain})")
            },
            onFindSimilar = { img ->
                viewerStartIndex = null
                onAskPrompt("Show more images similar to: ${img.title}")
            },
            onToast = onToast
        )
    }
}

/**
 * §7 N1 — Full-Screen Image Gallery with 2-column grid, source domain badges,
 * `"Load more"` pagination, and multi-select batch Download / Share.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SparkImageGalleryDialog(
    title: String,
    images: List<SparkResolvedImage>,
    isLoadingMore: Boolean,
    onDismiss: () -> Unit,
    onOpenImage: (Int) -> Unit,
    onLoadMore: () -> Unit,
    onToast: (String) -> Unit
) {
    val tokens = LocalSparkTokens.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var multiSelectMode by remember { mutableStateOf(false) }
    val selectedUrls = remember { mutableStateListOf<String>() }

    val bg = if (tokens.isDark) Color(0xFF0A0B0F) else Color(0xFFFFFFFF)
    val subBg = if (tokens.isDark) Color(0xFF151720) else Color(0xFFF3F5FA)
    val borderColor = if (tokens.isDark) Color(0xFF262A36) else Color(0xFFE3E6EE)
    val primaryText = if (tokens.isDark) Color(0xFFF5F6FA) else Color(0xFF111216)
    val secondaryText = if (tokens.isDark) Color(0xFF9CA3AF) else Color(0xFF5F636E)
    val accentBlue = if (tokens.isDark) Color(0xFF5AC8FA) else Color(0xFF007AFF)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(bg)
                .statusBarsPadding()
                .navigationBarsPadding()
                .testTag("spark_image_gallery_dialog")
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(subBg)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(bg)
                        .clickable {
                            if (multiSelectMode) {
                                multiSelectMode = false
                                selectedUrls.clear()
                            } else {
                                onDismiss()
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close gallery", tint = primaryText, modifier = Modifier.size(19.dp))
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (multiSelectMode) "${selectedUrls.size} selected" else title.ifBlank { "Gallery" },
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.5.sp,
                        color = primaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${images.size} photos",
                        fontFamily = InterFont,
                        fontSize = 11.5.sp,
                        color = secondaryText
                    )
                }

                if (!multiSelectMode) {
                    Box(
                        modifier = Modifier
                            .heightIn(min = 38.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(bg)
                            .border(0.75.dp, borderColor, RoundedCornerShape(999.dp))
                            .clickable {
                                SparkHaptics.tick(context)
                                multiSelectMode = true
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Select", fontFamily = InterFont, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, color = primaryText)
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(
                            modifier = Modifier
                                .heightIn(min = 38.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(accentBlue)
                                .clickable(enabled = selectedUrls.isNotEmpty()) {
                                    SparkHaptics.tick(context)
                                    val chosen = images.filter { selectedUrls.contains(it.url) }
                                    scope.launch {
                                        var saved = 0
                                        chosen.forEach { img ->
                                            if (SparkMediaExportUtil.downloadRemoteImageToGallery(context, img.url, img.title).isSuccess) {
                                                saved += 1
                                            }
                                        }
                                        onToast("Saved $saved of ${chosen.size} photos to Photos/SparkAI")
                                        multiSelectMode = false
                                        selectedUrls.clear()
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Download", fontFamily = InterFont, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = Color.White)
                        }
                        Box(
                            modifier = Modifier
                                .heightIn(min = 38.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(bg)
                                .border(0.75.dp, borderColor, RoundedCornerShape(999.dp))
                                .clickable(enabled = selectedUrls.isNotEmpty()) {
                                    val chosen = images.filter { selectedUrls.contains(it.url) }
                                    val text = chosen.joinToString("\n") { "${it.title}: ${it.sourceUrl}" }
                                    SparkMediaExportUtil.sharePlainText(context, text, "Share selected images")
                                }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Share", fontFamily = InterFont, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = primaryText)
                        }
                    }
                }
            }

            HorizontalDivider(color = borderColor, thickness = 0.75.dp)

            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                itemsIndexed(images, key = { idx, item -> "${idx}_${item.url}" }) { idx, img ->
                    val isSelected = selectedUrls.contains(img.url)
                    // Vary aspect ratio slightly per tile for editorial masonry feel
                    val ratio = if (idx % 3 == 0) 0.82f else 1.05f
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(ratio)
                            .clip(RoundedCornerShape(16.dp))
                            .background(subBg)
                            .border(
                                width = if (isSelected) 2.dp else 0.75.dp,
                                color = if (isSelected) accentBlue else borderColor,
                                shape = RoundedCornerShape(16.dp)
                            )
                            .combinedClickable(
                                onClick = {
                                    if (multiSelectMode) {
                                        if (isSelected) selectedUrls.remove(img.url) else selectedUrls.add(img.url)
                                    } else {
                                        onOpenImage(idx)
                                    }
                                },
                                onLongClick = {
                                    SparkHaptics.tick(context)
                                    multiSelectMode = true
                                    if (!isSelected) selectedUrls.add(img.url)
                                }
                            )
                    ) {
                        AsyncImage(
                            model = img.thumbUrl,
                            contentDescription = img.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        // Domain badge at bottom left
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(7.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color.Black.copy(alpha = 0.66f))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = img.domain,
                                fontFamily = InterFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 10.5.sp,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (multiSelectMode) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(8.dp)
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.55f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (isSelected) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                                    contentDescription = if (isSelected) "Selected" else "Not selected",
                                    tint = if (isSelected) accentBlue else Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Bottom "Load more" footer button
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(subBg)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 46.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(accentBlue.copy(alpha = 0.14f))
                        .border(0.8.dp, accentBlue.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                        .clickable(enabled = !isLoadingMore) {
                            SparkHaptics.tick(context)
                            onLoadMore()
                        }
                        .testTag("spark_gallery_load_more_btn"),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isLoadingMore) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = accentBlue
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Loading more…", fontFamily = InterFont, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, color = accentBlue)
                    } else {
                        Text("Load more photos", fontFamily = InterFont, fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = accentBlue)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ImageTileWithMenu(
    image: SparkResolvedImage,
    modifier: Modifier,
    showMenu: Boolean,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onDismissMenu: () -> Unit,
    onImageError: () -> Unit = {},
    onDownload: (SparkResolvedImage) -> Unit,
    onCopyLink: (SparkResolvedImage) -> Unit,
    onAskAbout: (SparkResolvedImage) -> Unit
) {
    Box(
        modifier = modifier
            .combinedClickable(
                onClick = onTap,
                onLongClick = onLongPress
            )
    ) {
        AsyncImage(
            model = image.thumbUrl,
            contentDescription = image.title,
            contentScale = ContentScale.Crop,
            onError = { onImageError() },
            modifier = Modifier.fillMaxSize()
        )
        DropdownMenu(expanded = showMenu, onDismissRequest = onDismissMenu) {
            DropdownMenuItem(
                text = { Text("Save to Photos", fontFamily = InterFont, fontSize = 13.sp) },
                onClick = {
                    onDismissMenu()
                    onDownload(image)
                }
            )
            DropdownMenuItem(
                text = { Text("Copy link", fontFamily = InterFont, fontSize = 13.sp) },
                onClick = {
                    onDismissMenu()
                    onCopyLink(image)
                }
            )
            DropdownMenuItem(
                text = { Text("Ask about this image", fontFamily = InterFont, fontSize = 13.sp) },
                onClick = {
                    onDismissMenu()
                    onAskAbout(image)
                }
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun SparkImageFullscreenViewer(
    images: List<SparkResolvedImage>,
    initialIndex: Int,
    onDismiss: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onAskAboutImage: (SparkResolvedImage) -> Unit,
    onFindSimilar: (SparkResolvedImage) -> Unit,
    onToast: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pagerState = rememberPagerState(initialPage = initialIndex.coerceIn(0, (images.size - 1).coerceAtLeast(0))) {
        images.size
    }
    var showDetailsSheet by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        SparkOutputAnalytics.log("image_opened", "count" to images.size.toString())
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val currentImage = images.getOrElse(pagerState.currentPage) { images.first() }
        var dismissDragY by remember { mutableFloatStateOf(0f) }
        val swipeAlpha = (1f - (dismissDragY / 420f)).coerceIn(0.35f, 1f)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = swipeAlpha))
                .statusBarsPadding()
                .navigationBarsPadding()
                .graphicsLayer {
                    translationY = dismissDragY
                    alpha = swipeAlpha
                }
                .testTag("spark_image_fullscreen_viewer")
        ) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                val img = images[page]
                var scale by remember(page) { mutableFloatStateOf(1f) }
                var offset by remember(page) { mutableStateOf(Offset.Zero) }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(page) {
                            detectTapGestures(
                                onDoubleTap = {
                                    if (scale > 1.2f) {
                                        scale = 1f
                                        offset = Offset.Zero
                                    } else {
                                        scale = 2.4f
                                    }
                                }
                            )
                        }
                        .pointerInput(page) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val nextScale = (scale * zoom).coerceIn(1f, 4f)
                                scale = nextScale
                                if (nextScale > 1.05f) {
                                    dismissDragY = 0f
                                    offset = Offset(
                                        x = (offset.x + pan.x).coerceIn(-600f, 600f),
                                        y = (offset.y + pan.y).coerceIn(-600f, 600f)
                                    )
                                } else {
                                    offset = Offset.Zero
                                    if (pan.y > 0f || dismissDragY > 0f) {
                                        dismissDragY = (dismissDragY + pan.y).coerceAtLeast(0f)
                                    }
                                }
                            }
                        }
                        .pointerInput(page) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    if (event.changes.all { !it.pressed } && dismissDragY > 0f) {
                                        if (dismissDragY > 110.dp.toPx()) {
                                            onDismiss()
                                        } else {
                                            dismissDragY = 0f
                                        }
                                    }
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    AsyncImage(
                        model = img.url,
                        contentDescription = img.title,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                translationX = offset.x
                                translationY = offset.y
                            }
                    )
                }
            }

            // Top bar: close + counter + details (48dp touch targets)
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent)))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.14f))
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close viewer", tint = Color.White, modifier = Modifier.size(20.dp))
                }
                Text(
                    text = "${pagerState.currentPage + 1} / ${images.size}",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    color = Color.White
                )
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.14f))
                        .clickable { showDetailsSheet = true },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Outlined.Info, contentDescription = "Image details", tint = Color.White, modifier = Modifier.size(20.dp))
                }
            }

            // Bottom action bar: Save, Share, Copy, Source, Ask, Similar
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.86f))))
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = currentImage.title,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.5.sp,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${currentImage.author} · ${currentImage.domain} · ${currentImage.licence}",
                    fontFamily = InterFont,
                    fontSize = 12.sp,
                    color = Color.White.copy(alpha = 0.72f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ViewerActionPill(icon = Icons.Outlined.Download, label = "Download") {
                        SparkHaptics.tick(context)
                        scope.launch {
                            val r = SparkMediaExportUtil.downloadRemoteImageToGallery(context, currentImage.url, currentImage.title)
                            SparkOutputAnalytics.log("image_downloaded", "provider" to currentImage.provider)
                            onToast(
                                if (r.isSuccess) "Saved to Photos · Attribution: ${currentImage.author} (${currentImage.licence})"
                                else "Download failed"
                            )
                        }
                    }
                    ViewerActionPill(icon = Icons.Outlined.Share, label = "Share") {
                        SparkHaptics.tick(context)
                        SparkMediaExportUtil.sharePlainText(context, "${currentImage.title}\n${currentImage.sourceUrl}")
                    }
                    ViewerActionPill(icon = Icons.Outlined.ContentCopy, label = "Copy link") {
                        SparkHaptics.tick(context)
                        SparkMediaExportUtil.copyPlainText(context, currentImage.sourceUrl, "Image link")
                        onToast("Link copied")
                    }
                    ViewerActionPill(icon = Icons.AutoMirrored.Outlined.OpenInNew, label = "Source") {
                        SparkHaptics.tick(context)
                        onOpenUrl(currentImage.sourceUrl)
                    }
                    ViewerActionPill(icon = Icons.Outlined.AutoAwesome, label = "Ask about this") {
                        SparkHaptics.tick(context)
                        onAskAboutImage(currentImage)
                    }
                    ViewerActionPill(icon = Icons.Outlined.ImageSearch, label = "Find similar") {
                        SparkHaptics.tick(context)
                        onFindSimilar(currentImage)
                    }
                }
            }
        }
    }

    if (showDetailsSheet) {
        val currentImage = images.getOrElse(pagerState.currentPage) { images.first() }
        ModalBottomSheet(onDismissRequest = { showDetailsSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Image Details & Attribution", fontFamily = InterFont, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                HorizontalDivider()
                Text("Title: ${currentImage.title}", fontFamily = InterFont, fontSize = 14.sp)
                Text("Author / Source: ${currentImage.author} (${currentImage.domain})", fontFamily = InterFont, fontSize = 14.sp)
                Text("Licence: ${currentImage.licence}", fontFamily = InterFont, fontSize = 14.sp)
                if (currentImage.width > 0 && currentImage.height > 0) {
                    Text("Resolution: ${currentImage.width} × ${currentImage.height}", fontFamily = InterFont, fontSize = 14.sp)
                }
                Spacer(modifier = Modifier.height(10.dp))
            }
        }
    }
}

@Composable
private fun ViewerActionPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .heightIn(min = 38.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(Color.White.copy(alpha = 0.16f))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(imageVector = icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(15.dp))
        Text(text = label, fontFamily = InterFont, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, color = Color.White)
    }
}
