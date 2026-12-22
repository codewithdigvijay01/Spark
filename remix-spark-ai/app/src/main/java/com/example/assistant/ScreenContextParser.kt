package com.example.assistant

import android.app.assist.AssistStructure
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.text.InputType
import android.util.Base64
import android.view.View
import androidx.compose.ui.graphics.Color
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Holds a downscaled screenshot strictly in RAM (never written to disk or cloud),
 * along with the measured bottom-45% luminance for Dynamic Glass adaptation.
 */
data class InMemoryScreenshot(
    val previewBitmap: Bitmap,
    val jpegBytes: ByteArray,
    val base64Jpeg: String,
    val width: Int,
    val height: Int,
    val bottomLuminance: Float = 0.5f
)

enum class DynamicGlassTone {
    DARK_BG,
    MEDIUM_BG,
    BRIGHT_BG
}

/**
 * Dynamic Glass visual parameters computed from background luminance (Part C).
 */
data class DynamicGlassSpec(
    val tone: DynamicGlassTone,
    val luma: Float,
    val cardWhiteAlpha: Float,
    val coolGrayTintAlpha: Float,
    val cardFillColor: Color,
    val scrimAlpha: Float,
    val textColor: Color = Color(0xFF0B0B0F),
    val secondaryTextColor: Color = Color(0xFF4B5563)
)

/**
 * Memory-only utilities to extract visible text from AssistStructure (skipping passwords/secure fields,
 * capped at 8,000 characters), downscale screenshots to max 1600px JPEG in RAM, and measure
 * bottom-45% background luminance using a 24x24 sample grid.
 */
object ScreenContextParser {

    const val MAX_SCREEN_TEXT_CHARS = 8000
    const val MAX_SCREENSHOT_DIMENSION_PX = 1600
    const val LUMINANCE_GRID_SAMPLES = 24
    private const val JPEG_QUALITY = 82

    /**
     * Measures the relative luminance of what is behind the card from the screenshot
     * (bottom 45% of the image, 24x24 samples). Safe to call on a background thread.
     */
    fun measureBottomLuminance(
        bitmap: Bitmap?,
        gridSamples: Int = LUMINANCE_GRID_SAMPLES
    ): Float {
        if (bitmap == null || bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
            return 0.5f
        }
        return try {
            val safeBitmap = if (bitmap.config == Bitmap.Config.HARDWARE) {
                bitmap.copy(Bitmap.Config.ARGB_8888, false) ?: return 0.5f
            } else {
                bitmap
            }
            val w = safeBitmap.width
            val h = safeBitmap.height
            val startY = (h * 0.55f).toInt().coerceIn(0, h - 1)
            val regionH = (h - startY).coerceAtLeast(1)
            val samples = gridSamples.coerceAtLeast(1)

            var totalLuma = 0f
            var count = 0

            for (iy in 0 until samples) {
                val y = (startY + ((iy + 0.5f) / samples) * regionH).toInt().coerceIn(startY, h - 1)
                for (ix in 0 until samples) {
                    val x = (((ix + 0.5f) / samples) * w).toInt().coerceIn(0, w - 1)
                    val pixel = safeBitmap.getPixel(x, y)
                    val r = AndroidColor.red(pixel) / 255f
                    val g = AndroidColor.green(pixel) / 255f
                    val b = AndroidColor.blue(pixel) / 255f
                    val luma = 0.2126f * r + 0.7152f * g + 0.0722f * b
                    totalLuma += luma
                    count++
                }
            }
            if (count > 0) (totalLuma / count).coerceIn(0f, 1f) else 0.5f
        } catch (_: Exception) {
            0.5f
        }
    }

    /**
     * Maps background luminance (or system night-mode proxy when screenshot is absent)
     * to Dynamic Glass card fill and background scrim:
     * - Uniform scrim of 10% (no vignette, no dark edge fade).
     * - White 96% card fill in Light mode (Dark: blue surface 92%).
     */
    fun computeDynamicGlassSpec(
        measuredLuma: Float?,
        isSystemNightMode: Boolean
    ): DynamicGlassSpec {
        val effectiveLuma = (measuredLuma ?: if (isSystemNightMode) 0.18f else 0.82f).coerceIn(0f, 1f)
        val tone = when {
            effectiveLuma < 0.35f -> DynamicGlassTone.DARK_BG
            effectiveLuma <= 0.65f -> DynamicGlassTone.MEDIUM_BG
            else -> DynamicGlassTone.BRIGHT_BG
        }
        return DynamicGlassSpec(
            tone = tone,
            luma = effectiveLuma,
            cardWhiteAlpha = 0.96f,
            coolGrayTintAlpha = 0f,
            cardFillColor = Color.White.copy(alpha = 0.96f),
            scrimAlpha = 0.10f,
            textColor = Color(0xFF0B0B0F),
            secondaryTextColor = Color(0xFF374151)
        )
    }

