package app.nova.player.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import app.nova.player.domain.PlaylistLogic
import app.nova.player.domain.VideoItem
import kotlinx.coroutines.flow.Flow

// One @Query string per function, on one line or with plain "+" joins: tools/verify_room_sql.py
// runs every query against a real SQLite database.

@Dao
interface HistoryDao {
    @Query("SELECT * FROM history ORDER BY lastPlayedAt DESC LIMIT :limit")
    fun recent(limit: Int): Flow<List<HistoryEntity>>

    @Query("SELECT videoId, positionMs, durationMs FROM history")
    fun progress(): Flow<List<ProgressRow>>

    @Query("SELECT * FROM history WHERE videoId = :videoId")
    suspend fun find(videoId: String): HistoryEntity?

    @Upsert
    suspend fun upsert(entity: HistoryEntity)

    @Query("DELETE FROM history WHERE videoId = :videoId")
    suspend fun delete(videoId: String)

    @Query("DELETE FROM history")
    suspend fun clear()
}

@Dao
abstract class PlaylistDao {
    @Query("SELECT p.id AS id, p.name AS name, p.createdAt AS createdAt, (SELECT COUNT(*) FROM playlist_items i WHERE i.playlistId = p.id) AS itemCount, (SELECT c.uri FROM playlist_items c WHERE c.playlistId = p.id ORDER BY c.sortOrder, c.id LIMIT 1) AS coverUri FROM playlists p ORDER BY p.createdAt DESC, p.id DESC")
    abstract fun playlists(): Flow<List<PlaylistRow>>

    @Query("SELECT * FROM playlists WHERE id = :id")
    abstract fun playlist(id: Long): Flow<PlaylistEntity?>

    @Query("SELECT * FROM playlist_items WHERE playlistId = :playlistId ORDER BY sortOrder, id")
    abstract fun items(playlistId: Long): Flow<List<PlaylistItemEntity>>

    @Query("SELECT * FROM playlist_items WHERE playlistId = :playlistId ORDER BY sortOrder, id")
    abstract suspend fun itemsOnce(playlistId: Long): List<PlaylistItemEntity>

    @Query("SELECT name FROM playlists")
    abstract suspend fun names(): List<String>

    @Insert
    abstract suspend fun insert(playlist: PlaylistEntity): Long

    @Insert
    abstract suspend fun insertItems(items: List<PlaylistItemEntity>)

    @Query("UPDATE playlists SET name = :name WHERE id = :id")
    abstract suspend fun rename(id: Long, name: String)

    @Query("DELETE FROM playlists WHERE id = :id")
    abstract suspend fun delete(id: Long)

    @Query("DELETE FROM playlist_items WHERE id = :itemId")
    abstract suspend fun deleteItem(itemId: Long)

    @Query("UPDATE playlist_items SET sortOrder = :sortOrder WHERE id = :itemId")
    abstract suspend fun setOrder(itemId: Long, sortOrder: Int)

    @Query("SELECT COALESCE(MAX(sortOrder), -1) FROM playlist_items WHERE playlistId = :playlistId")
    abstract suspend fun maxOrder(playlistId: Long): Int

    /** Appends the videos that are not in the playlist yet. Returns how many were added. */
    @Transaction
    open suspend fun addVideos(playlistId: Long, videos: List<VideoItem>): Int {
        val existing = itemsOnce(playlistId).map { it.videoId }.toSet()
        val fresh = PlaylistLogic.newVideos(existing, videos)
        if (fresh.isEmpty()) return 0
        val start = maxOrder(playlistId) + 1
        insertItems(fresh.mapIndexed { i, v -> v.toPlaylistItem(playlistId, start + i) })
        return fresh.size
    }

    /** Creates a playlist with a name that is not used yet and returns its id. */
    @Transaction
    open suspend fun create(requestedName: String, createdAt: Long): Long =
        insert(PlaylistEntity(0, PlaylistLogic.uniqueName(requestedName, names()), createdAt))

    /** Moves one entry to a new index; every entry gets a fresh sortOrder so ties cannot occur. */
    @Transaction
    open suspend fun move(playlistId: Long, from: Int, to: Int) {
        val current = itemsOnce(playlistId)
        val reordered = PlaylistLogic.move(current, from, to)
        if (reordered === current) return
        reordered.forEachIndexed { index, item -> if (item.sortOrder != index) setOrder(item.id, index) }
    }
}

@Dao
interface SafFolderDao {
    @Query("SELECT * FROM saf_folders ORDER BY addedAt")
    fun folders(): Flow<List<SafFolderEntity>>

    @Query("SELECT * FROM saf_folders ORDER BY addedAt")
    suspend fun foldersOnce(): List<SafFolderEntity>

    @Upsert
    suspend fun upsert(entity: SafFolderEntity)

    @Query("DELETE FROM saf_folders WHERE treeUri = :treeUri")
    suspend fun delete(treeUri: String)
}
