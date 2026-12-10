package app.nova.player.domain

/**
 * Decides which files the library lists. This is only a filter for the scan: whether libmpv can
 * actually play a given file is decided by FFmpeg at play time (and shown as an error if not).
 */
object VideoFiles {
    private val EXTENSIONS = setOf(
        "mp4", "m4v", "mkv", "webm", "avi", "mov", "3gp", "3g2", "ts", "m2ts", "mts", "flv", "wmv", "asf",
        "mpg", "mpeg", "vob", "ogv", "divx", "rmvb", "rm",
    )

    fun extensionOf(fileName: String): String = fileName.substringAfterLast('.', "").lowercase()

    /** A video MIME type, or (when the provider gives none or a generic one) a known video extension. */
    fun isVideo(mimeType: String?, fileName: String): Boolean {
        if (mimeType != null && mimeType.startsWith("video/")) return true
        val generic = mimeType == null || mimeType == "application/octet-stream"
        return generic && extensionOf(fileName) in EXTENSIONS
    }

    fun titleOf(fileName: String): String = fileName.substringBeforeLast('.', fileName).ifBlank { fileName }
}
