package app.nova.player.domain

enum class VideoSource { MEDIASTORE, SAF, EXTERNAL }

/**
 * One playable video. [uri] is exactly what is handed to libmpv; [id] is a stable key inside the
 * app (for lists and thumbnails). [durationMs] / [width] / [height] are 0 when unknown (files found
 * through the document picker are not probed during scanning).
 */
data class VideoItem(
    val id: String,
    val uri: String,
    val title: String,
    val fileName: String,
    val durationMs: Long = 0,
    val sizeBytes: Long = 0,
    val dateAddedSec: Long = 0,
    val width: Int = 0,
    val height: Int = 0,
    val folderKey: String,
    val folderName: String,
    val folderPath: String? = null,
    val source: VideoSource = VideoSource.MEDIASTORE,
) {
    /** "4K", "1080p", ... or null if the size is unknown. */
    val resolutionLabel: String? get() = ResolutionLabel.of(width, height)
}

data class FolderItem(
    val key: String,
    val name: String,
    val path: String?,
    val videoCount: Int,
    val totalSizeBytes: Long,
    val latestDateAddedSec: Long,
    /** Uri of a video to use as the folder's cover thumbnail. */
    val coverUri: String?,
)

object ResolutionLabel {
    /** Classifies by the longer side so letterboxed (1920x800) and portrait videos land correctly. */
    fun of(width: Int, height: Int): String? {
        val side = maxOf(width, height)
        return when {
            side <= 0 -> null
            side >= 7600 -> "8K"
            side >= 3700 -> "4K"
            side >= 2500 -> "1440p"
            side >= 1850 -> "1080p"
            side >= 1250 -> "720p"
            side >= 850 -> "480p"
            else -> "SD"
        }
    }
}
