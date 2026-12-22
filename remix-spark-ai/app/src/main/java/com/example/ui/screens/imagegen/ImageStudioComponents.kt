package com.example.ui.screens.imagegen

import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.imagegen.AspectRatio
import com.example.data.imagegen.GeneratedImageItem
import com.example.data.imagegen.ImagineStyleTemplate
import com.example.ui.components.SparkCloseButton
import com.example.ui.components.SparkPillButton
import com.example.ui.components.SparkPillStyle
import com.example.ui.components.SparkTokens
import com.example.ui.components.sparkClickable
import com.example.util.rememberIsReduceMotion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Resolves numeric aspect ratio (width / height) for aspect-ratio-locked frames.
 */
fun resolveAspectRatioFloat(ratioString: String): Float {
    return AspectRatio.fromString(ratioString).aspectFloat
}

/**
 * Style Template Card in the 2-column Imagine Studio grid.
 * - 16dp corner radius
 * - 3:4 aspect ratio
 * - 1dp `#E5E5EA` border (or 2dp Spark Blue `#007AFF` border when selected)
 * - Bespoke art-direction preview artwork + bottom gradient + clean title (`14sp`, `FontWeight.SemiBold`, `#FFFFFF`)
 * - `Photo +` badge if `requiresPhoto == true`
 */
