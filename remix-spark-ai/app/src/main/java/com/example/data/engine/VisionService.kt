package com.example.data.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import com.example.data.gemini.AttachmentTooLargeException
import com.example.data.gemini.GeminiConstants
import com.example.data.gemini.ResolvedInlineAttachment
import com.example.data.gemini.UnsupportedAttachmentException
import com.example.ui.screens.main.HomeAttachment

/**
 * 5. REAL MULTIMODAL IMAGE UNDERSTANDING (`VisionService`)
 * - Reads actual uploaded image bytes from ContentResolver or ResolvedInlineAttachment
 * - Validates file format magic bytes (JPEG, PNG, WebP) and size (<= 20MB, non-empty)
 * - Decodes real [Bitmap] instances for Firebase AI Logic multimodal calls (`content { image(bitmap) }`)
 * - Preserves validated base64 payloads for Gemini REST `inline_data` calls
 * - Emits real vision processing activity events (Image received, Image processing, Visual analysis,
 *   Text extraction when required, Response preparation)
 * - Never sends only a filename or local URI to the AI model.
 */
object VisionService {

    val SUPPORTED_IMAGE_MIME_TYPES = setOf(
        "image/jpeg",
        "image/jpg",
        "image/png",
        "image/webp"
    )

    private const val MAX_BITMAP_DIMENSION = 1600

    /**
     * Validates raw bytes to verify whether they match JPEG, PNG, or WebP magic headers.
     */
    fun detectImageMimeTypeFromMagicBytes(bytes: ByteArray): String? {
        if (bytes.size < 12) return null

        // JPEG: FF D8 FF
        if ((bytes[0].toInt() and 0xFF) == 0xFF &&
            (bytes[1].toInt() and 0xFF) == 0xD8 &&
            (bytes[2].toInt() and 0xFF) == 0xFF
        ) {
            return "image/jpeg"
        }

        // PNG: 89 50 4E 47 0D 0A 1A 0A
        if ((bytes[0].toInt() and 0xFF) == 0x89 &&
            bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() &&
            bytes[3] == 0x47.toByte()
        ) {
            return "image/png"
        }

        // WebP: "RIFF" .... "WEBP"
        if (bytes[0] == 'R'.code.toByte() &&
            bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() &&
            bytes[3] == 'F'.code.toByte() &&
            bytes[8] == 'W'.code.toByte() &&
            bytes[9] == 'E'.code.toByte() &&
            bytes[10] == 'B'.code.toByte() &&
            bytes[11] == 'P'.code.toByte()
        ) {
            return "image/webp"
        }

        return null
    }

