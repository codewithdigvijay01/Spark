package com.example.ui.sharing

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import com.example.R
import java.io.File
import java.io.OutputStream
import java.util.UUID
import kotlin.math.*

enum class CardLayout(val label: String) { FULL("Original"), PORTRAIT("Portrait"), SQUARE("Square") }
enum class CardBackdrop(val label: String) { GLOW("Soft blur"), PAPER("Ivory"), COAL("Ink"), PEACH("Coral") }

data class CardStyle(
    val layout: CardLayout = CardLayout.FULL,
    val backdrop: CardBackdrop = CardBackdrop.GLOW,
    val zoom: Float = 1f,
    val x: Float = .5f,
    val y: Float = .5f
) {
    fun move(scale: Float, dx: Float, dy: Float, crop: CardCrop): CardStyle = copy(
        zoom = (zoom * scale).coerceIn(1f, 4f),
        x = if (crop.dx > 0) (x - dx / crop.dx).coerceIn(0f, 1f) else x,
        y = if (crop.dy > 0) (y - dy / crop.dy).coerceIn(0f, 1f) else y
    )
}

data class CardCrop(val frame: RectF, val destination: RectF, val dx: Float, val dy: Float)

object SparkCardRenderer {
    const val width = 1080
    private const val inset = 54f
    private const val footer = 124f

    fun height(image: Bitmap, layout: CardLayout) = when (layout) {
        CardLayout.SQUARE -> width
        CardLayout.PORTRAIT -> 1350
        CardLayout.FULL -> ((width - 2 * inset) * image.height / image.width + inset + footer)
            .roundToInt().coerceIn(640, 2500)
    }

    fun crop(image: Bitmap, style: CardStyle): CardCrop {
        val h = height(image, style.layout)
        val bounds = RectF(inset, inset, width - inset, h - footer)
        val fit = style.layout == CardLayout.FULL
        val scaleX = bounds.width() / image.width
        val scaleY = bounds.height() / image.height
        val base = if (fit) min(scaleX, scaleY) else max(scaleX, scaleY)
        val vw = min(bounds.width(), image.width * base)
        val vh = min(bounds.height(), image.height * base)
        val left = bounds.centerX() - vw / 2f
        val top = bounds.centerY() - vh / 2f
        val zoom = style.zoom.coerceIn(1f, 4f)
        val dx = (image.width * base * zoom - vw).coerceAtLeast(0f)
        val dy = (image.height * base * zoom - vh).coerceAtLeast(0f)
        val x = left - dx * style.x.coerceIn(0f, 1f)
        val y = top - dy * style.y.coerceIn(0f, 1f)
        return CardCrop(RectF(left, top, left + vw, top + vh), RectF(x, y, x + vw + dx, y + vh + dy), dx, dy)
    }

    /** A tiny colour field, blurred off the main thread. No full-size blur layer or RenderScript. */
    fun blur(image: Bitmap): Bitmap {
        val size = 16
        val small = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        Canvas(small).drawBitmap(image, null, Rect(0, 0, size, size), paint)
        var pixels = IntArray(size * size)
        small.getPixels(pixels, 0, size, 0, 0, size, size)
        repeat(3) {
            pixels = IntArray(pixels.size) { i ->
                var r = 0
                var g = 0
                var b = 0
                var n = 0
                for (dy in -2..2) for (dx in -2..2) {
                    val index = (i / size + dy).coerceIn(0, size - 1) * size + (i % size + dx).coerceIn(0, size - 1)
                    val c = pixels[index]
                    val weight = (3 - abs(dx)) * (3 - abs(dy))
                    r += Color.red(c) * weight
                    g += Color.green(c) * weight
                    b += Color.blue(c) * weight
                    n += weight
                }
                Color.rgb(r / n, g / n, b / n)
            }
        }
        small.setPixels(pixels, 0, size, 0, 0, size, size)
        return small
    }

    /** Both the live preview and the exported image run the same draw pass. */
    fun draw(canvas: Canvas, image: Bitmap, logo: Bitmap, field: Bitmap, style: CardStyle) {
        val h = height(image, style.layout).toFloat()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val dark = style.backdrop == CardBackdrop.COAL
        when (style.backdrop) {
            CardBackdrop.GLOW -> {
                canvas.drawBitmap(field, null, RectF(0f, 0f, width.toFloat(), h), paint)
                canvas.drawColor(0x72fffbf4)
            }
            CardBackdrop.PAPER -> canvas.drawColor(0xfff6f4ef.toInt())
            CardBackdrop.COAL -> canvas.drawColor(0xff171717.toInt())
            CardBackdrop.PEACH -> canvas.drawColor(0xffffd7c4.toInt())
        }
        val (frame, imageBounds) = crop(image, style)
        val radius = min(34f, min(frame.width(), frame.height()) / 6)
        val clip = Path().apply { addRoundRect(frame, radius, radius, Path.Direction.CW) }
        canvas.save()
        canvas.clipPath(clip)
        canvas.drawColor(Color.WHITE)
        canvas.drawBitmap(image, null, imageBounds, paint)
        canvas.restore()
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f
        paint.color = if (dark) 0x40ffffff else 0x20221d16
        canvas.drawPath(clip, paint)
        paint.style = Paint.Style.FILL
        val cy = h - footer / 2f
        val cx = width / 2f
        paint.color = if (dark) 0xff2d2c2b.toInt() else 0xfffefcf7.toInt()
        canvas.drawRoundRect(RectF(cx - 114f, cy - 38f, cx + 114f, cy + 38f), 38f, 38f, paint)
        paint.colorFilter = PorterDuffColorFilter(0xffd4522e.toInt(), PorterDuff.Mode.SRC_IN)
        canvas.drawBitmap(logo, null, RectF(cx - 90f, cy - 26f, cx - 38f, cy + 26f), paint)
        paint.colorFilter = null
        paint.color = if (dark) Color.WHITE else 0xff201f1d.toInt()
        paint.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        paint.textSize = 43f
        canvas.drawText("Spark", cx - 26f, cy - (paint.ascent() + paint.descent()) / 2, paint)
    }

