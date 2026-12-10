package app.nova.player.domain

/** Small builder so tests only spell out what they care about. */
fun video(
    title: String,
    folder: String = "Movies",
    dateAdded: Long = 0,
    durationMs: Long = 0,
    size: Long = 0,
    width: Int = 0,
    height: Int = 0,
    uri: String = "content://media/$folder/$title",
) = VideoItem(
    id = "id:$folder/$title",
    uri = uri,
    title = title,
    fileName = "$title.mkv",
    durationMs = durationMs,
    sizeBytes = size,
    dateAddedSec = dateAdded,
    width = width,
    height = height,
    folderKey = "key:$folder",
    folderName = folder,
    folderPath = "/storage/emulated/0/$folder",
)
