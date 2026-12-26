package com.xaytag.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Shader
import android.net.Uri
import android.util.LruCache
import java.io.ByteArrayOutputStream

/** Kontaktbilder, quadratisch und klein im Speicher. */
object Photos {
    private val cache = object : LruCache<String, Bitmap>(12 * 1024) { override fun sizeOf(key: String, value: Bitmap) = value.byteCount / 1024 }
    fun cached(uri: String, size: Int): Bitmap? = cache.get("$uri $size")

    fun load(context: Context, uri: String, size: Int): Bitmap? = cached(uri, size) ?: runCatching { square(context, Uri.parse(uri), size) }.getOrNull()?.also { cache.put("$uri $size", it) }

    /** Der mittlere Ausschnitt, höchstens [size] groß. */
    private fun square(context: Context, uri: Uri, size: Int): Bitmap {
        val b = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { d, info, _ ->
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val short = minOf(info.size.width, info.size.height)
            if (short > size) d.setTargetSize((info.size.width * size.toLong() / short).toInt().coerceAtLeast(1), (info.size.height * size.toLong() / short).toInt().coerceAtLeast(1))
        }
        val s = minOf(b.width, b.height)
        return if (b.width == b.height) b else Bitmap.createBitmap(b, (b.width - s) / 2, (b.height - s) / 2, s, s)
    }

    /** Für den Kontaktspeicher. */
    fun jpeg(context: Context, uri: Uri): ByteArray = ByteArrayOutputStream().also { square(context, uri, 720).compress(Bitmap.CompressFormat.JPEG, 88, it) }.toByteArray()

    fun rounded(b: Bitmap, part: Float): Bitmap {
        val out = Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888)
        val r = b.width * part
        Canvas(out).drawRoundRect(0f, 0f, b.width.toFloat(), b.height.toFloat(), r, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) })
        return out
    }
}
