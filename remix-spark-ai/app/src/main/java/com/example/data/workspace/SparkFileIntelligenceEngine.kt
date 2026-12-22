package com.example.data.workspace

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.ui.screens.main.HomeAttachment
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.zip.ZipInputStream
import org.json.JSONArray
import org.json.JSONObject

enum class SparkFileCategory(val label: String) {
    IMAGE("Image"),
    PDF("PDF Document"),
    DOCX("Word Document"),
    CSV("CSV Table"),
    JSON("JSON Data"),
    ZIP("ZIP Archive"),
    SOURCE_CODE("Source Code"),
    TEXT("Text Document"),
    UNSUPPORTED("Unsupported")
}

data class ExtractedFileIntelligence(
    val displayName: String,
    val mimeType: String,
    val category: SparkFileCategory,
    val byteSize: Long,
    val extractedText: String,
    val structuredSummary: String,
    val indexKeywords: List<String>,
    val metadata: Map<String, String> = emptyMap(),
    val warnings: List<String> = emptyList()
) {
    fun buildPromptContextBlock(maxChars: Int = 6_000): String = buildString {
        appendLine("[FILE INTELLIGENCE: $displayName (${category.label}, $mimeType, $byteSize bytes)]")
        if (structuredSummary.isNotBlank()) {
            appendLine("Summary: $structuredSummary")
        }
        if (metadata.isNotEmpty()) {
            appendLine("Metadata: ${metadata.entries.joinToString(", ") { "${it.key}=${it.value}" }}")
        }
        if (extractedText.isNotBlank()) {
            appendLine("Extracted Content:")
            appendLine(extractedText.take(maxChars))
        }
        if (warnings.isNotEmpty()) {
            appendLine("Warnings: ${warnings.joinToString("; ")}")
        }
    }.trim()
}

data class AttachmentReadinessReport(
    val allReady: Boolean,
    val readyCount: Int,
    val pendingNames: List<String>,
    val failedReasons: Map<String, String>
)

/**
 * Phase 4.3 — File Intelligence Engine.
 * Supports Images, PDF, TXT, DOCX, CSV, JSON, ZIP archives, and source code files with:
 * - Magic-byte + extension MIME verification
 * - Real text & metadata extraction (PDF streams, DOCX XML, ZIP directory + safe code extraction, CSV schema, JSON keys)
 * - Zip-slip path traversal rejection
 * - Strict attachment upload/staging readiness verification before AI processing
 */
object SparkFileIntelligenceEngine {

    private const val MAX_EXTRACTION_BYTES = 16 * 1024 * 1024 // 16 MB
    private const val MAX_ZIP_ENTRIES = 120
    private const val MAX_ZIP_UNCOMPRESSED_BYTES = 8 * 1024 * 1024 // 8 MB zip-bomb guard

    private val SOURCE_CODE_EXTENSIONS = setOf(
        "kt", "kts", "java", "py", "js", "jsx", "ts", "tsx", "html", "htm", "css", "scss",
        "c", "cpp", "h", "hpp", "cs", "go", "rs", "rb", "php", "swift", "dart", "sql",
        "sh", "yaml", "yml", "toml", "xml", "gradle", "md"
    )

    private val SECRET_FILE_PATTERNS = listOf(".env", "keystore", ".jks", ".pem", "id_rsa", "credentials")

    /**
     * Verifies that every attached file has actually completed staging/upload in [SparkAttachmentQueueManager]
     * before AI orchestration starts processing it.
     */
    fun verifyAttachmentsReadyForAi(attachments: List<HomeAttachment>): AttachmentReadinessReport {
        if (attachments.isEmpty()) {
            return AttachmentReadinessReport(
                allReady = true,
                readyCount = 0,
                pendingNames = emptyList(),
                failedReasons = emptyMap()
            )
        }
        val queueItems = SparkAttachmentQueueManager.entries.value
        val pending = mutableListOf<String>()
        val failed = linkedMapOf<String, String>()
        var readyCount = 0

        for (att in attachments) {
            val queued = queueItems[att.id]
            when {
                queued == null -> {
                    // Fallback check: ensure URI is non-empty if not staged via queue manager
                    if (att.uri != Uri.EMPTY) {
                        readyCount++
                    } else {
                        failed[att.name] = "Attachment file not found in local staging."
                    }
                }
                queued.status.isReadyForSend -> readyCount++
                queued.status == AttachmentQueueStatus.FAILED -> {
                    failed[att.name] = queued.errorMessage ?: "Attachment staging failed."
                }
                else -> pending.add(att.name)
            }
        }

        return AttachmentReadinessReport(
            allReady = pending.isEmpty() && failed.isEmpty(),
            readyCount = readyCount,
            pendingNames = pending,
            failedReasons = failed
        )
    }

