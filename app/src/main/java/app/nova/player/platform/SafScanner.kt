package app.nova.player.platform

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import app.nova.player.data.library.SafSource
import app.nova.player.data.repo.SafFolder
import app.nova.player.domain.DocEntry
import app.nova.player.domain.DocumentSource
import app.nova.player.domain.SafScan
import app.nova.player.domain.SafWalker
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** [DocumentSource] over Android's DocumentsContract for one granted folder tree. */
class SafDocumentSource(private val resolver: ContentResolver, private val treeUri: Uri) : DocumentSource {
    override fun children(parentDocumentId: String): List<DocEntry> {
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocumentId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
        val result = ArrayList<DocEntry>()
        // One unreadable subfolder must not abort the whole scan.
        try {
            resolver.query(uri, projection, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    result += DocEntry(
                        documentId = c.getString(0),
                        name = c.getString(1) ?: continue,
                        mimeType = c.getString(2),
                        sizeBytes = if (c.isNull(3)) 0L else c.getLong(3),
                        lastModifiedMs = if (c.isNull(4)) 0L else c.getLong(4),
                    )
                }
            }
        } catch (_: Exception) {
        }
        return result
    }

    override fun uriOf(documentId: String): String = DocumentsContract.buildDocumentUriUsingTree(treeUri, documentId).toString()
}

class AndroidSafScanner(
    context: Context,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : SafSource {
    private val resolver: ContentResolver = context.applicationContext.contentResolver

    override suspend fun scan(folder: SafFolder): SafScan = withContext(io) {
        val tree = Uri.parse(folder.treeUri)
        val granted = resolver.persistedUriPermissions.any { it.uri == tree && it.isReadPermission }
        if (!granted) throw SecurityException("permission for ${folder.treeUri} was revoked")
        val rootId = DocumentsContract.getTreeDocumentId(tree)
        SafWalker.scan(SafDocumentSource(resolver, tree), folder.treeUri, rootId, folder.name)
    }
}
