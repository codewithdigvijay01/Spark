package com.example.util

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import androidx.core.content.FileProvider
import com.example.ui.screens.main.ChatMessage
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ExportResult(
    val fileUri: Uri,
    val cacheFile: File,
    val fileName: String,
    val mimeType: String,
    val isSuccess: Boolean = true,
    val errorMessage: String? = null
)

object ExportManager {
    private const val TAG = "ExportManager"

    // Standard A4 dimensions in PostScript points (72 points per inch)
    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN_LEFT = 40f
    private const val MARGIN_RIGHT = 555f
    private const val MARGIN_TOP = 50f
    private const val MARGIN_BOTTOM = 790f
    private const val USABLE_WIDTH = MARGIN_RIGHT - MARGIN_LEFT

    /**
     * Cleans text for plain-text export while preserving clean headings and structure.
     */
    fun cleanForPlainText(markdown: String): String {
        return markdown
            .replace(Regex("```([a-zA-Z]*)\\n([\\s\\S]*?)```"), "\n--- Code Snippet ($1) ---\n$2\n------------------------\n")
            .replace(Regex("`([^`]+)`"), "$1")
            .replace(Regex("\\[([^\\]]+)\\]\\([^\\)]+\\)"), "$1")
            .replace(Regex("!\\[[^\\]]*\\]\\([^\\)]+\\)"), "")
            .replace(Regex("(?m)^#{1,6}\\s+(.+)"), "\n== $1 ==\n")
            .replace(Regex("[*_~]{1,3}"), "")
            .replace(Regex("\\[sticker:[^\\]]+\\]"), "")
            .trim()
    }

    /**
     * Exports either a single message or the whole chat to TXT format.
     */
    fun exportToTxt(
        context: Context,
        chatTitle: String,
        messages: List<ChatMessage>,
        isSingleAnswer: Boolean
    ): Result<ExportResult> {
        val appContext = context.applicationContext
        val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
        val fileName = if (isSingleAnswer) "SparkAI_Answer_$timestamp.txt" else "SparkAI_${sanitizeFileName(chatTitle)}_$timestamp.txt"

        val sb = StringBuilder()
        sb.append("==================================================\n")
        sb.append(" Spark AI - Exported Conversation\n")
        sb.append(" Title: ").append(chatTitle.ifBlank { "Untitled" }).append("\n")
        sb.append(" Exported on: ").append(dateFormat.format(Date())).append("\n")
        sb.append("==================================================\n\n")

        for (msg in messages) {
            val role = if (msg.isUser) "USER" else "SPARK AI"
            sb.append("--------------------------------------------------\n")
            sb.append("[$role]\n")
            sb.append(cleanForPlainText(msg.text)).append("\n\n")
        }

        val textContent = sb.toString()

        return try {
            // Write to app cache dir for FileProvider
            val exportDir = File(appContext.cacheDir, "exports").apply { mkdirs() }
            val cacheFile = File(exportDir, fileName)
            FileOutputStream(cacheFile).use { fos ->
                fos.write(textContent.toByteArray(Charsets.UTF_8))
            }

            // Write to MediaStore Downloads/SparkAI
            val resolver = appContext.contentResolver
            val contentValues = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, "text/plain")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/SparkAI")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
            }

