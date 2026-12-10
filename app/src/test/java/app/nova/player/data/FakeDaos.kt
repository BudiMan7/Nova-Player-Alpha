package app.nova.player.data

import app.nova.player.data.db.HistoryDao
import app.nova.player.data.db.HistoryEntity
import app.nova.player.data.db.PlaylistDao
import app.nova.player.data.db.PlaylistEntity
import app.nova.player.data.db.PlaylistItemEntity
import app.nova.player.data.db.PlaylistRow
import app.nova.player.data.db.ProgressRow
import app.nova.player.data.db.SafFolderDao
import app.nova.player.data.db.SafFolderEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

class FakeHistoryDao : HistoryDao {
    val rows = MutableStateFlow<Map<String, HistoryEntity>>(emptyMap())
    override fun recent(limit: Int): Flow<List<HistoryEntity>> = rows.map { it.values.sortedByDescending { e -> e.lastPlayedAt }.take(limit) }
    override fun progress(): Flow<List<ProgressRow>> = rows.map { it.values.map { e -> ProgressRow(e.videoId, e.positionMs, e.durationMs) } }
    override suspend fun find(videoId: String) = rows.value[videoId]
    override suspend fun upsert(entity: HistoryEntity) { rows.value = rows.value + (entity.videoId to entity) }
    override suspend fun delete(videoId: String) { rows.value = rows.value - videoId }
    override suspend fun clear() { rows.value = emptyMap() }
}

class FakeSafFolderDao : SafFolderDao {
    val rows = MutableStateFlow<List<SafFolderEntity>>(emptyList())
    override fun folders(): Flow<List<SafFolderEntity>> = rows.map { it.sortedBy { e -> e.addedAt } }
    override suspend fun foldersOnce() = rows.value.sortedBy { it.addedAt }
    override suspend fun upsert(entity: SafFolderEntity) { rows.value = rows.value.filter { it.treeUri != entity.treeUri } + entity }
    override suspend fun delete(treeUri: String) { rows.value = rows.value.filter { it.treeUri != treeUri } }
}

/** In-memory playlists with the same ordering and cascade rules as the SQL. */
class FakePlaylistDao : PlaylistDao() {
    val playlistRows = MutableStateFlow<List<PlaylistEntity>>(emptyList())
    val itemRows = MutableStateFlow<List<PlaylistItemEntity>>(emptyList())
    private var nextPlaylistId = 1L
    private var nextItemId = 1L

    private fun ordered(playlistId: Long) = itemRows.value.filter { it.playlistId == playlistId }.sortedWith(compareBy({ it.sortOrder }, { it.id }))

    override fun playlists(): Flow<List<PlaylistRow>> = combine(playlistRows, itemRows) { ps, _ ->
        ps.sortedWith(compareByDescending<PlaylistEntity> { it.createdAt }.thenByDescending { it.id })
            .map { p -> PlaylistRow(p.id, p.name, p.createdAt, ordered(p.id).size, ordered(p.id).firstOrNull()?.uri) }
    }
    override fun playlist(id: Long): Flow<PlaylistEntity?> = playlistRows.map { ps -> ps.firstOrNull { it.id == id } }
    override fun items(playlistId: Long): Flow<List<PlaylistItemEntity>> = itemRows.map { ordered(playlistId) }
    override suspend fun itemsOnce(playlistId: Long) = ordered(playlistId)
    override suspend fun names() = playlistRows.value.map { it.name }
    override suspend fun insert(playlist: PlaylistEntity): Long {
        val id = nextPlaylistId++
        playlistRows.value = playlistRows.value + playlist.copy(id = id)
        return id
    }
    override suspend fun insertItems(items: List<PlaylistItemEntity>) {
        itemRows.value = itemRows.value + items.map { it.copy(id = nextItemId++) }
    }
    override suspend fun rename(id: Long, name: String) { playlistRows.value = playlistRows.value.map { if (it.id == id) it.copy(name = name) else it } }
    override suspend fun delete(id: Long) {
        playlistRows.value = playlistRows.value.filter { it.id != id }
        itemRows.value = itemRows.value.filter { it.playlistId != id } // ON DELETE CASCADE
    }
    override suspend fun deleteItem(itemId: Long) { itemRows.value = itemRows.value.filter { it.id != itemId } }
    override suspend fun setOrder(itemId: Long, sortOrder: Int) { itemRows.value = itemRows.value.map { if (it.id == itemId) it.copy(sortOrder = sortOrder) else it } }
    override suspend fun maxOrder(playlistId: Long) = itemRows.value.filter { it.playlistId == playlistId }.maxOfOrNull { it.sortOrder } ?: -1
}