    /**
     * Validates and decodes a list of [ResolvedInlineAttachment] items into [VisionAnalysisInput]
     * while emitting real backend activity events.
     */
    fun prepareVisionInput(
        userQuestion: String,
        attachments: List<ResolvedInlineAttachment>,
        conversationId: String = "",
        researchTaskId: String = ""
    ): VisionAnalysisInput {
        val imageAttachments = attachments.filter {
            it.mimeType.lowercase().startsWith("image/") ||
                it.name.lowercase().let { n ->
                    n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png") || n.endsWith(".webp")
                }
        }

        if (imageAttachments.isEmpty()) {
            throw UnsupportedAttachmentException("No valid image attachments found.")
        }

        if (researchTaskId.isNotBlank()) {
            ActivityEventEngine.recordEvent(
                conversationId = conversationId,
                researchTaskId = researchTaskId,
                agentName = "VisionService",
                toolName = "analyze_image",
                operation = "Image received (${imageAttachments.size} file${if (imageAttachments.size > 1) "s" else ""})",
                status = ExecutionStatus.COMPLETED,
                metadata = mapOf("count" to imageAttachments.size.toString())
            )
        }

        var totalBytes = 0L
        val validatedImages = mutableListOf<ValidatedVisionImage>()

        for (att in imageAttachments) {
            if (att.base64Data.isBlank()) {
                throw UnsupportedAttachmentException("Uploaded image '${att.name}' is empty.")
            }

            val rawBytes = try {
                Base64.decode(att.base64Data, Base64.DEFAULT)
            } catch (_: Exception) {
                throw UnsupportedAttachmentException("Corrupted image encoding for '${att.name}'.")
            }

            if (rawBytes.isEmpty()) {
                throw UnsupportedAttachmentException("Uploaded image '${att.name}' contains 0 bytes.")
            }

            totalBytes += rawBytes.size
            if (totalBytes > GeminiConstants.MAX_TOTAL_ATTACHMENT_BYTES) {
                throw AttachmentTooLargeException("Image attachments exceed the 20MB limit.")
            }

            val magicMime = detectImageMimeTypeFromMagicBytes(rawBytes)
            val normalizedMime = magicMime ?: att.mimeType.lowercase().let {
                if (it == "image/jpg") "image/jpeg" else it
            }

            if (normalizedMime !in SUPPORTED_IMAGE_MIME_TYPES || magicMime == null) {
                throw UnsupportedAttachmentException(
                    "Unsupported image format for '${att.name}'. Supported formats: JPEG, PNG, WebP."
                )
            }

            val (bitmap, width, height) = decodeBitmapSafely(rawBytes)

            validatedImages.add(
                ValidatedVisionImage(
                    name = att.name,
                    mimeType = normalizedMime,
                    sizeBytes = rawBytes.size.toLong(),
                    width = width,
                    height = height,
                    base64Data = Base64.encodeToString(rawBytes, Base64.NO_WRAP),
                    bitmap = bitmap,
                    rawBytes = rawBytes
                )
            )
        }

        val isScreenshotLikely = validatedImages.any { img ->
            val lowerName = img.name.lowercase()
            lowerName.contains("screenshot") ||
                lowerName.contains("screen") ||
                (img.width > 0 && img.height > 0 && (img.height.toFloat() / img.width.toFloat()) in 1.6f..2.4f)
        }

        val lowerQuestion = userQuestion.lowercase()
        val requiresTextExtraction = isScreenshotLikely ||
            Regex("\\b(read|text|ocr|screenshot|extract|transcribe|table|chart|numbers|metrics|code|error)\\b")
                .containsMatchIn(lowerQuestion)

        if (researchTaskId.isNotBlank()) {
            val dimsSummary = validatedImages.joinToString(", ") {
                if (it.width > 0 && it.height > 0) "${it.width}x${it.height} ${it.mimeType.substringAfter("/")}"
                else it.mimeType
            }
            ActivityEventEngine.recordEvent(
                conversationId = conversationId,
                researchTaskId = researchTaskId,
                agentName = "VisionService",
                toolName = "analyze_image",
                operation = "Image processing ($dimsSummary)",
                status = ExecutionStatus.COMPLETED,
                metadata = mapOf("dimensions" to dimsSummary)
            )

            if (requiresTextExtraction) {
                ActivityEventEngine.recordEvent(
                    conversationId = conversationId,
                    researchTaskId = researchTaskId,
                    agentName = "VisionService",
                    toolName = "analyze_image",
                    operation = "Text extraction and visual layout inspection",
                    status = ExecutionStatus.RUNNING
                )
            } else {
                ActivityEventEngine.recordEvent(
                    conversationId = conversationId,
                    researchTaskId = researchTaskId,
                    agentName = "VisionService",
                    toolName = "analyze_image",
                    operation = "Visual analysis with multimodal model",
                    status = ExecutionStatus.RUNNING
                )
            }
        }

        return VisionAnalysisInput(
            userQuestion = userQuestion.ifBlank {
                "Analyze this image thoroughly. Describe what is shown, extract any visible text or metrics accurately, and answer the user's request."
            },
            images = validatedImages,
            isScreenshotLikely = isScreenshotLikely,
            requiresTextExtraction = requiresTextExtraction
        )
    }