@Composable
fun ImagineStyleTemplateCard(
    template: ImagineStyleTemplate,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val sparkBlue = SparkTokens.sparkBlue()
    val cardShape = RoundedCornerShape(16.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(0.75f) // 3:4 aspect ratio
            .testTag("imagine_template_${template.id}")
            .clip(cardShape)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) sparkBlue else SparkTokens.border(),
                shape = cardShape
            )
            .sparkClickable(
                pressedScale = 0.97f,
                enforceMinTouchTarget = true,
                contentDescription = "${template.title}, ${template.subtitle}",
                traceTag = "ImagineTemplate:${template.id}",
                onClick = onClick
            )
    ) {
        // Art-direction preview canvas
        ImagineTemplatePreviewArt(
            templateId = template.id,
            modifier = Modifier.fillMaxSize()
        )

        // Subtle bottom gradient for crisp white typography
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        0.48f to Color.Black.copy(alpha = 0.08f),
                        1.0f to Color.Black.copy(alpha = 0.72f)
                    )
                )
        )

        // Top badges row: Photo + badge (left) and Selected check badge (right)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (template.requiresPhoto) {
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.55f),
                    border = androidx.compose.foundation.BorderStroke(
                        0.8.dp,
                        Color.White.copy(alpha = 0.35f)
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.AddPhotoAlternate,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Photo +",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            } else {
                Spacer(modifier = Modifier.size(1.dp))
            }

            if (selected) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(sparkBlue, CircleShape)
                        .border(1.5.dp, Color.White, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = "Selected",
                        tint = Color.White,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }

        // Bottom Title & Subtitle
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            Text(
                text = template.title,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = template.subtitle,
                color = Color.White.copy(alpha = 0.82f),
                fontSize = 11.sp,
                fontWeight = FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Bespoke procedural art-direction canvas for each of the 14 Imagine Studio templates.
 * Renders rich, distinct editorial compositions (studio lighting, neon cityscapes, watercolor washes,
 * architectural lines, minimal vector badges, etc.) without any bundled binary bloat.
 */
@Composable
private fun ImagineTemplatePreviewArt(
    templateId: String,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height

        when (templateId) {
            "3d_figurine" -> {
                drawRect(
                    brush = Brush.linearGradient(
                        listOf(Color(0xFF4F46E5), Color(0xFF7C3AED), Color(0xFFEC4899)),
                        start = Offset.Zero,
                        end = Offset(w, h)
                    )
                )
                // Collectible display box frame
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.18f),
                    topLeft = Offset(w * 0.18f, h * 0.14f),
                    size = Size(w * 0.64f, h * 0.58f),
                    cornerRadius = CornerRadius(24f, 24f),
                    style = Stroke(width = 3f)
                )
                // Character head + body silhouette in glossy 3D vinyl style
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(Color(0xFFFFF1F2), Color(0xFFF43F5E)),
                        center = Offset(w * 0.46f, h * 0.34f),
                        radius = w * 0.18f
                    ),
                    radius = w * 0.15f,
                    center = Offset(w * 0.5f, h * 0.36f)
                )
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.88f),
                    topLeft = Offset(w * 0.36f, h * 0.50f),
                    size = Size(w * 0.28f, h * 0.18f),
                    cornerRadius = CornerRadius(20f, 20f)
                )
            }

            "studio_portrait" -> {
                drawRect(
                    brush = Brush.verticalGradient(
                        listOf(Color(0xFF1F2937), Color(0xFF111827), Color(0xFF030712))
                    )
                )
                // Warm Rembrandt key-light halo
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(Color(0xFFF59E0B).copy(alpha = 0.55f), Color.Transparent),
                        center = Offset(w * 0.35f, h * 0.35f),
                        radius = w * 0.55f
                    ),
                    radius = w * 0.55f,
                    center = Offset(w * 0.35f, h * 0.35f)
                )
                // Portrait bust silhouette
                drawCircle(
                    color = Color(0xFFE5E7EB).copy(alpha = 0.9f),
                    radius = w * 0.14f,
                    center = Offset(w * 0.5f, h * 0.36f)
                )
                drawRoundRect(
                    color = Color(0xFF9CA3AF).copy(alpha = 0.85f),
                    topLeft = Offset(w * 0.30f, h * 0.52f),
                    size = Size(w * 0.40f, h * 0.24f),
                    cornerRadius = CornerRadius(32f, 32f)
                )
            }

            "anime_scene" -> {
                drawRect(
                    brush = Brush.verticalGradient(
                        listOf(Color(0xFF0EA5E9), Color(0xFF6366F1), Color(0xFFF43F5E))
                    )
                )
                // Golden hour sun & dramatic cumulus clouds
                drawCircle(
                    color = Color(0xFFFEF08A).copy(alpha = 0.92f),
                    radius = w * 0.16f,
                    center = Offset(w * 0.65f, h * 0.32f)
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.78f),
                    radius = w * 0.22f,
                    center = Offset(w * 0.32f, h * 0.48f)
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.85f),
                    radius = w * 0.18f,
                    center = Offset(w * 0.52f, h * 0.50f)
                )
            }

            "plush_toy" -> {
                drawRect(
                    brush = Brush.linearGradient(
                        listOf(Color(0xFFFBBF24), Color(0xFFF59E0B), Color(0xFFEA580C))
                    )
                )
                // Cute plush ears & head
                drawCircle(
                    color = Color(0xFFFFFBEB),
                    radius = w * 0.08f,
                    center = Offset(w * 0.36f, h * 0.28f)
                )
                drawCircle(
                    color = Color(0xFFFFFBEB),
                    radius = w * 0.08f,
                    center = Offset(w * 0.64f, h * 0.28f)
                )
                drawCircle(
                    color = Color(0xFFFEF3C7),
                    radius = w * 0.20f,
                    center = Offset(w * 0.5f, h * 0.42f)
                )
                // Button eyes
                drawCircle(
                    color = Color(0xFF1F2937),
                    radius = w * 0.025f,
                    center = Offset(w * 0.44f, h * 0.40f)
                )
                drawCircle(
                    color = Color(0xFF1F2937),
                    radius = w * 0.025f,
                    center = Offset(w * 0.56f, h * 0.40f)
                )
            }

            "cyberpunk_neon" -> {
                drawRect(
                    brush = Brush.verticalGradient(
                        listOf(Color(0xFF090D16), Color(0xFF1E1B4B), Color(0xFF311042))
                    )
                )
                // Neon cyan & magenta skyline bars
                drawRect(
                    color = Color(0xFF06B6D4).copy(alpha = 0.85f),
                    topLeft = Offset(w * 0.18f, h * 0.24f),
                    size = Size(w * 0.14f, h * 0.46f)
                )
                drawRect(
                    color = Color(0xFFEC4899).copy(alpha = 0.85f),
                    topLeft = Offset(w * 0.38f, h * 0.16f),
                    size = Size(w * 0.18f, h * 0.54f)
                )
                drawRect(
                    color = Color(0xFF8B5CF6).copy(alpha = 0.85f),
                    topLeft = Offset(w * 0.62f, h * 0.30f),
                    size = Size(w * 0.16f, h * 0.40f)
                )
            }

            "cinematic_film" -> {
                drawRect(
                    brush = Brush.linearGradient(
                        listOf(Color(0xFF0F172A), Color(0xFF1E293B), Color(0xFF334155))
                    )
                )
                // Anamorphic horizontal lens flare streak
                drawLine(
                    brush = Brush.horizontalGradient(
                        listOf(Color.Transparent, Color(0xFF38BDF8), Color.White, Color(0xFF38BDF8), Color.Transparent)
                    ),
                    start = Offset(w * 0.08f, h * 0.42f),
                    end = Offset(w * 0.92f, h * 0.42f),
                    strokeWidth = 6f
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(Color.White.copy(alpha = 0.85f), Color(0xFF0284C7).copy(alpha = 0.2f), Color.Transparent),
                        center = Offset(w * 0.5f, h * 0.42f),
                        radius = w * 0.22f
                    ),
                    radius = w * 0.22f,
                    center = Offset(w * 0.5f, h * 0.42f)
                )
            }

            "product_shot" -> {
                drawRect(
                    brush = Brush.verticalGradient(
                        listOf(Color(0xFFE2E8F0), Color(0xFFCBD5E1), Color(0xFF64748B))
                    )
                )
                // Podium pedestal
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.92f),
                    topLeft = Offset(w * 0.22f, h * 0.52f),
                    size = Size(w * 0.56f, h * 0.14f),
                    cornerRadius = CornerRadius(12f, 12f)
                )
                // Sleek bottle/object on pedestal
                drawRoundRect(
                    color = Color(0xFF0F172A),
                    topLeft = Offset(w * 0.38f, h * 0.24f),
                    size = Size(w * 0.24f, h * 0.28f),
                    cornerRadius = CornerRadius(14f, 14f)
                )
            }

            "minimal_logo" -> {
                drawRect(
                    brush = Brush.linearGradient(
                        listOf(Color(0xFF18181B), Color(0xFF27272A), Color(0xFF3F3F46))
                    )
                )
                // Geometric vector mark
                drawCircle(
                    color = Color.White,
                    radius = w * 0.20f,
                    center = Offset(w * 0.5f, h * 0.40f),
                    style = Stroke(width = 6f)
                )
                drawCircle(
                    color = Color(0xFF007AFF),
                    radius = w * 0.08f,
                    center = Offset(w * 0.5f, h * 0.40f)
                )
            }

            "retro_poster" -> {
                drawRect(
                    brush = Brush.verticalGradient(
                        listOf(Color(0xFFEA580C), Color(0xFFDC2626), Color(0xFF7C2D12))
                    )
                )
                // Retro sun stripes
                drawCircle(
                    color = Color(0xFFFEF3C7),
                    radius = w * 0.22f,
                    center = Offset(w * 0.5f, h * 0.40f)
                )
                val mountain = Path().apply {
                    moveTo(w * 0.15f, h * 0.65f)
                    lineTo(w * 0.45f, h * 0.38f)
                    lineTo(w * 0.72f, h * 0.65f)
                    close()
                }
                drawPath(mountain, color = Color(0xFF431407))
            }

            "dreamy_wallpaper" -> {
                drawRect(
                    brush = Brush.linearGradient(
                        listOf(Color(0xFF312E81), Color(0xFF6D28D9), Color(0xFFEC4899), Color(0xFFF43F5E)),
                        start = Offset.Zero,
                        end = Offset(w, h)
                    )
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(Color.White.copy(alpha = 0.55f), Color.Transparent),
                        center = Offset(w * 0.65f, h * 0.30f),
                        radius = w * 0.35f
                    ),
                    radius = w * 0.35f,
                    center = Offset(w * 0.65f, h * 0.30f)
                )
            }

            "watercolor_art" -> {
                drawRect(
                    brush = Brush.linearGradient(
                        listOf(Color(0xFF14B8A6), Color(0xFF0EA5E9), Color(0xFFA855F7))
                    )
                )
                drawCircle(
                    color = Color(0xFFFDF2F8).copy(alpha = 0.45f),
                    radius = w * 0.25f,
                    center = Offset(w * 0.38f, h * 0.36f)
                )
                drawCircle(
                    color = Color(0xFFFEF9C3).copy(alpha = 0.45f),
                    radius = w * 0.22f,
                    center = Offset(w * 0.60f, h * 0.44f)
                )
            }

            "pixel_art" -> {
                drawRect(color = Color(0xFF1E1B4B))
                val grid = 6
                val cellW = (w * 0.5f) / grid
                val startX = w * 0.25f
                val startY = h * 0.22f
                val palette = listOf(Color(0xFF22D3EE), Color(0xFFF43F5E), Color(0xFFFACC15))
                for (r in 0 until grid) {
                    for (c in 0 until grid) {
                        if ((r + c) % 2 == 0) {
                            drawRect(
                                color = palette[(r * grid + c) % palette.size],
                                topLeft = Offset(startX + c * cellW, startY + r * cellW),
                                size = Size(cellW * 0.88f, cellW * 0.88f)
                            )
                        }
                    }
                }
            }

            "architectural_render" -> {
                drawRect(
                    brush = Brush.verticalGradient(
                        listOf(Color(0xFF0284C7), Color(0xFF38BDF8), Color(0xFFE0F2FE))
                    )
                )
                // Cantilevered minimalist pavilion
                drawRect(
                    color = Color.White.copy(alpha = 0.92f),
                    topLeft = Offset(w * 0.16f, h * 0.36f),
                    size = Size(w * 0.68f, h * 0.06f)
                )
                drawRect(
                    color = Color(0xFFBAE6FD).copy(alpha = 0.75f),
                    topLeft = Offset(w * 0.24f, h * 0.42f),
                    size = Size(w * 0.52f, h * 0.18f)
                )
            }

            else -> {
                // Restyle Photo / default
                drawRect(
                    brush = Brush.linearGradient(
                        listOf(Color(0xFF007AFF), Color(0xFF5856D6), Color(0xFFFF2D55)),
                        start = Offset.Zero,
                        end = Offset(w, h)
                    )
                )
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.24f),
                    topLeft = Offset(w * 0.22f, h * 0.22f),
                    size = Size(w * 0.56f, h * 0.42f),
                    cornerRadius = CornerRadius(20f, 20f),
                    style = Stroke(width = 4f)
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.88f),
                    radius = w * 0.10f,
                    center = Offset(w * 0.5f, h * 0.42f)
                )
            }
        }
    }
}