    val DEFAULT_SMART_CHIPS = listOf("Explain", "Summarize", "Translate")

    /**
     * Extracts the foreground application package name or window identifier from AssistStructure.
     */
    fun extractForegroundPackageName(structure: AssistStructure?): String? {
        if (structure == null) return null
        return try {
            val activityPkg = structure.activityComponent?.packageName?.trim()
            if (!activityPkg.isNullOrEmpty()) return activityPkg
            val windowCount = structure.windowNodeCount
            for (i in 0 until windowCount) {
                val win = structure.getWindowNodeAt(i) ?: continue
                val rootPkg = win.rootViewNode?.idPackage?.trim()
                if (!rootPkg.isNullOrEmpty() && !rootPkg.equals("android", ignoreCase = true)) {
                    return rootPkg
                }
                val title = win.title?.toString()?.trim().orEmpty()
                if (title.contains("/")) {
                    val pkg = title.substringBefore("/").trim()
                    if (pkg.isNotEmpty()) return pkg
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Returns up to 3 smart chips chosen by the foreground app (default: Explain, Summarize, Translate).
     */
    fun smartChipsForForegroundApp(
        packageName: String?,
        screenText: String = ""
    ): List<String> {
        val pkg = packageName?.lowercase().orEmpty()
        val textLower = screenText.lowercase()
        val chips = when {
            pkg.contains("whatsapp") ||
                pkg.contains("telegram") ||
                pkg.contains("mms") ||
                pkg.contains("messages") ||
                pkg.contains("discord") ||
                pkg.contains("slack") ||
                pkg.contains("instagram") -> listOf("Reply", "Translate", "Summarize")
            pkg.contains("gm") ||
                pkg.contains("gmail") ||
                pkg.contains("mail") ||
                pkg.contains("outlook") -> listOf("Summarize", "Reply", "Translate")
            pkg.contains("chrome") ||
                pkg.contains("browser") ||
                pkg.contains("firefox") ||
                pkg.contains("opera") ||
                pkg.contains("edge") ||
                pkg.contains("wikipedia") ||
                pkg.contains("reddit") -> listOf("Summarize", "Explain", "Translate")
            pkg.contains("youtube") ||
                pkg.contains("tiktok") ||
                pkg.contains("netflix") -> listOf("Explain", "Summarize", "Key points")
            pkg.contains("docs") ||
                pkg.contains("Keep") ||
                pkg.contains("notes") ||
                pkg.contains("notion") ||
                pkg.contains("reader") ||
                pkg.contains("pdf") -> listOf("Summarize", "Explain", "Rewrite")
            pkg.contains("amazon") ||
                pkg.contains("flipkart") ||
                pkg.contains("shopping") -> listOf("Compare", "Summarize", "Explain")
            textLower.contains("fun ") ||
                textLower.contains("class ") ||
                textLower.contains("exception") ||
                textLower.contains("stacktrace") -> listOf("Explain", "Fix bug", "Summarize")
            else -> DEFAULT_SMART_CHIPS
        }
        return chips.take(3)
    }

    /**
     * Traverses AssistStructure across all active window nodes, skipping password/secure fields,
     * and returns up to [maxChars] characters of visible screen text in memory.
     */
    fun extractScreenText(
        structure: AssistStructure?,
        maxChars: Int = MAX_SCREEN_TEXT_CHARS
    ): String {
        if (structure == null) return ""
        val sb = StringBuilder()
        val seenSnippets = HashSet<String>()

        try {
            val windowCount = structure.windowNodeCount
            for (i in 0 until windowCount) {
                if (sb.length >= maxChars) break
                val windowNode = structure.getWindowNodeAt(i) ?: continue
                val windowTitle = windowNode.title?.toString()?.trim().orEmpty()
                if (windowTitle.isNotEmpty() && !windowTitle.equals("android", ignoreCase = true)) {
                    appendSnippet(sb, seenSnippets, "[Window: $windowTitle]", maxChars)
                }
                val rootNode = windowNode.rootViewNode
                if (rootNode != null) {
                    traverseViewNode(rootNode, sb, seenSnippets, maxChars)
                }
            }
        } catch (_: Exception) {
        }

        return sb.toString().trim().take(maxChars)
    }

    private fun traverseViewNode(
        node: AssistStructure.ViewNode,
        sb: StringBuilder,
        seenSnippets: MutableSet<String>,
        maxChars: Int
    ) {
        if (sb.length >= maxChars) return

        // Skip hidden nodes
        if (node.visibility != View.VISIBLE) return

        // Skip password or secure input nodes
        if (isPasswordOrSecureNode(node)) return

        val text = node.text?.toString()?.trim().orEmpty()
        val contentDesc = node.contentDescription?.toString()?.trim().orEmpty()
        val hint = node.hint?.trim().orEmpty()

        when {
            text.isNotEmpty() -> appendSnippet(sb, seenSnippets, text, maxChars)
            contentDesc.isNotEmpty() -> appendSnippet(sb, seenSnippets, contentDesc, maxChars)
            hint.isNotEmpty() -> appendSnippet(sb, seenSnippets, hint, maxChars)
        }

        val childCount = node.childCount
        for (i in 0 until childCount) {
            if (sb.length >= maxChars) break
            val child = node.getChildAt(i) ?: continue
            traverseViewNode(child, sb, seenSnippets, maxChars)
        }
    }

    private fun appendSnippet(
        sb: StringBuilder,
        seenSnippets: MutableSet<String>,
        raw: String,
        maxChars: Int
    ) {
        val cleaned = raw.replace(Regex("""\s+"""), " ").trim()
        if (cleaned.length < 2) return
        // Avoid repeating identical neighboring short labels
        if (cleaned.length <= 40 && !seenSnippets.add(cleaned)) return

        val remaining = maxChars - sb.length
        if (remaining <= 0) return

        if (sb.isNotEmpty()) {
            sb.append('\n')
        }
        if (cleaned.length <= remaining) {
            sb.append(cleaned)
        } else {
            sb.append(cleaned.substring(0, remaining))
        }
    }

    private fun isPasswordOrSecureNode(node: AssistStructure.ViewNode): Boolean {
        val inputType = node.inputType
        if (inputType != 0) {
            val variation = inputType and InputType.TYPE_MASK_VARIATION
            val cls = inputType and InputType.TYPE_MASK_CLASS
            if (cls == InputType.TYPE_CLASS_TEXT && (
                    variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                        variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                        variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
                    )
            ) {
                return true
            }
            if (cls == InputType.TYPE_CLASS_NUMBER &&
                variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
            ) {
                return true
            }
        }

        // Check HTML input attributes if inside a WebView
        val htmlAttrs = node.htmlInfo?.attributes
        if (htmlAttrs != null) {
            for (pair in htmlAttrs) {
                val attrName = pair?.first?.lowercase().orEmpty()
                val attrVal = pair?.second?.lowercase().orEmpty()
                if (attrName == "type" && attrVal == "password") {
                    return true
                }
                if (attrName == "autocomplete" && attrVal.contains("password")) {
                    return true
                }
            }
        }

        // Check autofill hints or view ID entry for password/pin/cvv fields
        val autofillHints = node.autofillHints
        if (autofillHints != null) {
            for (h in autofillHints) {
                val lower = h?.lowercase().orEmpty()
                if (lower.contains("password") || lower.contains("creditcard") || lower.contains("cvv")) {
                    return true
                }
            }
        }

        val idEntry = node.idEntry?.lowercase().orEmpty()
        if (idEntry.contains("password") || idEntry.contains("passcode") || idEntry.contains("pin_entry")) {
            return true
        }

        return false
    }

    /**
     * Downscales a screenshot Bitmap in memory so its longest side is at most [maxDimensionPx] (1600px),
     * measures the bottom-45% luminance (24x24 samples), encodes it as JPEG in memory (never written to disk),
     * and returns [InMemoryScreenshot].
     */
    fun downscaleScreenshotInMemory(
        source: Bitmap?,
        maxDimensionPx: Int = MAX_SCREENSHOT_DIMENSION_PX
    ): InMemoryScreenshot? {
        if (source == null || source.isRecycled || source.width <= 0 || source.height <= 0) {
            return null
        }

        return try {
            // Copy hardware bitmap to ARGB_8888 software bitmap if needed
            val safeBitmap = if (source.config == Bitmap.Config.HARDWARE) {
                source.copy(Bitmap.Config.ARGB_8888, false) ?: return null
            } else {
                source
            }

            val srcW = safeBitmap.width
            val srcH = safeBitmap.height
            val longestEdge = max(srcW, srcH)

            val scaledBitmap = if (longestEdge > maxDimensionPx) {
                val scale = maxDimensionPx.toFloat() / longestEdge.toFloat()
                val targetW = (srcW * scale).roundToInt().coerceAtLeast(1)
                val targetH = (srcH * scale).roundToInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(safeBitmap, targetW, targetH, true)
            } else {
                safeBitmap
            }

            val bottomLuma = measureBottomLuminance(scaledBitmap, LUMINANCE_GRID_SAMPLES)

            val baos = ByteArrayOutputStream()
            scaledBitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, baos)
            val jpegBytes = baos.toByteArray()
            val base64Jpeg = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)

            InMemoryScreenshot(
                previewBitmap = scaledBitmap,
                jpegBytes = jpegBytes,
                base64Jpeg = base64Jpeg,
                width = scaledBitmap.width,
                height = scaledBitmap.height,
                bottomLuminance = bottomLuma
            )
        } catch (_: Exception) {
            null
        }
    }
}