    /**
     * Reads and validates raw bytes directly from Android [HomeAttachment] URIs or local files.
     * Enforces <= 20MB total and up to 3 documents per chat.
     */
    fun readAndValidateAttachments(
        context: Context,
        attachments: List<HomeAttachment>
    ): List<ResolvedInlineAttachment> {
        if (attachments.isEmpty()) return emptyList()
        val docCount = attachments.count { !it.isImage && !it.isAudio }
        if (docCount > 3) {
            throw UnsupportedAttachmentException("Maximum 3 documents allowed per chat.")
        }
        var totalBytes = 0L
        val resolved = mutableListOf<ResolvedInlineAttachment>()

        for (item in attachments) {
            val stagedPath = com.example.data.workspace.SparkAttachmentQueueManager.getStagedFilePath(item.id)
            var bytes = try {
                when {
                    !stagedPath.isNullOrBlank() -> java.io.File(stagedPath).takeIf { it.exists() }?.readBytes()
                    !item.localFilePath.isNullOrBlank() -> java.io.File(item.localFilePath).takeIf { it.exists() }?.readBytes()
                    else -> com.example.data.workspace.SparkAttachmentQueueManager
                        .openAttachmentInputStream(context, item)
                        ?.use { it.readBytes() }
                }
            } catch (_: Exception) {
                null
            } ?: throw UnsupportedAttachmentException("Could not open selected file '${item.name}'.")

            if (bytes.isEmpty()) {
                throw UnsupportedAttachmentException("File '${item.name}' is empty.")
            }

            var magicImageMime = detectImageMimeTypeFromMagicBytes(bytes)
            val lowerName = item.name.lowercase()
            val queuedMime = com.example.data.workspace.SparkAttachmentQueueManager
                .getResolvedEntry(item.id)
                ?.resolvedMimeType
                .orEmpty()
                .lowercase()
            val resolverMime = queuedMime.ifBlank {
                try {
                    context.contentResolver.getType(item.uri).orEmpty().lowercase()
                } catch (_: Exception) {
                    item.mimeType.lowercase()
                }
            }

            val looksLikeImage = item.isImage ||
                magicImageMime != null ||
                resolverMime.startsWith("image/") ||
                lowerName.endsWith(".jpg") || lowerName.endsWith(".jpeg") ||
                lowerName.endsWith(".png") || lowerName.endsWith(".webp") ||
                lowerName.endsWith(".heic") || lowerName.endsWith(".heif") ||
                lowerName.endsWith(".bmp") || lowerName.endsWith(".gif")

            // Transcode HEIC/HEIF/GIF/BMP or oversized raw photos safely to JPEG so Gemini Vision always succeeds
            if (looksLikeImage && (magicImageMime == null || bytes.size > 6 * 1024 * 1024)) {
                val transcoded = transcodeImageBytesToJpeg(bytes)
                if (transcoded != null && transcoded.isNotEmpty()) {
                    bytes = transcoded
                    magicImageMime = detectImageMimeTypeFromMagicBytes(bytes) ?: "image/jpeg"
                }
            }

            totalBytes += bytes.size
            if (totalBytes > GeminiConstants.MAX_TOTAL_ATTACHMENT_BYTES) {
                throw AttachmentTooLargeException("Attachments exceed 20MB total limit.")
            }

            val isSourceOrConfigDoc = lowerName.endsWith(".json") ||
                lowerName.endsWith(".yaml") ||
                lowerName.endsWith(".yml") ||
                lowerName.endsWith(".html") ||
                lowerName.endsWith(".css") ||
                lowerName.endsWith(".js") ||
                lowerName.endsWith(".ts") ||
                lowerName.endsWith(".tsx") ||
                lowerName.endsWith(".py") ||
                lowerName.endsWith(".kt") ||
                lowerName.endsWith(".java") ||
                lowerName.endsWith(".dart") ||
                lowerName.endsWith(".sql") ||
                lowerName.endsWith(".sh")

            val isTextDoc = resolverMime == "text/plain" ||
                resolverMime == "text/markdown" ||
                resolverMime == "text/csv" ||
                lowerName.endsWith(".txt") ||
                lowerName.endsWith(".md") ||
                lowerName.endsWith(".markdown") ||
                lowerName.endsWith(".csv") ||
                isSourceOrConfigDoc

            val isZipArchive = resolverMime == "application/zip" ||
                resolverMime == "application/x-zip-compressed" ||
                lowerName.endsWith(".zip")

            val finalMime = when {
                magicImageMime != null -> magicImageMime
                isZipArchive -> "application/zip"
                resolverMime == "application/pdf" || lowerName.endsWith(".pdf") -> "application/pdf"
                isTextDoc -> "text/plain"
                resolverMime.startsWith("audio/") || item.isAudio ||
                    lowerName.endsWith(".m4a") || lowerName.endsWith(".mp4") -> "audio/mp4"
                lowerName.endsWith(".mp3") -> "audio/mpeg"
                lowerName.endsWith(".wav") -> "audio/wav"
                lowerName.endsWith(".aac") -> "audio/aac"
                lowerName.endsWith(".ogg") -> "audio/ogg"
                else -> throw UnsupportedAttachmentException(
                    "Unsupported file '${item.name}'. Supported formats: ZIP, PDF, TXT, MD, CSV, source code files, JPEG, PNG, WebP, HEIC, Audio."
                )
            }

            val payloadBytes = if (isTextDoc && !isSourceOrConfigDoc) {
                val rawText = try {
                    String(bytes, Charsets.UTF_8)
                } catch (_: Exception) {
                    ""
                }
                com.example.data.smartinput.SmartInputEngine
                    .addPageMarkersToTextDocument(item.name, rawText)
                    .toByteArray(Charsets.UTF_8)
            } else {
                bytes
            }

            resolved.add(
                ResolvedInlineAttachment(
                    name = item.name,
                    mimeType = finalMime,
                    base64Data = Base64.encodeToString(payloadBytes, Base64.NO_WRAP),
                    sizeBytes = bytes.size.toLong()
                )
            )
        }
        return resolved
    }

