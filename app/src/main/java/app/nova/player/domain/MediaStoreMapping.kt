package app.nova.player.domain

/** The columns read from MediaStore for one video, copied out of the cursor. */
data class MediaStoreRow(
    val id: Long,
    val displayName: String?,
    val title: String?,
    val durationMs: Long,
    val sizeBytes: Long,
    val dateAddedSec: Long,
    val width: Int,
    val height: Int,
    val bucketId: Long?,
    val bucketName: String?,
    /** Android 10+: "Movies/Trips/" relative to the volume root. */
    val relativePath: String?,
    /** Older Android: the full file path (deprecated, but the only folder source there). */
    val dataPath: String?,
)

object MediaStoreMapping {
    private const val VOLUME_ROOT = "/storage/emulated/0/"

    fun toVideo(row: MediaStoreRow, uriOf: (Long) -> String): VideoItem {
        val fileName = row.displayName?.takeIf { it.isNotBlank() } ?: row.title?.takeIf { it.isNotBlank() } ?: "Video ${row.id}"
        val folderPath = folderPathOf(row)
        val folderName = row.bucketName?.takeIf { it.isNotBlank() }
            ?: folderPath?.trimEnd('/')?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            ?: "Unknown"
        val folderKey = row.bucketId?.let { "ms:$it" } ?: "path:${folderPath ?: folderName}"
        return VideoItem(
            id = "ms:${row.id}",
            uri = uriOf(row.id),
            title = VideoFiles.titleOf(fileName),
            fileName = fileName,
            durationMs = row.durationMs.coerceAtLeast(0),
            sizeBytes = row.sizeBytes.coerceAtLeast(0),
            dateAddedSec = row.dateAddedSec.coerceAtLeast(0),
            width = row.width.coerceAtLeast(0),
            height = row.height.coerceAtLeast(0),
            folderKey = folderKey,
            folderName = folderName,
            folderPath = folderPath,
            source = VideoSource.MEDIASTORE,
        )
    }

    private fun folderPathOf(row: MediaStoreRow): String? {
        row.relativePath?.takeIf { it.isNotBlank() }?.let { return VOLUME_ROOT + it.trim('/') }
        row.dataPath?.takeIf { it.contains('/') }?.let { return it.substringBeforeLast('/') }
        return null
    }
}
