package app.nova.player.data.repo

import app.nova.player.data.db.PlaylistDao
import app.nova.player.data.db.toVideo
import app.nova.player.domain.PlaylistLogic
import app.nova.player.domain.VideoItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

data class PlaylistSummary(val id: Long, val name: String, val itemCount: Int, val coverUri: String?)

/** One position in a playlist; [itemId] identifies the position (the same video cannot repeat). */
data class PlaylistEntry(val itemId: Long, val video: VideoItem)

data class PlaylistDetail(val id: Long, val name: String, val entries: List<PlaylistEntry>) {
    val videos: List<VideoItem> get() = entries.map { it.video }
}

class PlaylistRepository(
    private val dao: PlaylistDao,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    fun playlists(): Flow<List<PlaylistSummary>> = dao.playlists().map { rows ->
        rows.map { PlaylistSummary(it.id, it.name, it.itemCount, it.coverUri) }
    }

    /** Null while the playlist does not exist (for example right after it was deleted). */
    fun playlist(id: Long): Flow<PlaylistDetail?> = combine(dao.playlist(id), dao.items(id)) { playlist, items ->
        playlist?.let { p -> PlaylistDetail(p.id, p.name, items.map { PlaylistEntry(it.id, it.toVideo()) }) }
    }

    suspend fun create(name: String, videos: List<VideoItem> = emptyList()): Long {
        val id = dao.create(name, clock())
        if (videos.isNotEmpty()) dao.addVideos(id, videos)
        return id
    }

    suspend fun rename(id: Long, name: String) {
        val current = dao.playlist(id).first() ?: return
        val others = dao.names().toMutableList().also { it.remove(current.name) }
        dao.rename(id, PlaylistLogic.uniqueName(name, others))
    }

    suspend fun delete(id: Long) = dao.delete(id)

    /** Returns how many videos were really added (videos already in the playlist are skipped). */
    suspend fun add(id: Long, videos: List<VideoItem>): Int = dao.addVideos(id, videos)

    suspend fun removeEntry(itemId: Long) = dao.deleteItem(itemId)

    suspend fun move(id: Long, from: Int, to: Int) = dao.move(id, from, to)

    suspend fun queue(id: Long): List<VideoItem> = dao.itemsOnce(id).map { it.toVideo() }
}
