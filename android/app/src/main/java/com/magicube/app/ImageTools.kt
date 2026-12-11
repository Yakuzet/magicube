package com.magicube.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Movie
import android.graphics.Paint
import android.media.MediaMetadataRetriever
import android.net.Uri
import java.io.ByteArrayOutputStream
import kotlin.math.max

/** Kırpma: görüntü pikseli -> önizleme kutusu pikseli ölçeği ve görüntünün sol üst köşesinin kutudaki yeri. */
data class CropTransform(val scale: Float, val offX: Float, val offY: Float, val viewport: Float)

object ImageTools {
    const val SIZE = 240

    fun decode(ctx: Context, uri: Uri, maxDim: Int = 2048): Bitmap {
        val src = ImageDecoder.createSource(ctx.contentResolver, uri)
        return ImageDecoder.decodeBitmap(src) { dec, info, _ ->
            dec.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val m = max(info.size.width, info.size.height)
            var sample = 1
            while (m / (sample * 2) >= maxDim) sample *= 2
            dec.setTargetSampleSize(sample)
        }
    }

    fun rotate90(b: Bitmap): Bitmap =
        Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(90f) }, true)

    /** Kırpılmış görüntüyü 240x240 olarak çizer (büyük kaynaklarda kademeli küçültme ile). */
    fun render(src: Bitmap, t: CropTransform, size: Int = SIZE, bg: Int = 0xFF000000.toInt()): Bitmap {
        var img = src
        var s = t.scale * size / t.viewport
        var halvings = 0
        while (s < 0.5f && img.width > 2 && img.height > 2) {
            val next = Bitmap.createScaledBitmap(img, img.width / 2, img.height / 2, true)
            if (img !== src) img.recycle()
            img = next
            s *= 2f
            halvings++
        }
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(bg)
        val k = size / t.viewport
        val m = Matrix().apply {
            setScale(s, s)
            postTranslate(t.offX * k, t.offY * k)
        }
        c.drawBitmap(img, m, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        if (img !== src) img.recycle()
        return out
    }

    fun toJpeg(b: Bitmap, quality: Int = 90): ByteArray =
        ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, quality, it) }.toByteArray()

    fun decodeThumb(bytes: ByteArray): Bitmap? =
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
}

/** Videodan ya da GIF'ten zamana göre kare veren kaynak. */
interface FrameSource : AutoCloseable {
    val durationMs: Long
    fun frameAt(ms: Long): Bitmap?
}

class VideoSource(ctx: Context, uri: Uri) : FrameSource {
    private val r = MediaMetadataRetriever().apply { setDataSource(ctx, uri) }
    override val durationMs: Long =
        r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L

    override fun frameAt(ms: Long): Bitmap? =
        r.getScaledFrameAtTime(ms * 1000, MediaMetadataRetriever.OPTION_CLOSEST, 720, 720)

    override fun close() { r.release() }
}

@Suppress("DEPRECATION")
class GifSource(ctx: Context, uri: Uri) : FrameSource {
    private val movie: Movie = ctx.contentResolver.openInputStream(uri)!!.use { s ->
        val bytes = s.readBytes()
        Movie.decodeByteArray(bytes, 0, bytes.size) ?: throw IllegalArgumentException("GIF okunamadı")
    }
    override val durationMs: Long = movie.duration().let { if (it <= 0) 1000L else it.toLong() }

    override fun frameAt(ms: Long): Bitmap {
        val b = Bitmap.createBitmap(movie.width().coerceAtLeast(1), movie.height().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        movie.setTime((ms % durationMs).toInt())
        movie.draw(Canvas(b), 0f, 0f)
        return b
    }

    override fun close() {}
}