/**
 * Aspect-ratio-locked generation placeholder card with soft shimmer wave,
 * centered status text "Creating your image…", and a Cancel pill button.
 * Contains ZERO fake percentages or stage logs.
 */
@Composable
fun ImagineGenerationShimmerCard(
    aspectRatio: String,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ratioFloat = remember(aspectRatio) { resolveAspectRatioFloat(aspectRatio) }
    val reduceMotion = rememberIsReduceMotion()
    val transition = rememberInfiniteTransition(label = "imagineShimmer")
    val shimmerProgress by transition.animateFloat(
        initialValue = -0.5f,
        targetValue = 1.5f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmerOffset"
    )

    val cardShape = RoundedCornerShape(16.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(ratioFloat)
            .testTag("imagine_generating_card")
            .clip(cardShape)
            .background(SparkTokens.secondaryBg(), cardShape)
            .border(1.dp, SparkTokens.border(), cardShape),
        contentAlignment = Alignment.Center
    ) {
        if (!reduceMotion) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val startX = w * shimmerProgress
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.White.copy(alpha = 0.55f),
                            Color.Transparent
                        ),
                        start = Offset(startX - w * 0.35f, 0f),
                        end = Offset(startX + w * 0.35f, h)
                    )
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(24.dp)
        ) {
            Icon(
                imageVector = Icons.Default.AutoFixHigh,
                contentDescription = null,
                tint = SparkTokens.secondaryText(),
                modifier = Modifier.size(28.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "Creating your image…",
                color = SparkTokens.secondaryText(),
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium
            )
            Spacer(modifier = Modifier.height(16.dp))
            SparkPillButton(
                text = "Cancel",
                onClick = onCancel,
                style = SparkPillStyle.Outline,
                visualHeight = 36.dp,
                testTag = "imagine_cancel_button"
            )
        }
    }
}

