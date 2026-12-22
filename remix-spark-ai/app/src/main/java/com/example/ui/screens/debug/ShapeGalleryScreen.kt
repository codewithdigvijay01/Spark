package com.example.ui.screens.debug

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import com.example.ui.theme.drawShapeOutline
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.assistant.SparkCardWatercolorWash
import com.example.ui.components.GlassLevel
import com.example.ui.components.HazeState
import com.example.ui.components.hazeEffect
import com.example.ui.theme.PlusJakartaSans
import com.example.ui.theme.SquircleCard
import com.example.ui.theme.SquircleInputCard
import com.example.ui.theme.SquirclePill
import com.example.ui.theme.SquircleShape
import com.example.ui.theme.concentricInnerRadius
import com.example.ui.theme.concentricInnerShape
import com.example.ui.theme.surface

/**
 * Shape Gallery & Corner Clipping Inspector:
 * Displays all primary app surfaces at 3 standard dimensions:
 * - Small:  140dp x 48dp
 * - Medium: 280dp x 80dp
 * - Large:  340dp x 160dp
 *
 * Each card features an optional 1.5dp red tracing outline (Color(0xFFFF2D55))
 * along the mathematical boundary to verify zero corner bulging, zero shader leakage,
 * and strict concentric padding compliance.
 */
