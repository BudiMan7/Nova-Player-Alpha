package app.nova.player.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

// Keep this file simple (one flat data class per table, no @ColumnInfo): tools/verify_room_sql.py
// reads it to build the SQLite schema and runs every DAO query against it.

/** One row per video that was ever played: where it stopped, and enough to show it again. */
@Entity(tableName = "history", indices = [Index("lastPlayedAt")])
data class HistoryEntity(
    @PrimaryKey val videoId: String,
    val uri: String,
    val title: String,
    val fileName: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val dateAddedSec: Long,
    val width: Int,
    val height: Int,
    val folderKey: String,
    val folderName: String,
    val folderPath: String?,
    val source: String,
    val positionMs: Long,
    val lastPlayedAt: Long,
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long,
    val name: String,
    val createdAt: Long,
)

/** A video inside a playlist. The video's data is copied, so the entry survives a rescan. */
@Entity(
    tableName = "playlist_items",
    foreignKeys = [ForeignKey(entity = PlaylistEntity::class, parentColumns = ["id"], childColumns = ["playlistId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("playlistId")],
)
data class PlaylistItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long,
    val playlistId: Long,
    val sortOrder: Int,
    val videoId: String,
    val uri: String,
    val title: String,
    val fileName: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val dateAddedSec: Long,
    val width: Int,
    val height: Int,
    val folderKey: String,
    val folderName: String,
    val folderPath: String?,
    val source: String,
)

/** A folder the user granted through the document picker (a persisted tree uri). */
@Entity(tableName = "saf_folders")
data class SafFolderEntity(
    @PrimaryKey val treeUri: String,
    val name: String,
    val addedAt: Long,
)

/** Query results that are not whole tables. */
data class ProgressRow(val videoId: String, val positionMs: Long, val durationMs: Long)

data class PlaylistRow(val id: Long, val name: String, val createdAt: Long, val itemCount: Int, val coverUri: String?)
