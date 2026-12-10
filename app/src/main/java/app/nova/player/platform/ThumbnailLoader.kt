package app.nova.player.platform

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * Small preview pictures for the lists. Android's own thumbnail where it has one, otherwise a
 * frame read from the file. A video that gives no picture shows the placeholder and is not tried
 * again until the app restarts.
 */
class ThumbnailLoader(context: Context) {
    private val context = context.applicationContext
    private val gate = Semaphore(PARALLEL_LOADS)
    private val failed = HashSet<String>()

    private val cache = object : LruCache<String, Bitmap>(CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun cached(uri: String, widthPx: Int): Bitmap? = cache.get(key(uri, widthPx))

    suspend fun load(uri: String, widthPx: Int, heightPx: Int): Bitmap? {
        val key = key(uri, widthPx)
        cache.get(key)?.let { return it }
        synchronized(failed) { if (key in failed) return null }
        val bitmap = withContext(Dispatchers.IO) { gate.withPermit { create(uri, widthPx, heightPx) } }
        if (bitmap != null) cache.put(key, bitmap) else synchronized(failed) { failed += key }
        return bitmap
    }

    private fun key(uri: String, widthPx: Int) = "$uri@$widthPx"

    private fun create(uriText: String, w: Int, h: Int): Bitmap? {
        val uri = Uri.parse(uriText)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                return context.contentResolver.loadThumbnail(uri, Size(w, h), null)
            } catch (_: Exception) {
            }
        } else if (uri.authority == MediaStore.AUTHORITY) {
            try {
                val id = ContentUris.parseId(uri)
                @Suppress("DEPRECATION")
                val legacy = MediaStore.Video.Thumbnails.getThumbnail(context.contentResolver, id, MediaStore.Video.Thumbnails.MINI_KIND, null)
                if (legacy != null) return legacy
            } catch (_: Exception) {
            }
        }
        return frameFromFile(uri, w, h)
    }

    private fun frameFromFile(uri: Uri, w: Int, h: Int): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val atUs = (durationMs / 10).coerceIn(1_000L, 60_000L) * 1000 // a tenth in, to skip black intros
            val frame = retriever.getFrameAtTime(atUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: return null
            val scale = minOf(w.toFloat() / frame.width, h.toFloat() / frame.height, 1f)
            if (scale < 1f) Bitmap.createScaledBitmap(frame, (frame.width * scale).toInt().coerceAtLeast(1), (frame.height * scale).toInt().coerceAtLeast(1), true) else frame
        } catch (_: Exception) {
            null
        } finally {
            try { retriever.release() } catch (_: Exception) {}
        }
    }

    private companion object {
        const val PARALLEL_LOADS = 3
        const val CACHE_BYTES = 24 * 1024 * 1024
    }
}
