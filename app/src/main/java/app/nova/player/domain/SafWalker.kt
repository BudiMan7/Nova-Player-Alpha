package app.nova.player.domain

data class DocEntry(
    val documentId: String,
    val name: String,
    val mimeType: String?,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
) {
    val isDirectory: Boolean get() = mimeType == DIRECTORY_MIME

    companion object {
        const val DIRECTORY_MIME = "vnd.android.document/directory"
    }
}

/** A folder tree the user granted through the document picker. */
interface DocumentSource {
    fun children(parentDocumentId: String): List<DocEntry>
    fun uriOf(documentId: String): String
}

data class SafScan(val videos: List<VideoItem>, val truncated: Boolean)

/** Lists the videos below one granted folder. Bounded, so a huge or looping tree cannot hang the scan. */
object SafWalker {
    const val MAX_DEPTH = 12
    const val MAX_VIDEOS = 20_000

    fun scan(source: DocumentSource, treeKey: String, rootDocumentId: String, rootName: String): SafScan {
        val videos = ArrayList<VideoItem>()
        val visited = HashSet<String>()
        var truncated = false

        fun walk(dirId: String, dirName: String, path: String, depth: Int) {
            if (!visited.add(dirId)) return
            val entries = source.children(dirId)
            for (entry in entries) {
                if (videos.size >= MAX_VIDEOS) { truncated = true; return }
                if (entry.isDirectory) {
                    if (depth >= MAX_DEPTH) { truncated = true; continue }
                    walk(entry.documentId, entry.name, "$path/${entry.name}", depth + 1)
                } else if (VideoFiles.isVideo(entry.mimeType, entry.name)) {
                    videos += VideoItem(
                        id = "saf:${entry.documentId}",
                        uri = source.uriOf(entry.documentId),
                        title = VideoFiles.titleOf(entry.name),
                        fileName = entry.name,
                        sizeBytes = entry.sizeBytes.coerceAtLeast(0),
                        dateAddedSec = (entry.lastModifiedMs / 1000).coerceAtLeast(0),
                        folderKey = "saf:$treeKey|$dirId",
                        folderName = dirName,
                        folderPath = path,
                        source = VideoSource.SAF,
                    )
                }
            }
        }
        walk(rootDocumentId, rootName, rootName, 0)
        return SafScan(videos, truncated)
    }
}
