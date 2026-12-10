package app.nova.player.platform

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import app.nova.player.data.library.MediaStoreSource
import app.nova.player.domain.MediaStoreMapping
import app.nova.player.domain.MediaStoreRow
import app.nova.player.domain.VideoItem
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Lists the videos Android's media library knows about (what the permission allows us to see). */
class MediaStoreScanner(
    context: Context,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : MediaStoreSource {
    private val resolver: ContentResolver = context.applicationContext.contentResolver

    override suspend fun scan(): List<VideoItem> = withContext(io) {
        val collection: Uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }
        val pathColumn = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) MediaStore.Video.Media.RELATIVE_PATH else dataColumn()
        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.TITLE,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.DATE_ADDED,
            MediaStore.Video.Media.WIDTH,
            MediaStore.Video.Media.HEIGHT,
            MediaStore.Video.Media.BUCKET_ID,
            MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
            pathColumn,
        )
        val videos = ArrayList<VideoItem>()
        val cursor = resolver.query(collection, projection, null, null, "${MediaStore.Video.Media.DATE_ADDED} DESC")
            ?: return@withContext videos
        cursor.use { c ->
            val q = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
            while (c.moveToNext()) {
                val row = MediaStoreRow(
                    id = c.long(MediaStore.Video.Media._ID),
                    displayName = c.stringOrNull(MediaStore.Video.Media.DISPLAY_NAME),
                    title = c.stringOrNull(MediaStore.Video.Media.TITLE),
                    durationMs = c.long(MediaStore.Video.Media.DURATION),
                    sizeBytes = c.long(MediaStore.Video.Media.SIZE),
                    dateAddedSec = c.long(MediaStore.Video.Media.DATE_ADDED),
                    width = c.long(MediaStore.Video.Media.WIDTH).toInt(),
                    height = c.long(MediaStore.Video.Media.HEIGHT).toInt(),
                    bucketId = c.longOrNull(MediaStore.Video.Media.BUCKET_ID),
                    bucketName = c.stringOrNull(MediaStore.Video.Media.BUCKET_DISPLAY_NAME),
                    relativePath = if (q) c.stringOrNull(pathColumn) else null,
                    dataPath = if (q) null else c.stringOrNull(pathColumn),
                )
                videos += MediaStoreMapping.toVideo(row) { id -> ContentUris.withAppendedId(collection, id).toString() }
            }
        }
        videos
    }

    @Suppress("DEPRECATION")
    private fun dataColumn(): String = MediaStore.Video.Media.DATA

    private fun Cursor.long(column: String): Long {
        val i = getColumnIndexOrThrow(column)
        return if (isNull(i)) 0L else getLong(i)
    }

    private fun Cursor.longOrNull(column: String): Long? {
        val i = getColumnIndexOrThrow(column)
        return if (isNull(i)) null else getLong(i)
    }

    private fun Cursor.stringOrNull(column: String): String? {
        val i = getColumnIndexOrThrow(column)
        return if (isNull(i)) null else getString(i)
    }
}
