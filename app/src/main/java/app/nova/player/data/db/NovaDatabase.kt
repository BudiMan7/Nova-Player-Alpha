package app.nova.player.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * Version 1. Before the schema is ever changed in a released build, add a Migration; the app
 * deliberately has no destructive fallback, because silently losing the history and playlists is
 * worse than a build that refuses to start.
 */
@Database(
    entities = [HistoryEntity::class, PlaylistEntity::class, PlaylistItemEntity::class, SafFolderEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class NovaDatabase : RoomDatabase() {
    abstract fun history(): HistoryDao
    abstract fun playlists(): PlaylistDao
    abstract fun safFolders(): SafFolderDao

    companion object {
        fun create(context: Context): NovaDatabase =
            Room.databaseBuilder(context.applicationContext, NovaDatabase::class.java, "nova.db").build()
    }
}
