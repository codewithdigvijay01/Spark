package com.example.ui.screens.main.output

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Play-Policy-compliant export & MediaStore utility for Chat Output Update v1.
 * Uses zero broad storage permissions (MediaStore on Android 10+ and app-scoped cache + FileProvider).
 */
object SparkMediaExportUtil {

    fun copyPlainText(context: Context, text: String, label: String = "Spark AI") {
        try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText(label, text))
        } catch (_: Exception) {
        }
    }

    fun sharePlainText(context: Context, text: String, chooserTitle: String = "Share") {
        try {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(intent, chooserTitle).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
        }
    }

    suspend fun saveBitmapAsPng(
        context: Context,
        bitmap: Bitmap,
        fileNamePrefix: String = "spark_export"
    ): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            val safePrefix = fileNamePrefix.replace(Regex("[^A-Za-z0-9_-]"), "_").take(36).ifBlank { "spark_export" }
            val filename = "${safePrefix}_${System.currentTimeMillis()}.png"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, filename)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/SparkAI")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: error("Unable to create MediaStore image entry")
                resolver.openOutputStream(uri)?.use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                } ?: error("Unable to open image output stream")
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                uri
            } else {
                val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "SparkAI").apply { mkdirs() }
                val file = File(dir, filename)
                FileOutputStream(file).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            }
        }
    }

    suspend fun downloadRemoteImageToGallery(
        context: Context,
        imageUrl: String,
        titleHint: String = "spark_photo"
    ): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            val parsed = URL(imageUrl)
            require(parsed.protocol.equals("https", ignoreCase = true)) { "Only HTTPS images can be saved" }
            val conn = (parsed.openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 10000
                setRequestProperty("User-Agent", "SparkAI-Android/1.0")
            }
            try {
                if (conn.responseCode !in 200..299) error("Download failed (HTTP ${conn.responseCode})")
                val contentType = conn.contentType?.substringBefore(';')?.trim()?.lowercase()
                val (mime, ext) = when {
                    contentType == "image/png" -> "image/png" to "png"
                    contentType == "image/webp" -> "image/webp" to "webp"
                    else -> "image/jpeg" to "jpg"
                }
                val bytes = conn.inputStream.use { it.readBytes() }
                if (bytes.isEmpty()) error("Empty image payload")

                val safePrefix = titleHint.replace(Regex("[^A-Za-z0-9_-]"), "_").take(32).ifBlank { "spark_photo" }
                val filename = "${safePrefix}_${System.currentTimeMillis()}.$ext"
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.Images.Media.DISPLAY_NAME, filename)
                        put(MediaStore.Images.Media.MIME_TYPE, mime)
                        put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/SparkAI")
                        put(MediaStore.Images.Media.IS_PENDING, 1)
                    }
                    val resolver = context.contentResolver
                    val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                        ?: error("Unable to create MediaStore image entry")
                    resolver.openOutputStream(uri)?.use { it.write(bytes) }
                        ?: error("Unable to write downloaded image")
                    values.clear()
                    values.put(MediaStore.Images.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                    uri
                } else {
                    val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "SparkAI").apply { mkdirs() }
                    val file = File(dir, filename)
                    file.writeBytes(bytes)
                    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                }
            } finally {
                conn.disconnect()
            }
        }
    }

    suspend fun saveTextFileToDownloads(
        context: Context,
        content: String,
        fileName: String,
        mimeType: String = "text/html"
    ): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            val safeName = fileName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "spark_mockup.html" }
            val bytes = content.toByteArray(Charsets.UTF_8)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                    put(MediaStore.Downloads.MIME_TYPE, mimeType)
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/SparkAI")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: error("Unable to create download entry")
                resolver.openOutputStream(uri)?.use { it.write(bytes) }
                    ?: error("Unable to write file")
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                uri
            } else {
                val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "SparkAI").apply { mkdirs() }
                val file = File(dir, safeName)
                file.writeBytes(bytes)
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            }
        }
    }

    fun renderTableToBitmap(
        headers: List<String>,
        rows: List<List<String>>,
        isDark: Boolean
    ): Bitmap {
        val colCount = maxOf(headers.size, rows.maxOfOrNull { it.size } ?: 0).coerceAtLeast(1)
        val colWidth = 260
        val pad = 32
        val headerH = 72
        val rowH = 64
        val width = (colCount * colWidth + pad * 2).coerceIn(720, 2400)
        val height = (headerH + rows.size * rowH + pad * 2 + 24).coerceIn(220, 3200)

        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(if (isDark) AndroidColor.parseColor("#0B0B0D") else AndroidColor.WHITE)

        val headerBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isDark) AndroidColor.parseColor("#16161A") else AndroidColor.parseColor("#F5F6F8")
        }
        val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isDark) AndroidColor.parseColor("#26262C") else AndroidColor.parseColor("#E5E7EB")
            strokeWidth = 2f
        }
        val headerTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isDark) AndroidColor.WHITE else AndroidColor.parseColor("#111114")
            textSize = 26f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val cellTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isDark) AndroidColor.parseColor("#E5E7EB") else AndroidColor.parseColor("#26262C")
            textSize = 24f
        }

        val actualColW = (width - pad * 2f) / colCount
        canvas.drawRect(pad.toFloat(), pad.toFloat(), (width - pad).toFloat(), (pad + headerH).toFloat(), headerBgPaint)
        headers.forEachIndexed { c, h ->
            val x = pad + c * actualColW + 14f
            canvas.drawText(h.take(26), x, pad + 44f, headerTextPaint)
        }
        canvas.drawLine(pad.toFloat(), (pad + headerH).toFloat(), (width - pad).toFloat(), (pad + headerH).toFloat(), dividerPaint)

        rows.forEachIndexed { r, row ->
            val yTop = pad + headerH + r * rowH
            row.forEachIndexed { c, cell ->
                val x = pad + c * actualColW + 14f
                canvas.drawText(cell.take(28), x, yTop + 40f, if (c == 0) headerTextPaint.apply { textSize = 24f } else cellTextPaint)
            }
            canvas.drawLine(pad.toFloat(), (yTop + rowH).toFloat(), (width - pad).toFloat(), (yTop + rowH).toFloat(), dividerPaint)
        }
        return bmp
    }

    fun tableToMarkdown(headers: List<String>, rows: List<List<String>>): String {
        val sb = StringBuilder()
        sb.append("| ").append(headers.joinToString(" | ")).append(" |\n")
        sb.append("| ").append(headers.joinToString(" | ") { "---" }).append(" |\n")
        rows.forEach { r ->
            sb.append("| ").append(r.joinToString(" | ")).append(" |\n")
        }
        return sb.toString().trim()
    }

    fun tableToCsv(headers: List<String>, rows: List<List<String>>): String {
        fun esc(v: String): String {
            val clean = v.replace("\"", "\"\"")
            return if (clean.contains(',') || clean.contains('"') || clean.contains('\n')) "\"$clean\"" else clean
        }
        val sb = StringBuilder()
        sb.append(headers.joinToString(",") { esc(it) }).append('\n')
        rows.forEach { r ->
            sb.append(r.joinToString(",") { esc(it) }).append('\n')
        }
        return sb.toString().trim()
    }

    /**
     * §7 N5 — Share an exported file URI cleanly using Android share sheet + FileProvider.
     */
    fun shareUri(context: Context, uri: Uri, mimeType: String, chooserTitle: String = "Share from Spark AI") {
        try {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(intent, chooserTitle).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
        }
    }

    /**
     * §7 N5 — Render a complete Spark answer (title + cleaned text/blocks + source domains)
     * into a crisp 1080px-wide PNG saved to MediaStore + shareable cache URI.
     */
    suspend fun exportAnswerAsPng(
        context: Context,
        title: String,
        rawMarkdown: String,
        sourceDomains: List<String> = emptyList(),
        isDark: Boolean = false
    ): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            val lines = formatAnswerExportLines(title, rawMarkdown, sourceDomains)
            val width = 1080
            val padX = 64f
            val maxTextW = width - padX * 2f
            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (isDark) AndroidColor.WHITE else AndroidColor.parseColor("#111216")
                textSize = 42f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val headingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (isDark) AndroidColor.parseColor("#F5F6FA") else AndroidColor.parseColor("#111216")
                textSize = 32f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (isDark) AndroidColor.parseColor("#D4D7DF") else AndroidColor.parseColor("#2A2D36")
                textSize = 27f
            }
            val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (isDark) AndroidColor.parseColor("#8A90A0") else AndroidColor.parseColor("#6B7280")
                textSize = 22f
            }

            data class DrawLine(val text: String, val paint: Paint, val lineH: Float)
            val wrapped = mutableListOf<DrawLine>()
            wrapped.add(DrawLine("Spark AI", metaPaint, 36f))
            wrapTextLines(title.ifBlank { "Spark Answer" }, titlePaint, maxTextW).forEach {
                wrapped.add(DrawLine(it, titlePaint, 56f))
            }
            wrapped.add(DrawLine("", bodyPaint, 16f))
            lines.forEach { (kind, text) ->
                when (kind) {
                    "h" -> wrapTextLines(text, headingPaint, maxTextW).forEach { wrapped.add(DrawLine(it, headingPaint, 46f)) }
                    "meta" -> wrapTextLines(text, metaPaint, maxTextW).forEach { wrapped.add(DrawLine(it, metaPaint, 34f)) }
                    "gap" -> wrapped.add(DrawLine("", bodyPaint, 18f))
                    else -> wrapTextLines(text, bodyPaint, maxTextW).forEach { wrapped.add(DrawLine(it, bodyPaint, 40f)) }
                }
            }

            val totalH = (wrapped.sumOf { it.lineH.toDouble() }.toInt() + 140).coerceIn(480, 6800)
            val bmp = Bitmap.createBitmap(width, totalH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.drawColor(if (isDark) AndroidColor.parseColor("#0B0C10") else AndroidColor.WHITE)

            var y = 76f
            wrapped.forEach { dl ->
                if (dl.text.isNotEmpty() && y < totalH - 40f) {
                    canvas.drawText(dl.text, padX, y, dl.paint)
                }
                y += dl.lineH
            }

            val saved = saveBitmapAsPng(context, bmp, "spark_answer").getOrThrow()
            // Also write to cache FileProvider for universal ACTION_SEND sharing
            val cacheDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val shareFile = File(cacheDir, "spark_answer_${System.currentTimeMillis()}.png")
            FileOutputStream(shareFile).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bmp.recycle()
            runCatching {
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", shareFile)
            }.getOrElse { saved }
        }
    }

    /**
     * §7 N5 — Render a complete Spark answer into a crisp multi-page PDF via `PdfDocument`
     * and return a FileProvider URI ready for Android Share Sheet.
     */
    suspend fun exportAnswerAsPdf(
        context: Context,
        title: String,
        rawMarkdown: String,
        sourceDomains: List<String> = emptyList()
    ): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            val pageW = 595 // A4 points (72 DPI)
            val pageH = 842
            val marginX = 42f
            val marginTop = 48f
            val marginBottom = 48f
            val maxW = pageW - marginX * 2f

            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = AndroidColor.parseColor("#111216")
                textSize = 20f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val headingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = AndroidColor.parseColor("#111216")
                textSize = 14.5f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = AndroidColor.parseColor("#262830")
                textSize = 11.5f
            }
            val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = AndroidColor.parseColor("#6B7280")
                textSize = 9.5f
            }

            data class PdfLine(val text: String, val paint: Paint, val stepY: Float)
            val flow = mutableListOf<PdfLine>()
            flow.add(PdfLine("SPARK AI · EXPORTED ANSWER", metaPaint, 16f))
            wrapTextLines(title.ifBlank { "Spark Answer" }, titlePaint, maxW).forEach {
                flow.add(PdfLine(it, titlePaint, 26f))
            }
            flow.add(PdfLine("", bodyPaint, 10f))

            formatAnswerExportLines(title, rawMarkdown, sourceDomains).forEach { (kind, text) ->
                when (kind) {
                    "h" -> wrapTextLines(text, headingPaint, maxW).forEach { flow.add(PdfLine(it, headingPaint, 20f)) }
                    "meta" -> wrapTextLines(text, metaPaint, maxW).forEach { flow.add(PdfLine(it, metaPaint, 15f)) }
                    "gap" -> flow.add(PdfLine("", bodyPaint, 8f))
                    else -> wrapTextLines(text, bodyPaint, maxW).forEach { flow.add(PdfLine(it, bodyPaint, 16f)) }
                }
            }

            val pdf = android.graphics.pdf.PdfDocument()
            var pageNum = 1
            var page = pdf.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(pageW, pageH, pageNum).create())
            var canvas = page.canvas
            var y = marginTop

            flow.forEach { line ->
                if (y + line.stepY > pageH - marginBottom) {
                    canvas.drawText("Page $pageNum", pageW - marginX - 38f, pageH - 22f, metaPaint)
                    pdf.finishPage(page)
                    pageNum += 1
                    page = pdf.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(pageW, pageH, pageNum).create())
                    canvas = page.canvas
                    y = marginTop
                }
                if (line.text.isNotEmpty()) {
                    canvas.drawText(line.text, marginX, y, line.paint)
                }
                y += line.stepY
            }
            canvas.drawText("Page $pageNum", pageW - marginX - 38f, pageH - 22f, metaPaint)
            pdf.finishPage(page)

            val safePrefix = title.replace(Regex("[^A-Za-z0-9_-]"), "_").take(28).ifBlank { "spark_answer" }
            val fileName = "${safePrefix}_${System.currentTimeMillis()}.pdf"
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val pdfFile = File(exportDir, fileName)
            FileOutputStream(pdfFile).use { pdf.writeTo(it) }
            pdf.close()

            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", pdfFile)
        }
    }

    private fun formatAnswerExportLines(
        title: String,
        rawMarkdown: String,
        sourceDomains: List<String>
    ): List<Pair<String, String>> {
        val cleaned = rawMarkdown
            .replace(Regex("<spark-block[^>]*>[\\s\\S]*?</spark-block>", RegexOption.IGNORE_CASE), "\n[Interactive Spark Block included in app]\n")
            .replace(Regex("<spark-block[^>]*/>", RegexOption.IGNORE_CASE), "")
            .replace(Regex("```[a-zA-Z0-9_-]*"), "")
            .replace("**", "")
            .replace("__", "")
            .replace("`", "")

        val out = mutableListOf<Pair<String, String>>()
        cleaned.lines().forEach { rawLine ->
            val trimmed = rawLine.trim()
            when {
                trimmed.isEmpty() -> out.add("gap" to "")
                trimmed.startsWith("#") -> out.add("h" to trimmed.trimStart('#', ' '))
                trimmed.startsWith("|") && trimmed.endsWith("|") -> {
                    if (!trimmed.replace("|", "").replace("-", "").replace(":", "").isBlank()) {
                        out.add("b" to trimmed.trim('|').split('|').joinToString("  ·  ") { it.trim() })
                    }
                }
                else -> out.add("b" to trimmed)
            }
        }
        val cleanDomains = sourceDomains.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (cleanDomains.isNotEmpty()) {
            out.add("gap" to "")
            out.add("meta" to "Sources: ${cleanDomains.joinToString(" · ")}")
        }
        return out
    }

    private fun wrapTextLines(text: String, paint: Paint, maxWidth: Float): List<String> {
        if (text.isBlank()) return emptyList()
        val words = text.split(Regex("\\s+"))
        val lines = mutableListOf<String>()
        var current = StringBuilder()
        for (word in words) {
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (paint.measureText(candidate) <= maxWidth) {
                if (current.isNotEmpty()) current.append(' ')
                current.append(word)
            } else {
                if (current.isNotEmpty()) {
                    lines.add(current.toString())
                    current = StringBuilder(word)
                } else {
                    lines.add(word.take(64))
                }
            }
        }
        if (current.isNotEmpty()) lines.add(current.toString())
        return lines
    }
}