            val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Downloads.EXTERNAL_CONTENT_URI
            } else {
                MediaStore.Files.getContentUri("external")
            }

            val uri = resolver.insert(collection, contentValues)
                ?: return Result.failure(Exception("Unable to create file in Downloads"))

            resolver.openOutputStream(uri)?.use { os ->
                os.write(textContent.toByteArray(Charsets.UTF_8))
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                contentValues.clear()
                contentValues.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, contentValues, null, null)
            }

            val fileProviderUri = FileProvider.getUriForFile(
                appContext,
                "${appContext.packageName}.fileprovider",
                cacheFile
            )

            Result.success(
                ExportResult(
                    fileUri = fileProviderUri,
                    cacheFile = cacheFile,
                    fileName = fileName,
                    mimeType = "text/plain"
                )
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to export TXT", e)
            Result.failure(e)
        }
    }

    /**
     * Exports either a single answer or the whole chat to a formatted A4 PDF Document
     * supporting English, Hindi (Devanagari), headings, bullets, and monospace code blocks.
     */
    fun exportToPdf(
        context: Context,
        chatTitle: String,
        messages: List<ChatMessage>,
        isSingleAnswer: Boolean
    ): Result<ExportResult> {
        val appContext = context.applicationContext
        val dateFormat = SimpleDateFormat("MMM dd, yyyy HH:mm", Locale.getDefault())
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
        val fileName = if (isSingleAnswer) "SparkAI_Answer_$timestamp.pdf" else "SparkAI_${sanitizeFileName(chatTitle)}_$timestamp.pdf"

        val pdfDoc = PdfDocument()

        // Setup Paints
        val titlePaint = Paint().apply {
            isAntiAlias = true
            textSize = 18f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            color = Color.rgb(15, 23, 42) // Dark slate
        }

        val subTitlePaint = Paint().apply {
            isAntiAlias = true
            textSize = 10f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            color = Color.rgb(100, 116, 139) // Slate gray
        }

        val headingPaint = Paint().apply {
            isAntiAlias = true
            textSize = 14f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            color = Color.rgb(2, 132, 199) // Sky blue accent
        }

        val roleHeaderPaint = Paint().apply {
            isAntiAlias = true
            textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            color = Color.rgb(71, 85, 105)
        }

        val bodyPaint = Paint().apply {
            isAntiAlias = true
            textSize = 10.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            color = Color.rgb(30, 41, 59)
        }

        val codePaint = Paint().apply {
            isAntiAlias = true
            textSize = 9.5f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
            color = Color.rgb(226, 232, 240)
        }

        val codeBgPaint = Paint().apply {
            color = Color.rgb(30, 41, 59)
            style = Paint.Style.FILL
        }

        val bulletPaint = Paint().apply {
            isAntiAlias = true
            color = Color.rgb(56, 189, 248) // Electric cyan dot
            style = Paint.Style.FILL
        }

        val dividerPaint = Paint().apply {
            color = Color.rgb(226, 232, 240)
            strokeWidth = 1f
        }

        val footerPaint = Paint().apply {
            isAntiAlias = true
            textSize = 8.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            color = Color.rgb(148, 163, 184)
        }

        var pageNumber = 1
        var pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
        var currentPage = pdfDoc.startPage(pageInfo)
        var canvas = currentPage.canvas
        var yCursor = MARGIN_TOP

        // Helper to draw Header
        fun drawPageHeader(c: Canvas) {
            c.drawText("Spark AI", MARGIN_LEFT, yCursor, titlePaint)
            val titleText = chatTitle.ifBlank { "Conversation" }.take(60)
            c.drawText(titleText, MARGIN_LEFT, yCursor + 16f, subTitlePaint)
            val dateStr = dateFormat.format(Date())
            val dateWidth = subTitlePaint.measureText(dateStr)
            c.drawText(dateStr, MARGIN_RIGHT - dateWidth, yCursor + 16f, subTitlePaint)

            c.drawLine(MARGIN_LEFT, yCursor + 26f, MARGIN_RIGHT, yCursor + 26f, dividerPaint)
            yCursor += 40f
        }

        // Draw initial header
        drawPageHeader(canvas)

        // Helper to handle new page
        fun ensureSpace(neededHeight: Float) {
            if (yCursor + neededHeight > MARGIN_BOTTOM) {
                // Draw footer before closing page
                drawFooter(canvas, pageNumber)
                pdfDoc.finishPage(currentPage)

                pageNumber++
                pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
                currentPage = pdfDoc.startPage(pageInfo)
                canvas = currentPage.canvas
                yCursor = MARGIN_TOP
                drawPageHeader(canvas)
            }
        }

        // Render messages
        for (msg in messages) {
            val roleLabel = if (msg.isUser) "User" else "Spark AI"
            ensureSpace(32f)

            canvas.drawText(roleLabel, MARGIN_LEFT, yCursor, roleHeaderPaint)
            yCursor += 16f

            val rawLines = msg.text.lines()
            var inCodeBlock = false
            val codeLines = mutableListOf<String>()

            for (line in rawLines) {
                val trimmed = line.trim()

                if (trimmed.startsWith("```")) {
                    if (inCodeBlock) {
                        // End code block
                        val boxHeight = (codeLines.size * 14f) + 16f
                        ensureSpace(boxHeight + 8f)
                        val rect = RectF(MARGIN_LEFT, yCursor, MARGIN_RIGHT, yCursor + boxHeight)
                        canvas.drawRoundRect(rect, 4f, 4f, codeBgPaint)

                        var codeY = yCursor + 14f
                        for (cLine in codeLines) {
                            canvas.drawText(cLine.take(80), MARGIN_LEFT + 8f, codeY, codePaint)
                            codeY += 14f
                        }
                        yCursor += boxHeight + 10f
                        codeLines.clear()
                        inCodeBlock = false
                    } else {
                        inCodeBlock = true
                        codeLines.clear()
                    }
                    continue
                }

                if (inCodeBlock) {
                    codeLines.add(line)
                    continue
                }

                // Check heading
                if (trimmed.startsWith("#")) {
                    val headingText = trimmed.replace(Regex("^#{1,6}\\s+"), "")
                    ensureSpace(24f)
                    canvas.drawText(headingText, MARGIN_LEFT, yCursor, headingPaint)
                    yCursor += 20f
                    continue
                }

                // Check bullet
                if (trimmed.startsWith("- ") || trimmed.startsWith("* ") || trimmed.startsWith("• ")) {
                    val bulletText = trimmed.substring(2).trim()
                    val wrappedLines = wrapText(bulletText, bodyPaint, USABLE_WIDTH - 16f)
                    val blockHeight = (wrappedLines.size * 15f) + 4f
                    ensureSpace(blockHeight)

                    // Draw glowing bullet dot
                    canvas.drawCircle(MARGIN_LEFT + 4f, yCursor - 3.5f, 2.5f, bulletPaint)

                    var textY = yCursor
                    for (wLine in wrappedLines) {
                        canvas.drawText(wLine, MARGIN_LEFT + 14f, textY, bodyPaint)
                        textY += 15f
                    }
                    yCursor += blockHeight
                    continue
                }

                // Empty line
                if (trimmed.isEmpty()) {
                    yCursor += 8f
                    continue
                }

                // Normal paragraph line
                val cleanLine = trimmed
                    .replace(Regex("[*_~`]{1,3}"), "")
                    .replace(Regex("\\[([^\\]]+)\\]\\([^\\)]+\\)"), "$1")
                    .replace(Regex("\\[sticker:[^\\]]+\\]"), "")

                val wrapped = wrapText(cleanLine, bodyPaint, USABLE_WIDTH)
                val blockHeight = wrapped.size * 15f
                ensureSpace(blockHeight + 4f)

                for (wLine in wrapped) {
                    canvas.drawText(wLine, MARGIN_LEFT, yCursor, bodyPaint)
                    yCursor += 15f
                }
            }

            // Flush remaining code block if unclosed
            if (codeLines.isNotEmpty()) {
                val boxHeight = (codeLines.size * 14f) + 16f
                ensureSpace(boxHeight + 8f)
                val rect = RectF(MARGIN_LEFT, yCursor, MARGIN_RIGHT, yCursor + boxHeight)
                canvas.drawRoundRect(rect, 4f, 4f, codeBgPaint)

                var codeY = yCursor + 14f
                for (cLine in codeLines) {
                    canvas.drawText(cLine.take(80), MARGIN_LEFT + 8f, codeY, codePaint)
                    codeY += 14f
                }
                yCursor += boxHeight + 10f
                codeLines.clear()
            }

            yCursor += 14f
        }

        // Draw footer on the final page
        drawFooter(canvas, pageNumber)
        pdfDoc.finishPage(currentPage)

        // Save PDF to cache and Downloads
        return try {
            val exportDir = File(appContext.cacheDir, "exports").apply { mkdirs() }
            val cacheFile = File(exportDir, fileName)
            FileOutputStream(cacheFile).use { fos ->
                pdfDoc.writeTo(fos)
            }
            pdfDoc.close()

            // Save to MediaStore
            val resolver = appContext.contentResolver
            val contentValues = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/SparkAI")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
            }

            val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Downloads.EXTERNAL_CONTENT_URI
            } else {
                MediaStore.Files.getContentUri("external")
            }

            val uri = resolver.insert(collection, contentValues)
                ?: return Result.failure(Exception("Unable to create PDF record in Downloads"))

            resolver.openOutputStream(uri)?.use { os ->
                FileInputStream(cacheFile).use { fis ->
                    fis.copyTo(os)
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                contentValues.clear()
                contentValues.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, contentValues, null, null)
            }

            val fileProviderUri = FileProvider.getUriForFile(
                appContext,
                "${appContext.packageName}.fileprovider",
                cacheFile
            )

            Result.success(
                ExportResult(
                    fileUri = fileProviderUri,
                    cacheFile = cacheFile,
                    fileName = fileName,
                    mimeType = "application/pdf"
                )
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to write PDF", e)
            Result.failure(e)
        }
    }

    /**
     * PART F: Exports a Book Studio session as a formatted Book PDF containing:
     * 1. A styled Cover Page
     * 2. A Table of Contents
     * 3. The assistant's chapters only (excluding user prompts)
     */
    fun exportAsBookPdf(
        context: Context,
        bookTitle: String,
        messages: List<ChatMessage>
    ): Result<ExportResult> {
        val appContext = context.applicationContext
        val dateFormat = SimpleDateFormat("MMMM dd, yyyy", Locale.getDefault())
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
        val cleanBookTitle = bookTitle.ifBlank { "Untitled Spark Book" }
        val fileName = "SparkBook_${sanitizeFileName(cleanBookTitle)}_$timestamp.pdf"

        val assistantMessages = messages.filter { !it.isUser && it.errorText == null && it.text.isNotBlank() }
        val chapters = if (assistantMessages.isNotEmpty()) {
            assistantMessages.mapIndexed { idx, msg ->
                val extractedHeading = msg.text.lines()
                    .map { it.trim() }
                    .firstOrNull { it.startsWith("#") || it.startsWith("Chapter", ignoreCase = true) }
                    ?.replace(Regex("^#{1,6}\\s+"), "")
                    ?.replace(Regex("[*_`]+"), "")
                    ?.trim()
                val chapterTitle = if (!extractedHeading.isNullOrBlank()) {
                    extractedHeading.take(68)
                } else {
                    "Chapter ${idx + 1}"
                }
                Pair(chapterTitle, msg.text)
            }
        } else {
            listOf("Chapter 1" to "No assistant chapters written yet.")
        }

        val pdfDoc = PdfDocument()

        val coverBadgePaint = Paint().apply {
            isAntiAlias = true
            textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            color = Color.rgb(59, 130, 246)
            textAlign = Paint.Align.CENTER
        }
        val coverTitlePaint = Paint().apply {
            isAntiAlias = true
            textSize = 28f
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
            color = Color.rgb(11, 11, 15)
            textAlign = Paint.Align.CENTER
        }
        val coverSubPaint = Paint().apply {
            isAntiAlias = true
            textSize = 12f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            color = Color.rgb(107, 114, 128)
            textAlign = Paint.Align.CENTER
        }
        val tocTitlePaint = Paint().apply {
            isAntiAlias = true
            textSize = 20f
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
            color = Color.rgb(11, 11, 15)
        }
        val tocEntryPaint = Paint().apply {
            isAntiAlias = true
            textSize = 12f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            color = Color.rgb(30, 41, 59)
        }
        val chapterTitlePaint = Paint().apply {
            isAntiAlias = true
            textSize = 18f
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
            color = Color.rgb(15, 23, 42)
        }
        val bodyPaint = Paint().apply {
            isAntiAlias = true
            textSize = 11f
            typeface = Typeface.create(Typeface.SERIF, Typeface.NORMAL)
            color = Color.rgb(30, 41, 59)
        }
        val dividerPaint = Paint().apply {
            color = Color.rgb(226, 232, 240)
            strokeWidth = 1f
        }

        var pageNumber = 1

        // 1. COVER PAGE
        val coverPageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
        val coverPage = pdfDoc.startPage(coverPageInfo)
        val coverCanvas = coverPage.canvas
        val centerX = PAGE_WIDTH / 2f

        val borderPaint = Paint().apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.5f
            color = Color.rgb(219, 234, 254)
        }
        coverCanvas.drawRoundRect(
            RectF(32f, 36f, PAGE_WIDTH - 32f, PAGE_HEIGHT - 36f),
            16f,
            16f,
            borderPaint
        )

        coverCanvas.drawText("SPARK BOOK STUDIO", centerX, 260f, coverBadgePaint)
        val wrappedBookTitle = wrapText(cleanBookTitle, coverTitlePaint, USABLE_WIDTH - 40f)
        var titleY = 320f
        for (line in wrappedBookTitle) {
            coverCanvas.drawText(line, centerX, titleY, coverTitlePaint)
            titleY += 36f
        }
        coverCanvas.drawLine(centerX - 60f, titleY + 12f, centerX + 60f, titleY + 12f, dividerPaint)
        coverCanvas.drawText("${chapters.size} ${if (chapters.size == 1) "Chapter" else "Chapters"}", centerX, titleY + 42f, coverSubPaint)
        coverCanvas.drawText("Published on ${dateFormat.format(Date())}", centerX, PAGE_HEIGHT - 90f, coverSubPaint)
        pdfDoc.finishPage(coverPage)

        // 2. TABLE OF CONTENTS PAGE
        pageNumber++
        val tocPageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
        val tocPage = pdfDoc.startPage(tocPageInfo)
        val tocCanvas = tocPage.canvas
        var tocY = MARGIN_TOP + 24f
        tocCanvas.drawText("Table of Contents", MARGIN_LEFT, tocY, tocTitlePaint)
        tocY += 14f
        tocCanvas.drawLine(MARGIN_LEFT, tocY, MARGIN_RIGHT, tocY, dividerPaint)
        tocY += 28f

        chapters.forEachIndexed { index, (chTitle, _) ->
            if (tocY < MARGIN_BOTTOM - 24f) {
                val entryLabel = "${index + 1}.  $chTitle"
                tocCanvas.drawText(entryLabel.take(62), MARGIN_LEFT, tocY, tocEntryPaint)
                tocY += 24f
            }
        }
        drawFooter(tocCanvas, pageNumber)
        pdfDoc.finishPage(tocPage)

        // 3. ASSISTANT'S CHAPTERS ONLY
        for ((index, chapterPair) in chapters.withIndex()) {
            val (chapterTitle, chapterText) = chapterPair
            pageNumber++
            var pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
            var currentPage = pdfDoc.startPage(pageInfo)
            var canvas = currentPage.canvas
            var yCursor = MARGIN_TOP + 16f

            // Chapter header
            canvas.drawText("CHAPTER ${index + 1}", MARGIN_LEFT, yCursor, coverBadgePaint.apply { textAlign = Paint.Align.LEFT })
            yCursor += 24f
            val wrappedChTitle = wrapText(chapterTitle, chapterTitlePaint, USABLE_WIDTH)
            for (tLine in wrappedChTitle) {
                canvas.drawText(tLine, MARGIN_LEFT, yCursor, chapterTitlePaint)
                yCursor += 24f
            }
            canvas.drawLine(MARGIN_LEFT, yCursor, MARGIN_RIGHT, yCursor, dividerPaint)
            yCursor += 24f

            fun ensureChapterSpace(needed: Float) {
                if (yCursor + needed > MARGIN_BOTTOM) {
                    drawFooter(canvas, pageNumber)
                    pdfDoc.finishPage(currentPage)
                    pageNumber++
                    pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
                    currentPage = pdfDoc.startPage(pageInfo)
                    canvas = currentPage.canvas
                    yCursor = MARGIN_TOP + 10f
                }
            }

            for (rawLine in chapterText.lines()) {
                val trimmed = rawLine.trim()
                if (trimmed.isEmpty()) {
                    yCursor += 10f
                    continue
                }
                val cleanLine = trimmed
                    .replace(Regex("^#{1,6}\\s+"), "")
                    .replace(Regex("[*_~`]{1,3}"), "")
                    .replace(Regex("\\[sticker:[^\\]]+\\]"), "")
                val wrapped = wrapText(cleanLine, bodyPaint, USABLE_WIDTH)
                ensureChapterSpace(wrapped.size * 16f + 4f)
                for (wLine in wrapped) {
                    canvas.drawText(wLine, MARGIN_LEFT, yCursor, bodyPaint)
                    yCursor += 16f
                }
            }

            drawFooter(canvas, pageNumber)
            pdfDoc.finishPage(currentPage)
        }

        return try {
            val exportDir = File(appContext.cacheDir, "exports").apply { mkdirs() }
            val cacheFile = File(exportDir, fileName)
            FileOutputStream(cacheFile).use { fos ->
                pdfDoc.writeTo(fos)
            }
            pdfDoc.close()

            val resolver = appContext.contentResolver
            val contentValues = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/SparkAI")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
            }
            val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Downloads.EXTERNAL_CONTENT_URI
            } else {
                MediaStore.Files.getContentUri("external")
            }
            val uri = resolver.insert(collection, contentValues)
                ?: return Result.failure(Exception("Unable to create Book PDF in Downloads"))

            resolver.openOutputStream(uri)?.use { os ->
                FileInputStream(cacheFile).use { fis ->
                    fis.copyTo(os)
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                contentValues.clear()
                contentValues.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, contentValues, null, null)
            }

            val fileProviderUri = FileProvider.getUriForFile(
                appContext,
                "${appContext.packageName}.fileprovider",
                cacheFile
            )

            Result.success(
                ExportResult(
                    fileUri = fileProviderUri,
                    cacheFile = cacheFile,
                    fileName = fileName,
                    mimeType = "application/pdf"
                )
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to write Book PDF", e)
            Result.failure(e)
        }
    }

    private fun drawFooter(canvas: Canvas, pageNumber: Int) {
        val footerText = "Made with Spark AI"
        val pageText = "Page $pageNumber"
        val footerPaint = Paint().apply {
            isAntiAlias = true
            textSize = 8.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            color = Color.rgb(148, 163, 184)
        }

        canvas.drawLine(MARGIN_LEFT, MARGIN_BOTTOM + 8f, MARGIN_RIGHT, MARGIN_BOTTOM + 8f, Paint().apply {
            color = Color.rgb(241, 245, 249)
            strokeWidth = 0.5f
        })

        canvas.drawText(footerText, MARGIN_LEFT, MARGIN_BOTTOM + 22f, footerPaint)
        val pWidth = footerPaint.measureText(pageText)
        canvas.drawText(pageText, MARGIN_RIGHT - pWidth, MARGIN_BOTTOM + 22f, footerPaint)
    }

    private fun wrapText(text: String, paint: Paint, maxWidth: Float): List<String> {
        val words = text.split(" ")
        val lines = mutableListOf<String>()
        var currentLine = StringBuilder()

        for (word in words) {
            val candidate = if (currentLine.isEmpty()) word else "$currentLine $word"
            if (paint.measureText(candidate) <= maxWidth) {
                currentLine.append(if (currentLine.isEmpty()) "" else " ").append(word)
            } else {
                if (currentLine.isNotEmpty()) {
                    lines.add(currentLine.toString())
                    currentLine = StringBuilder()
                }
                if (paint.measureText(word) > maxWidth) {
                    // Split very long word
                    var rem = word
                    while (rem.isNotEmpty()) {
                        var count = rem.length
                        while (count > 0 && paint.measureText(rem.substring(0, count)) > maxWidth) {
                            count--
                        }
                        if (count == 0) count = 1
                        lines.add(rem.substring(0, count))
                        rem = rem.substring(count)
                    }
                } else {
                    currentLine.append(word)
                }
            }
        }
        if (currentLine.isNotEmpty()) {
            lines.add(currentLine.toString())
        }
        return lines
    }

    private fun sanitizeFileName(name: String): String {
        return name.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(30).trim('_')
    }

    fun openFile(context: Context, result: ExportResult) {
        try {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(result.fileUri, result.mimeType)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            Log.e(TAG, "No activity found to open file", e)
        }
    }

    fun shareFile(context: Context, result: ExportResult) {
        try {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = result.mimeType
                putExtra(Intent.EXTRA_STREAM, result.fileUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(intent, "Share Exported File").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to share file", e)
        }
    }
}