    fun inspectUri(context: Context, uri: Uri, fallbackName: String = "document"): Result<ExtractedFileIntelligence> {
        return runCatching {
            val resolver = context.contentResolver
            var displayName = fallbackName
            runCatching {
                resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) {
                            val name = cursor.getString(idx)
                            if (!name.isNullOrBlank()) displayName = name
                        }
                    }
                }
            }
            val resolverMime = resolver.getType(uri)
            val bytes = resolver.openInputStream(uri)?.use { readBoundedBytes(it, MAX_EXTRACTION_BYTES) }
                ?: error("Unable to open selected file stream.")
            extractFromBytes(displayName = displayName, bytes = bytes, hintMimeType = resolverMime)
        }
    }

    fun inspectFile(file: File, hintMimeType: String? = null): Result<ExtractedFileIntelligence> {
        return runCatching {
            require(file.exists() && file.isFile) { "File does not exist: ${file.name}" }
            require(file.length() <= MAX_EXTRACTION_BYTES) {
                "File exceeds maximum analysis limit (${MAX_EXTRACTION_BYTES / (1024 * 1024)} MB)."
            }
            extractFromBytes(
                displayName = file.name,
                bytes = file.readBytes(),
                hintMimeType = hintMimeType
            )
        }
    }

    fun extractFromBytes(
        displayName: String,
        bytes: ByteArray,
        hintMimeType: String? = null
    ): ExtractedFileIntelligence {
        val cleanName = displayName.trim().ifBlank { "file" }
        val ext = cleanName.substringAfterLast('.', "").lowercase(Locale.US)
        val mime = detectMimeType(bytes = bytes, extension = ext, hint = hintMimeType)
        val category = classifyCategory(mime = mime, extension = ext)

        return when (category) {
            SparkFileCategory.PDF -> extractPdf(cleanName, mime, bytes)
            SparkFileCategory.DOCX -> extractDocx(cleanName, mime, bytes)
            SparkFileCategory.ZIP -> extractZip(cleanName, mime, bytes)
            SparkFileCategory.CSV -> extractCsv(cleanName, mime, bytes)
            SparkFileCategory.JSON -> extractJson(cleanName, mime, bytes)
            SparkFileCategory.IMAGE -> extractImageMetadata(cleanName, mime, bytes)
            SparkFileCategory.SOURCE_CODE, SparkFileCategory.TEXT -> extractPlainText(cleanName, mime, category, bytes, ext)
            SparkFileCategory.UNSUPPORTED -> ExtractedFileIntelligence(
                displayName = cleanName,
                mimeType = mime,
                category = SparkFileCategory.UNSUPPORTED,
                byteSize = bytes.size.toLong(),
                extractedText = "",
                structuredSummary = "Binary file ($mime, ${bytes.size} bytes); no plain-text extraction available.",
                indexKeywords = extractKeywords(cleanName),
                warnings = listOf("File type '$mime' is not directly text-extractable.")
            )
        }
    }

    fun detectMimeType(bytes: ByteArray, extension: String, hint: String? = null): String {
        // Magic bytes first for security and accuracy
        if (bytes.size >= 4) {
            // PDF: %PDF
            if (bytes[0] == 0x25.toByte() && bytes[1] == 0x50.toByte() && bytes[2] == 0x44.toByte() && bytes[3] == 0x46.toByte()) {
                return "application/pdf"
            }
            // PNG
            if (bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() && bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte()) {
                return "image/png"
            }
            // JPEG
            if (bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte()) {
                return "image/jpeg"
            }
            // GIF
            if (bytes[0] == 0x47.toByte() && bytes[1] == 0x49.toByte() && bytes[2] == 0x46.toByte()) {
                return "image/gif"
            }
            // WEBP (RIFF....WEBP)
            if (bytes.size >= 12 &&
                bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
                bytes[8] == 'W'.code.toByte() && bytes[9] == 'E'.code.toByte()
            ) {
                return "image/webp"
            }
            // ZIP / DOCX (PK\x03\x04)
            if (bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte() && bytes[2] == 0x03.toByte() && bytes[3] == 0x04.toByte()) {
                return if (extension == "docx") {
                    "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                } else {
                    "application/zip"
                }
            }
        }

        if (!hint.isNullOrBlank() && hint != "application/octet-stream") {
            return hint.lowercase(Locale.US)
        }

        return when (extension) {
            "pdf" -> "application/pdf"
            "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            "zip" -> "application/zip"
            "csv" -> "text/csv"
            "json" -> "application/json"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "webp" -> "image/webp"
            "txt", "log" -> "text/plain"
            "md" -> "text/markdown"
            in SOURCE_CODE_EXTENSIONS -> "text/plain"
            else -> "application/octet-stream"
        }
    }

    private fun classifyCategory(mime: String, extension: String): SparkFileCategory = when {
        mime.startsWith("image/") -> SparkFileCategory.IMAGE
        mime == "application/pdf" || extension == "pdf" -> SparkFileCategory.PDF
        mime.contains("wordprocessingml") || extension == "docx" -> SparkFileCategory.DOCX
        mime == "application/zip" || extension == "zip" -> SparkFileCategory.ZIP
        mime == "text/csv" || extension == "csv" -> SparkFileCategory.CSV
        mime == "application/json" || extension == "json" -> SparkFileCategory.JSON
        extension in SOURCE_CODE_EXTENSIONS -> SparkFileCategory.SOURCE_CODE
        mime.startsWith("text/") || extension in setOf("txt", "log", "env", "ini") -> SparkFileCategory.TEXT
        else -> SparkFileCategory.UNSUPPORTED
    }

    /**
     * Lightweight pure-JVM PDF text extractor:
     * Reads literal strings `(...) Tj` / `[...] TJ` inside `BT ... ET` blocks and counts `/Type /Page` markers.
     */
    private fun extractPdf(name: String, mime: String, bytes: ByteArray): ExtractedFileIntelligence {
        val rawLatin = String(bytes, StandardCharsets.ISO_8859_1)
        val pageCount = Regex("/Type\\s*/Page\\b").findAll(rawLatin).count().coerceAtLeast(1)

        val extractedParts = mutableListOf<String>()
        // Extract literal text inside PDF text objects (BT ... ET)
        val btEtRegex = Regex("BT([\\s\\S]*?)ET")
        val literalRegex = Regex("\\(([^()\\\\]*(?:\\\\.[^()\\\\]*)*)\\)")

        for (block in btEtRegex.findAll(rawLatin)) {
            val blockBody = block.groupValues[1]
            val lineBuilder = StringBuilder()
            for (lit in literalRegex.findAll(blockBody)) {
                val decoded = decodePdfLiteral(lit.groupValues[1])
                if (decoded.isNotBlank()) {
                    if (lineBuilder.isNotEmpty()) lineBuilder.append(' ')
                    lineBuilder.append(decoded)
                }
            }
            val cleaned = lineBuilder.toString().replace(Regex("\\s+"), " ").trim()
            if (cleaned.length >= 2) {
                extractedParts.add(cleaned)
            }
        }

        // Fallback for PDFs with uncompressed readable lines outside standard BT/ET
        if (extractedParts.isEmpty()) {
            for (lit in literalRegex.findAll(rawLatin)) {
                val decoded = decodePdfLiteral(lit.groupValues[1])
                if (decoded.length >= 4 && decoded.any { it.isLetterOrDigit() }) {
                    extractedParts.add(decoded)
                }
                if (extractedParts.size >= 80) break
            }
        }

        val combinedText = extractedParts.distinct().joinToString("\n").take(24_000)
        val warnings = mutableListOf<String>()
        if (combinedText.isBlank()) {
            warnings.add("PDF appears scanned or compressed; inline multimodal PDF bytes remain attached for vision analysis.")
        }

        return ExtractedFileIntelligence(
            displayName = name,
            mimeType = mime,
            category = SparkFileCategory.PDF,
            byteSize = bytes.size.toLong(),
            extractedText = combinedText,
            structuredSummary = "PDF document (~$pageCount page(s), ${combinedText.length} extracted chars)",
            indexKeywords = extractKeywords("$name $combinedText"),
            metadata = mapOf("pages" to pageCount.toString(), "extractedChars" to combinedText.length.toString()),
            warnings = warnings
        )
    }

    private fun decodePdfLiteral(raw: String): String =
        raw.replace("\\n", "\n")
            .replace("\\r", "")
            .replace("\\t", " ")
            .replace("\\(", "(")
            .replace("\\)", ")")
            .replace("\\\\", "\\")
            .filter { ch -> ch == '\n' || (ch.code in 32..126) || ch.code >= 160 }
            .trim()

    /**
     * Pure-JVM DOCX extractor reading `word/document.xml` safely via ZipInputStream.
     */
    private fun extractDocx(name: String, mime: String, bytes: ByteArray): ExtractedFileIntelligence {
        val textBuilder = StringBuilder()
        val warnings = mutableListOf<String>()
        runCatching {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    val entryName = entry.name
                    if (entryName == "word/document.xml" || entryName.startsWith("word/header") || entryName.startsWith("word/footer")) {
                        val xml = String(readBoundedBytes(zis, 2 * 1024 * 1024), StandardCharsets.UTF_8)
                        val plain = xml
                            .replace(Regex("</w:p>"), "\n")
                            .replace(Regex("<[^>]+>"), " ")
                            .replace("&amp;", "&")
                            .replace("&lt;", "<")
                            .replace("&gt;", ">")
                            .replace("&quot;", "\"")
                            .replace("&apos;", "'")
                            .replace(Regex("[ \\t]+"), " ")
                            .replace(Regex("\\n{3,}"), "\n\n")
                            .trim()
                        if (plain.isNotBlank()) {
                            textBuilder.appendLine(plain)
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        }.onFailure { err ->
            warnings.add("DOCX parse warning: ${err.message}")
        }

        val text = textBuilder.toString().trim().take(24_000)
        return ExtractedFileIntelligence(
            displayName = name,
            mimeType = mime,
            category = SparkFileCategory.DOCX,
            byteSize = bytes.size.toLong(),
            extractedText = text,
            structuredSummary = "Word DOCX document (${text.length} extracted chars)",
            indexKeywords = extractKeywords("$name $text"),
            metadata = mapOf("extractedChars" to text.length.toString()),
            warnings = warnings
        )
    }

    /**
     * Safe ZIP inspector with zip-slip traversal rejection, zip-bomb byte cap, and secret-file filtering.
     */
    private fun extractZip(name: String, mime: String, bytes: ByteArray): ExtractedFileIntelligence {
        val fileTree = mutableListOf<String>()
        val snippets = StringBuilder()
        val warnings = mutableListOf<String>()
        var totalUncompressed = 0L

        runCatching {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
                var entry = zis.nextEntry
                var count = 0
                while (entry != null && count < MAX_ZIP_ENTRIES) {
                    val entryName = entry.name
                    // Block path traversal (zip-slip)
                    if (entryName.contains("..") || entryName.startsWith("/") || entryName.startsWith("\\")) {
                        warnings.add("Blocked unsafe ZIP entry path: $entryName")
                        zis.closeEntry()
                        entry = zis.nextEntry
                        continue
                    }
                    if (!entry.isDirectory) {
                        count++
                        fileTree.add(entryName)
                        val lower = entryName.lowercase(Locale.US)
                        val isSecret = SECRET_FILE_PATTERNS.any { lower.contains(it) }
                        val ext = lower.substringAfterLast('.', "")
                        if (isSecret) {
                            warnings.add("Skipped sensitive file inside archive: $entryName")
                        } else if ((ext in SOURCE_CODE_EXTENSIONS || ext in setOf("txt", "json", "csv")) &&
                            totalUncompressed < MAX_ZIP_UNCOMPRESSED_BYTES &&
                            snippets.length < 18_000
                        ) {
                            val entryBytes = readBoundedBytes(zis, 128 * 1024)
                            totalUncompressed += entryBytes.size
                            val content = String(entryBytes, StandardCharsets.UTF_8).trim()
                            if (content.isNotBlank()) {
                                snippets.appendLine("--- $entryName ---")
                                snippets.appendLine(content.take(2_500))
                                snippets.appendLine()
                            }
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        }.onFailure { err ->
            warnings.add("ZIP inspection error: ${err.message}")
        }

        val fullText = buildString {
            appendLine("Archive files (${fileTree.size}):")
            fileTree.take(60).forEach { appendLine("  - $it") }
            if (snippets.isNotBlank()) {
                appendLine()
                append(snippets.toString())
            }
        }.trim()

        return ExtractedFileIntelligence(
            displayName = name,
            mimeType = mime,
            category = SparkFileCategory.ZIP,
            byteSize = bytes.size.toLong(),
            extractedText = fullText,
            structuredSummary = "ZIP archive containing ${fileTree.size} file(s)",
            indexKeywords = extractKeywords("$name ${fileTree.joinToString(" ")}"),
            metadata = mapOf("entryCount" to fileTree.size.toString()),
            warnings = warnings
        )
    }

    private fun extractCsv(name: String, mime: String, bytes: ByteArray): ExtractedFileIntelligence {
        val raw = String(bytes, StandardCharsets.UTF_8).trim()
        val lines = raw.lines().filter { it.isNotBlank() }
        val headers = lines.firstOrNull()?.split(',')?.map { it.trim().trim('"') }.orEmpty()
        val rowCount = (lines.size - 1).coerceAtLeast(0)
        return ExtractedFileIntelligence(
            displayName = name,
            mimeType = mime,
            category = SparkFileCategory.CSV,
            byteSize = bytes.size.toLong(),
            extractedText = lines.take(120).joinToString("\n").take(20_000),
            structuredSummary = "CSV table with ${headers.size} column(s) (${headers.take(6).joinToString(", ")}) and $rowCount data row(s)",
            indexKeywords = extractKeywords("$name ${headers.joinToString(" ")}"),
            metadata = mapOf("columns" to headers.size.toString(), "rows" to rowCount.toString())
        )
    }

    private fun extractJson(name: String, mime: String, bytes: ByteArray): ExtractedFileIntelligence {
        val raw = String(bytes, StandardCharsets.UTF_8).trim()
        val structureSummary = runCatching {
            when {
                raw.startsWith("{") -> {
                    val obj = JSONObject(raw)
                    val keys = obj.keys().asSequence().toList()
                    "JSON object with ${keys.size} top-level key(s): ${keys.take(8).joinToString(", ")}"
                }
                raw.startsWith("[") -> {
                    val arr = JSONArray(raw)
                    "JSON array with ${arr.length()} element(s)"
                }
                else -> "JSON document (${raw.length} chars)"
            }
        }.getOrElse { "JSON file (${raw.length} chars, syntax check warning: ${it.message})" }

        return ExtractedFileIntelligence(
            displayName = name,
            mimeType = mime,
            category = SparkFileCategory.JSON,
            byteSize = bytes.size.toLong(),
            extractedText = raw.take(20_000),
            structuredSummary = structureSummary,
            indexKeywords = extractKeywords("$name $structureSummary ${raw.take(2000)}"),
            metadata = mapOf("chars" to raw.length.toString())
        )
    }

    private fun extractImageMetadata(name: String, mime: String, bytes: ByteArray): ExtractedFileIntelligence {
        return ExtractedFileIntelligence(
            displayName = name,
            mimeType = mime,
            category = SparkFileCategory.IMAGE,
            byteSize = bytes.size.toLong(),
            extractedText = "",
            structuredSummary = "Verified image attachment ($mime, ${bytes.size / 1024} KB) staged for multimodal vision analysis",
            indexKeywords = extractKeywords("$name image vision"),
            metadata = mapOf("mime" to mime, "bytes" to bytes.size.toString())
        )
    }

    private fun extractPlainText(
        name: String,
        mime: String,
        category: SparkFileCategory,
        bytes: ByteArray,
        extension: String
    ): ExtractedFileIntelligence {
        val raw = String(bytes, StandardCharsets.UTF_8)
        val lineCount = raw.lines().size
        return ExtractedFileIntelligence(
            displayName = name,
            mimeType = mime,
            category = category,
            byteSize = bytes.size.toLong(),
            extractedText = raw.take(24_000),
            structuredSummary = "${category.label} (${extension.ifBlank { "txt" }}, $lineCount lines, ${raw.length} chars)",
            indexKeywords = extractKeywords("$name ${raw.take(3000)}"),
            metadata = mapOf("lines" to lineCount.toString(), "extension" to extension.ifBlank { "txt" })
        )
    }

    private fun readBoundedBytes(stream: InputStream, maxBytes: Int): ByteArray {
        val buffer = ByteArray(8192)
        val out = ByteArrayOutputStream()
        var total = 0
        while (true) {
            val read = stream.read(buffer)
            if (read <= 0) break
            val allowed = (maxBytes - total).coerceAtMost(read)
            if (allowed > 0) {
                out.write(buffer, 0, allowed)
                total += allowed
            }
            if (total >= maxBytes) break
        }
        return out.toByteArray()
    }

    private fun extractKeywords(text: String): List<String> =
        text.lowercase(Locale.US)
            .split(Regex("[^a-z0-9_]+"))
            .filter { it.length >= 3 }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .take(16)
            .map { it.key }
}
