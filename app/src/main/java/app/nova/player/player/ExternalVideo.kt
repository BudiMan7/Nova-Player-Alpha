package app.nova.player.player

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import app.nova.player.domain.VideoItem
import app.nova.player.domain.VideoSource

/** Builds the playable item for a video another app opened with "Open with NOVA". */
object ExternalVideo {
    fun fromUri(resolver: ContentResolver, uri: Uri): VideoItem {
        val name = displayName(resolver, uri) ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Video"
        return VideoItem(
            id = "ext:$uri",
            uri = uri.toString(),
            title = name.substringBeforeLast('.', name),
            fileName = name,
            folderKey = "ext",
            folderName = "Opened from another app",
            source = VideoSource.EXTERNAL,
        )
    }

    private fun displayName(resolver: ContentResolver, uri: Uri): String? {
        if (uri.scheme != ContentResolver.SCHEME_CONTENT) return null
        return try {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0)?.takeIf { it.isNotBlank() } else null
            }
        } catch (e: Exception) {
            null
        }
    }
}
