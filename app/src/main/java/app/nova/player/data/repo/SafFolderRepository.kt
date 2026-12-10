package app.nova.player.data.repo

import app.nova.player.data.db.SafFolderDao
import app.nova.player.data.db.SafFolderEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class SafFolder(val treeUri: String, val name: String)

/** The folders the user added through the document picker. */
class SafFolderRepository(
    private val dao: SafFolderDao,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    fun folders(): Flow<List<SafFolder>> = dao.folders().map { rows -> rows.map { SafFolder(it.treeUri, it.name) } }

    suspend fun foldersOnce(): List<SafFolder> = dao.foldersOnce().map { SafFolder(it.treeUri, it.name) }

    suspend fun add(treeUri: String, name: String) = dao.upsert(SafFolderEntity(treeUri, name, clock()))

    suspend fun remove(treeUri: String) = dao.delete(treeUri)
}
