package com.helldante.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.os.Build
import android.util.LruCache
import android.util.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.min
import android.graphics.Color as AColor

/** Artwork loader: system thumbnails (embedded art or folder art), embedded-tag fallback, bounded memory cache. */
object ArtStore {
    class Art(val bitmap: ImageBitmap?, val color: Int)

    private val cache = object : LruCache<String, Art>(40 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Art): Int =
            (value.bitmap?.let { it.width * it.height * 4 } ?: 64).coerceAtLeast(64)
    }
    private val pool = Executors.newFixedThreadPool(3).asCoroutineDispatcher()

    private fun k(s: Song, px: Int) = "${s.id}@$px"
    fun peek(s: Song?, px: Int): Art? = if (s == null) null else cache.get(k(s, px))

    suspend fun load(ctx: Context, s: Song, px: Int): Art {
        cache.get(k(s, px))?.let { return it }
        return withContext(pool) {
            val art = try { decode(ctx, s, px) } catch (e: Throwable) { Art(null, 0) }
            cache.put(k(s, px), art)
            art
        }
    }

    private fun decode(ctx: Context, s: Song, px: Int): Art {
        var bmp: Bitmap? = null
        if (Build.VERSION.SDK_INT >= 29) {
            try { bmp = ctx.contentResolver.loadThumbnail(s.uri, Size(px, px), null) } catch (_: Exception) {}
        }
        if (bmp == null) bmp = embedded(ctx, s, px)
        if (bmp == null) return Art(null, 0)
        return Art(bmp.asImageBitmap(), dominant(bmp))
    }

    private fun embedded(ctx: Context, s: Song, px: Int): Bitmap? {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(ctx, s.uri)
            val b = r.embeddedPicture ?: return null
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(b, 0, b.size, o)
            var ss = 1
            while (o.outWidth / (ss * 2) >= px) ss *= 2
            return BitmapFactory.decodeByteArray(b, 0, b.size, BitmapFactory.Options().apply { inSampleSize = ss })
        } catch (e: Exception) {
            return null
        } finally {
            try { r.release() } catch (_: Exception) {}
        }
    }

    private fun dominant(b: Bitmap): Int {
        return try {
            val sw = if (b.config == Bitmap.Config.HARDWARE) b.copy(Bitmap.Config.ARGB_8888, false) else b
            val sm = Bitmap.createScaledBitmap(sw, 24, 24, true)
            var r = 0.0; var g = 0.0; var bl = 0.0; var w = 0.0
            for (y in 0 until 24) for (x in 0 until 24) {
                val p = sm.getPixel(x, y)
                val rr = AColor.red(p); val gg = AColor.green(p); val bb = AColor.blue(p)
                val sat = max(rr, max(gg, bb)) - min(rr, min(gg, bb))
                val wt = ((sat + 16) * (sat + 16)).toDouble()
                r += rr * wt; g += gg * wt; bl += bb * wt; w += wt
            }
            if (w == 0.0) 0 else AColor.rgb((r / w).toInt(), (g / w).toInt(), (bl / w).toInt())
        } catch (e: Exception) { 0 }
    }
}