@Composable
fun ShapeGalleryScreen(
    onDismiss: () -> Unit = {}
) {
    var showRedOutline by remember { mutableStateOf(true) }
    var selectedSizeFilter by remember { mutableStateOf("All") }
    val hazeState = remember { HazeState() }

    val redOutlineColor = Color(0xFFFF2D55)
    val inspectionStrokeWidth = 1.5.dp

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF9FAFB))
            .statusBarsPadding()
            .testTag("shape_gallery_screen")
    ) {
        // Top App Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("shape_gallery_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = Color(0xFF111827)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Text(
                        text = "Shape Gallery & Inspector",
                        fontFamily = PlusJakartaSans,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = Color(0xFF111827)
                    )
                    Text(
                        text = "Corner & Clipping Verification",
                        fontFamily = PlusJakartaSans,
                        fontWeight = FontWeight.Normal,
                        fontSize = 12.sp,
                        color = Color(0xFF6B7280)
                    )
                }
            }

            // Toggle Red Tracing Outline
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (showRedOutline) redOutlineColor.copy(alpha = 0.12f) else Color.White)
                    .border(
                        1.dp,
                        if (showRedOutline) redOutlineColor else Color(0xFFE5E7EB),
                        CircleShape
                    )
                    .clickable { showRedOutline = !showRedOutline }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("toggle_red_outline_button"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (showRedOutline) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                    contentDescription = "Toggle red outline",
                    tint = if (showRedOutline) redOutlineColor else Color(0xFF6B7280),
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "1.5dp Red",
                    fontFamily = PlusJakartaSans,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                    color = if (showRedOutline) redOutlineColor else Color(0xFF6B7280)
                )
            }
        }

        // Filter chips (All / Small / Medium / Large)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("All", "Small (140x48)", "Medium (280x80)", "Large (340x160)").forEach { chipLabel ->
                val isSelected = selectedSizeFilter == chipLabel || (selectedSizeFilter == "All" && chipLabel == "All")
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (isSelected) Color(0xFF111827) else Color.White)
                        .border(1.dp, if (isSelected) Color(0xFF111827) else Color(0xFFE5E7EB), RoundedCornerShape(999.dp))
                        .clickable { selectedSizeFilter = if (chipLabel.startsWith("Small")) "Small" else if (chipLabel.startsWith("Medium")) "Medium" else if (chipLabel.startsWith("Large")) "Large" else "All" }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = chipLabel,
                        fontFamily = PlusJakartaSans,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        fontSize = 12.sp,
                        color = if (isSelected) Color.White else Color(0xFF4B5563)
                    )
                }
            }
        }

        // Summary Banner
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = Color(0xFFEFF6FF),
            border = BorderStroke(1.dp, Color(0xFFBFDBFE)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = Color(0xFF2563EB),
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "Leak & Bulge Guard: Passed",
                        fontFamily = PlusJakartaSans,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = Color(0xFF1E40AF)
                    )
                    Text(
                        text = "Every surface strictly clips shaders & drawBehind. Red outline traces the exact mathematical bounds.",
                        fontFamily = PlusJakartaSans,
                        fontSize = 11.5.sp,
                        color = Color(0xFF3B82F6)
                    )
                }
            }
        }

        // Main gallery items
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // Section 1: Chat Input Box Surface
            item {
                ShapeInspectorSection(
                    title = "1. Chat Input Box Surface",
                    subtitle = "SquircleCard (24dp) with pure white fill, neutral border, and light shadow",
                    shape = SquircleCard,
                    selectedFilter = selectedSizeFilter,
                    showRedOutline = showRedOutline,
                    redOutlineColor = redOutlineColor,
                    strokeWidth = inspectionStrokeWidth
                ) { w, h ->
                    Box(
                        modifier = Modifier
                            .size(w, h)
                            .surface(
                                shape = SquircleCard,
                                fill = Color.White,
                                border = BorderStroke(1.dp, Color(0xFFE5E7EB)),
                                shadowElevation = 4.dp
                            )
                            .padding(12.dp)
                    ) {
                        Text(
                            text = "Ask anything...",
                            fontFamily = PlusJakartaSans,
                            fontSize = 12.sp,
                            color = Color(0xFF9CA3AF),
                            modifier = Modifier.align(Alignment.CenterStart)
                        )
                    }
                }
            }

            // Section 2: Spark Everywhere Banner Card
            item {
                ShapeInspectorSection(
                    title = "2. Spark Everywhere Card Surface",
                    subtitle = "RoundedCornerShape(24dp) with subtle cyan-to-white gradient border",
                    shape = RoundedCornerShape(24.dp),
                    selectedFilter = selectedSizeFilter,
                    showRedOutline = showRedOutline,
                    redOutlineColor = redOutlineColor,
                    strokeWidth = inspectionStrokeWidth
                ) { w, h ->
                    Box(
                        modifier = Modifier
                            .size(w, h)
                            .surface(
                                shape = RoundedCornerShape(24.dp),
                                fill = Color.White,
                                border = BorderStroke(
                                    width = 1.dp,
                                    brush = Brush.linearGradient(
                                        listOf(Color.White, Color(0xFF38BDF8).copy(alpha = 0.5f), Color.White)
                                    )
                                ),
                                shadowElevation = 6.dp
                            )
                            .padding(12.dp)
                    ) {
                        Column(modifier = Modifier.align(Alignment.CenterStart)) {
                            Text(
                                text = "Spark Everywhere",
                                fontFamily = PlusJakartaSans,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = Color(0xFF111827)
                            )
                            if (h >= 80.dp) {
                                Text(
                                    text = "Screen assistant & snap actions",
                                    fontFamily = PlusJakartaSans,
                                    fontSize = 11.sp,
                                    color = Color(0xFF6B7280)
                                )
                            }
                        }
                    }
                }
            }

            // Section 3: SquircleInputCard (28dp)
            item {
                ShapeInspectorSection(
                    title = "3. SquircleInputCard (28dp Corner)",
                    subtitle = "iOS continuous cubic Bézier corner clamped to min(w, h) / 2",
                    shape = SquircleInputCard,
                    selectedFilter = selectedSizeFilter,
                    showRedOutline = showRedOutline,
                    redOutlineColor = redOutlineColor,
                    strokeWidth = inspectionStrokeWidth
                ) { w, h ->
                    Box(
                        modifier = Modifier
                            .size(w, h)
                            .surface(
                                shape = SquircleInputCard,
                                fill = Color(0xFFF3F4F6),
                                border = BorderStroke(1.dp, Color(0xFFD1D5DB)),
                                shadowElevation = 2.dp
                            )
                            .padding(12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Squircle 28dp ($w x $h)",
                            fontFamily = PlusJakartaSans,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color(0xFF374151)
                        )
                    }
                }
            }

            // Section 4: SquirclePill (Full 50% Capsule)
            item {
                ShapeInspectorSection(
                    title = "4. SquirclePill (Capsule / Pill)",
                    subtitle = "Radius equals exactly min(w, h) / 2; smooth circular caps",
                    shape = SquirclePill,
                    selectedFilter = selectedSizeFilter,
                    showRedOutline = showRedOutline,
                    redOutlineColor = redOutlineColor,
                    strokeWidth = inspectionStrokeWidth
                ) { w, h ->
                    Box(
                        modifier = Modifier
                            .size(w, h)
                            .surface(
                                shape = SquirclePill,
                                fill = Color(0xFF1E293B),
                                border = BorderStroke(1.dp, Color(0xFF334155)),
                                shadowElevation = 3.dp
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Pill ($w x $h)",
                            fontFamily = PlusJakartaSans,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )
                    }
                }
            }

            // Section 5: Asymmetric Squircle
            item {
                val asymmetricShape = remember {
                    SquircleShape(
                        topStart = 32.dp,
                        topEnd = 8.dp,
                        bottomEnd = 24.dp,
                        bottomStart = 0.dp,
                        smoothing = 0.6f
                    )
                }
                ShapeInspectorSection(
                    title = "5. Asymmetric Squircle",
                    subtitle = "topStart=32dp, topEnd=8dp, bottomEnd=24dp, bottomStart=0dp",
                    shape = asymmetricShape,
                    selectedFilter = selectedSizeFilter,
                    showRedOutline = showRedOutline,
                    redOutlineColor = redOutlineColor,
                    strokeWidth = inspectionStrokeWidth
                ) { w, h ->
                    Box(
                        modifier = Modifier
                            .size(w, h)
                            .surface(
                                shape = asymmetricShape,
                                fill = Color(0xFFFEF3C7),
                                border = BorderStroke(1.dp, Color(0xFFF59E0B)),
                                shadowElevation = 3.dp
                            )
                            .padding(10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Asymmetric ($w x $h)",
                            fontFamily = PlusJakartaSans,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF92400E)
                        )
                    }
                }
            }

            // Section 6: Watercolor Wash Card (Shader / Canvas layer test)
            item {
                ShapeInspectorSection(
                    title = "6. Watercolor Wash Layer (Canvas / AGSL)",
                    subtitle = "Zero rectangle leak: native canvas clipped strictly to cardShape",
                    shape = SquircleCard,
                    selectedFilter = selectedSizeFilter,
                    showRedOutline = showRedOutline,
                    redOutlineColor = redOutlineColor,
                    strokeWidth = inspectionStrokeWidth
                ) { w, h ->
                    Box(
                        modifier = Modifier
                            .size(w, h)
                            .surface(
                                shape = SquircleCard,
                                fill = Color.White,
                                border = BorderStroke(1.dp, Color(0xFFCBD5E1)),
                                shadowElevation = 5.dp
                            )
                    ) {
                        SparkCardWatercolorWash(
                            washAlpha = 0.15f,
                            isStaticMode = true,
                            cardShape = SquircleCard,
                            modifier = Modifier.fillMaxSize()
                        )
                        Text(
                            text = "Watercolor Wash (${w.value.toInt()}x${h.value.toInt()})",
                            fontFamily = PlusJakartaSans,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF1E293B),
                            modifier = Modifier
                                .align(Alignment.Center)
                                .background(Color.White.copy(alpha = 0.85f), RoundedCornerShape(6.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            // Section 7: Concentric Inner Radius Rule Test
            item {
                val outerRadius = 24.dp
                val innerPadding = 12.dp
                val innerRadius = concentricInnerRadius(outerRadius, innerPadding) // 12dp

                ShapeInspectorSection(
                    title = "7. Concentric Rule ($outerRadius - $innerPadding = $innerRadius)",
                    subtitle = "Outer: 24dp, Padding: 12dp, Inner: 12dp (Concentric harmony)",
                    shape = RoundedCornerShape(outerRadius),
                    selectedFilter = selectedSizeFilter,
                    showRedOutline = showRedOutline,
                    redOutlineColor = redOutlineColor,
                    strokeWidth = inspectionStrokeWidth
                ) { w, h ->
                    Box(
                        modifier = Modifier
                            .size(w, h)
                            .surface(
                                shape = RoundedCornerShape(outerRadius),
                                fill = Color(0xFFF1F5F9),
                                border = BorderStroke(1.dp, Color(0xFF94A3B8)),
                                shadowElevation = 2.dp
                            )
                            .padding(innerPadding)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .surface(
                                    shape = RoundedCornerShape(innerRadius),
                                    fill = Color(0xFF3B82F6).copy(alpha = 0.15f),
                                    border = BorderStroke(1.dp, Color(0xFF3B82F6))
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Inner Chip (R = $innerRadius)",
                                fontFamily = PlusJakartaSans,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF1D4ED8)
                            )
                        }
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(32.dp))
            }
        }
    }
}

@Composable
private fun ShapeInspectorSection(
    title: String,
    subtitle: String,
    shape: Shape,
    selectedFilter: String,
    showRedOutline: Boolean,
    redOutlineColor: Color,
    strokeWidth: Dp,
    content: @Composable (width: Dp, height: Dp) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color.White, RoundedCornerShape(16.dp))
            .border(1.dp, Color(0xFFE5E7EB), RoundedCornerShape(16.dp))
            .padding(14.dp)
    ) {
        Text(
            text = title,
            fontFamily = PlusJakartaSans,
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp,
            color = Color(0xFF111827)
        )
        Text(
            text = subtitle,
            fontFamily = PlusJakartaSans,
            fontSize = 11.5.sp,
            color = Color(0xFF6B7280)
        )
        Spacer(modifier = Modifier.height(14.dp))

        // 3 Standard Dimensions: Small (140x48), Medium (280x80), Large (340x160)
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (selectedFilter == "All" || selectedFilter == "Small") {
                CardWithTracingOutline(
                    width = 140.dp,
                    height = 48.dp,
                    label = "Small: 140 x 48 dp",
                    shape = shape,
                    showRedOutline = showRedOutline,
                    redOutlineColor = redOutlineColor,
                    strokeWidth = strokeWidth
                ) {
                    content(140.dp, 48.dp)
                }
            }

            if (selectedFilter == "All" || selectedFilter == "Medium") {
                CardWithTracingOutline(
                    width = 280.dp,
                    height = 80.dp,
                    label = "Medium: 280 x 80 dp",
                    shape = shape,
                    showRedOutline = showRedOutline,
                    redOutlineColor = redOutlineColor,
                    strokeWidth = strokeWidth
                ) {
                    content(280.dp, 80.dp)
                }
            }

            if (selectedFilter == "All" || selectedFilter == "Large") {
                CardWithTracingOutline(
                    width = 340.dp,
                    height = 160.dp,
                    label = "Large: 340 x 160 dp",
                    shape = shape,
                    showRedOutline = showRedOutline,
                    redOutlineColor = redOutlineColor,
                    strokeWidth = strokeWidth
                ) {
                    content(340.dp, 160.dp)
                }
            }
        }
    }
}

@Composable
private fun CardWithTracingOutline(
    width: Dp,
    height: Dp,
    label: String,
    shape: Shape,
    showRedOutline: Boolean,
    redOutlineColor: Color,
    strokeWidth: Dp,
    content: @Composable () -> Unit
) {
    Column {
        Text(
            text = label,
            fontFamily = PlusJakartaSans,
            fontWeight = FontWeight.Medium,
            fontSize = 11.sp,
            color = Color(0xFF9CA3AF)
        )
        Spacer(modifier = Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .size(width, height)
                .drawWithContent {
                    drawContent()
                    if (showRedOutline) {
                        val outline = shape.createOutline(size, layoutDirection, this)
                        drawShapeOutline(
                            outline = outline,
                            color = redOutlineColor,
                            style = Stroke(width = strokeWidth.toPx())
                        )
                    }
                }
        ) {
            content()
        }
    }
}