/**
 * Friendly inline error card inside the same aspect-ratio frame with Try again button.
 */
@Composable
fun ImagineErrorCard(
    errorMessage: String,
    aspectRatio: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ratioFloat = remember(aspectRatio) { resolveAspectRatioFloat(aspectRatio) }
    val cardShape = RoundedCornerShape(16.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(ratioFloat.coerceIn(0.75f, 1.5f))
            .testTag("imagine_error_card")
            .clip(cardShape)
            .background(SparkTokens.secondaryBg(), cardShape)
            .border(1.dp, SparkTokens.border(), cardShape)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Default.ErrorOutline,
                contentDescription = null,
                tint = SparkTokens.secondaryText(),
                modifier = Modifier.size(28.dp)
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = errorMessage,
                color = SparkTokens.primaryText(),
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(16.dp))
            SparkPillButton(
                text = "Try again",
                leadingIcon = Icons.Default.Refresh,
                onClick = onRetry,
                style = SparkPillStyle.Primary,
                visualHeight = 38.dp,
                testTag = "imagine_retry_button"
            )
        }
    }
}

/**
 * Generated Image Result Card:
 * - Smooth fade-in (`250ms`) of the real generated image inside the aspect-ratio frame
 * - Action bar: `Use in Chat`, `Save`, `Share`, `Regenerate`, `Edit`
 */