    fun write(image: CardImage, style: CardStyle, output: OutputStream) {
        val result = Bitmap.createBitmap(width, height(image.source, style.layout), Bitmap.Config.ARGB_8888)
        try {
            draw(Canvas(result), image.source, image.logo, image.field, style)
            check(result.compress(Bitmap.CompressFormat.PNG, 100, output))
        } finally {
            result.recycle()
        }
    }
}

class CardImage(val source: Bitmap, val logo: Bitmap, val field: Bitmap = SparkCardRenderer.blur(source))

internal object LocalCards {
    // Render a bounded excerpt on a worker thread. Nothing from surrounding turns is passed in.
    fun message(context: Context, input: String): CardImage {
        val text = input.take(6000).replace(Regex("(?i)\\b(?:sk-|ghp_|github_pat_|AIza)[A-Za-z0-9_-]{16,}"), "[redacted]")
            .replace(Regex("(?i)Bearer\\s+[^\\s]+"), "[redacted]").trim()
        val paint = android.text.TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 42f
            color = Color.rgb(28, 29, 33)
        }
        val layout = android.text.StaticLayout.Builder.obtain(text, 0, text.length, paint, 844)
            .setLineSpacing(7f, 1f).setMaxLines(24)
            .setEllipsize(android.text.TextUtils.TruncateAt.END).build()
        val clipped = input.length > 6000 || (layout.lineCount > 0 &&
            (layout.getEllipsisCount(layout.lineCount - 1) > 0 || layout.getLineEnd(layout.lineCount - 1) < text.length))
        val source = Bitmap.createBitmap(972, layout.height + if (clipped) 210 else 144, Bitmap.Config.ARGB_8888)
        Canvas(source).apply {
            drawColor(Color.WHITE)
            translate(64f, 72f)
            layout.draw(this)
            if (clipped) drawText("Excerpt · shortened", 0f, layout.height + 64f,
                Paint(paint).apply { color = Color.DKGRAY; textSize = 31f })
        }
        return CardImage(source, BitmapFactory.decodeResource(context.resources, R.drawable.ic_spark_brand_black,
            BitmapFactory.Options().apply { inScaled = false }))
    }

    fun load(context: Context, uri: Uri): CardImage {
        require(uri.scheme == "content")
        val resolver = context.contentResolver
        val limit = 2304
        val source = if (Build.VERSION.SDK_INT >= 28) {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val ratio = min(1f, limit.toFloat() / max(info.size.width, info.size.height))
                decoder.setTargetSize(max(1, (info.size.width * ratio).roundToInt()), max(1, (info.size.height * ratio).roundToInt()))
            }
        } else {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            require(opts.outWidth > 0 && opts.outHeight > 0)
            opts.inJustDecodeBounds = false
            while (max(opts.outWidth, opts.outHeight) / opts.inSampleSize.coerceAtLeast(1) > limit)
                opts.inSampleSize = opts.inSampleSize.coerceAtLeast(1) * 2
            val decoded = requireNotNull(resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) })
            val degrees = runCatching { resolver.openInputStream(uri)?.use { when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 0)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90
                ExifInterface.ORIENTATION_ROTATE_180 -> 180
                ExifInterface.ORIENTATION_ROTATE_270 -> 270
                else -> 0
            } } }.getOrNull() ?: 0
            if (degrees == 0) decoded else Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height,
                Matrix().apply { postRotate(degrees.toFloat()) }, true).also { if (it !== decoded) decoded.recycle() }
        }
        val logo = BitmapFactory.decodeResource(context.resources, R.drawable.ic_spark_brand_black,
            BitmapFactory.Options().apply { inScaled = false })
        return CardImage(source, logo)
    }

    fun shareIntent(context: Context, image: CardImage, style: CardStyle): Intent {
        val folder = File(context.cacheDir, "share-cards").apply { mkdirs() }
        folder.listFiles()?.filter { it.lastModified() < System.currentTimeMillis() - 86_400_000L }
            ?.forEach { it.delete() }
        val path = File(folder, "Spark-${UUID.randomUUID()}.png")
        path.outputStream().buffered().use { SparkCardRenderer.write(image, style, it) }
        val content = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", path)
        return Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, content)
            clipData = ClipData.newUri(context.contentResolver, "Spark share card", content)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}