    private fun transcodeImageBytesToJpeg(rawBytes: ByteArray): ByteArray? {
        return try {
            val (bmp, _, _) = decodeBitmapSafely(rawBytes)
            if (bmp == null) return null
            val out = java.io.ByteArrayOutputStream()
            val ok = bmp.compress(Bitmap.CompressFormat.JPEG, 86, out)
            if (!bmp.isRecycled) bmp.recycle()
            if (ok) out.toByteArray() else null
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeBitmapSafely(rawBytes: ByteArray): Triple<Bitmap?, Int, Int> {
        return try {
            val boundsOptions = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, boundsOptions)
            val origW = boundsOptions.outWidth.coerceAtLeast(0)
            val origH = boundsOptions.outHeight.coerceAtLeast(0)

            var sampleSize = 1
            while ((origW / sampleSize) > MAX_BITMAP_DIMENSION || (origH / sampleSize) > MAX_BITMAP_DIMENSION) {
                sampleSize *= 2
            }

            val decodeOptions = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val bmp = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOptions)
            val finalW = bmp?.width ?: origW
            val finalH = bmp?.height ?: origH
            Triple(bmp, finalW, finalH)
        } catch (_: Exception) {
            Triple(null, 0, 0)
        }
    }

    fun buildVisionSystemInstruction(input: VisionAnalysisInput): String {
        return buildString {
            appendLine("[VISION & MULTIMODAL ANALYSIS MODE ACTIVE]")
            appendLine("- Inspect the actual attached image(s) carefully.")
            if (input.requiresTextExtraction) {
                appendLine("- Extract visible text, labels, UI elements, code snippets, or numerical values accurately without guessing.")
            }
            if (input.isScreenshotLikely) {
                appendLine("- The image appears to be a screenshot or interface. Identify key sections, status indicators, and actionable details.")
            }
            appendLine("- Never invent text or numbers that are not legible in the image.")
        }
    }
}