@Composable
fun GeneratedImageResultCard(
    item: GeneratedImageItem,
    onOpenFull: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit,
    onAskInChat: () -> Unit,
    onRegenerate: () -> Unit = {},
    onEdit: () -> Unit = {}
) {
    var bitmap by remember(item.filePath) { mutableStateOf<android.graphics.Bitmap?>(null) }
    val ratioFloat = remember(item.aspectRatio) { resolveAspectRatioFloat(item.aspectRatio) }

    LaunchedEffect(item.filePath) {
        withContext(Dispatchers.IO) {
            val file = File(item.filePath)
            if (file.exists()) {
                bitmap = BitmapFactory.decodeFile(file.absolutePath)
            }
        }
    }

    val cardShape = RoundedCornerShape(16.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("imagine_result_card")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(ratioFloat)
                .clip(cardShape)
                .background(SparkTokens.secondaryBg(), cardShape)
                .border(1.dp, SparkTokens.border(), cardShape)
                .sparkClickable(
                    pressedScale = 0.99f,
                    contentDescription = "Open generated image fullscreen",
                    traceTag = "ImagineResultImage",
                    onClick = onOpenFull
                )
        ) {
            androidx.compose.animation.AnimatedVisibility(
                visible = bitmap != null,
                enter = fadeIn(tween(250)),
                modifier = Modifier.fillMaxSize()
            ) {
                bitmap?.let { bmp ->
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = item.prompt,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Action Bar: Use in Chat, Save, Share, Regenerate, Edit
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SparkPillButton(
                text = "Use in Chat",
                leadingIcon = Icons.AutoMirrored.Filled.Send,
                onClick = onAskInChat,
                style = SparkPillStyle.Primary,
                visualHeight = 38.dp,
                testTag = "result_use_in_chat_button"
            )
            SparkPillButton(
                text = "Save",
                leadingIcon = Icons.Default.Download,
                onClick = onSave,
                style = SparkPillStyle.Secondary,
                visualHeight = 38.dp,
                testTag = "result_save_button"
            )
            SparkPillButton(
                text = "Share",
                leadingIcon = Icons.Default.Share,
                onClick = onShare,
                style = SparkPillStyle.Secondary,
                visualHeight = 38.dp,
                testTag = "result_share_button"
            )
            SparkPillButton(
                text = "Regenerate",
                leadingIcon = Icons.Default.Refresh,
                onClick = onRegenerate,
                style = SparkPillStyle.Secondary,
                visualHeight = 38.dp,
                testTag = "result_regenerate_button"
            )
            SparkPillButton(
                text = "Edit",
                leadingIcon = Icons.Default.Edit,
                onClick = onEdit,
                style = SparkPillStyle.Secondary,
                visualHeight = 38.dp,
                testTag = "result_edit_button"
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GalleryImageCard(
    item: GeneratedImageItem,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    var bitmap by remember(item.filePath) { mutableStateOf<android.graphics.Bitmap?>(null) }

    LaunchedEffect(item.filePath) {
        withContext(Dispatchers.IO) {
            val file = File(item.filePath)
            if (file.exists()) {
                val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                bitmap = BitmapFactory.decodeFile(file.absolutePath, opts)
            }
        }
    }

    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(shape)
            .background(SparkTokens.secondaryBg(), shape)
            .border(1.dp, SparkTokens.border(), shape)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onDelete
            )
    ) {
        bitmap?.let { bmp ->
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = item.prompt,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.55f to Color.Transparent,
                        1.0f to Color.Black.copy(alpha = 0.68f)
                    )
                )
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(10.dp)
        ) {
            Text(
                text = item.prompt,
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${item.style} · ${item.aspectRatio}",
                color = Color.White.copy(alpha = 0.78f),
                fontSize = 10.sp
            )
        }
    }
}

/**
 * Fullscreen Image Viewer with pinch-to-zoom (`detectTransformGestures`), pan,
 * SparkCloseButton at top-right, and bottom bar with Save, Share, Use in Chat, Delete.
 */
@Composable
fun ImageDetailDialog(
    item: GeneratedImageItem,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    onAskInChat: () -> Unit
) {
    var bitmap by remember(item.filePath) { mutableStateOf<android.graphics.Bitmap?>(null) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(item.filePath) {
        withContext(Dispatchers.IO) {
            val file = File(item.filePath)
            if (file.exists()) {
                bitmap = BitmapFactory.decodeFile(file.absolutePath)
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.94f))
        ) {
            // Zoomable / Pannable image canvas
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (scale > 1.05f) {
                                    scale = 1f
                                    offsetX = 0f
                                    offsetY = 0f
                                } else {
                                    scale = 2.2f
                                }
                            }
                        )
                    }
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val newScale = (scale * zoom).coerceIn(1f, 4f)
                            scale = newScale
                            if (newScale > 1.01f) {
                                offsetX += pan.x
                                offsetY += pan.y
                            } else {
                                offsetX = 0f
                                offsetY = 0f
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                bitmap?.let { bmp ->
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = item.prompt,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 72.dp)
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                translationX = offsetX
                                translationY = offsetY
                            }
                    )
                }
            }

            // Top bar with prompt summary & SparkCloseButton
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 20.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = item.prompt,
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${item.style} · ${item.aspectRatio}",
                        color = Color.White.copy(alpha = 0.72f),
                        fontSize = 12.sp
                    )
                }
                SparkCloseButton(
                    onClick = onDismiss,
                    visualSize = 40.dp,
                    contentDescription = "Close viewer",
                    testTag = "fullscreen_image_close"
                )
            }

            // Bottom pill bar: Use in Chat, Save, Share, Delete
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SparkPillButton(
                    text = "Use in Chat",
                    leadingIcon = Icons.AutoMirrored.Filled.Send,
                    onClick = onAskInChat,
                    style = SparkPillStyle.Selected,
                    visualHeight = 40.dp,
                    testTag = "fullscreen_use_in_chat"
                )
                SparkPillButton(
                    text = "Save",
                    leadingIcon = Icons.Default.Download,
                    onClick = onSave,
                    style = SparkPillStyle.Secondary,
                    visualHeight = 40.dp,
                    testTag = "fullscreen_save"
                )
                SparkPillButton(
                    text = "Share",
                    leadingIcon = Icons.Default.Share,
                    onClick = onShare,
                    style = SparkPillStyle.Secondary,
                    visualHeight = 40.dp,
                    testTag = "fullscreen_share"
                )
                SparkPillButton(
                    text = "Delete",
                    leadingIcon = Icons.Default.Delete,
                    onClick = onDelete,
                    style = SparkPillStyle.Secondary,
                    visualHeight = 40.dp,
                    testTag = "fullscreen_delete"
                )
            }
        }
    }
}
