package app.nova.player.platform

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract

object SafFolderNames {
    /** The folder's own name ("Movies"); falls back to the last part of its id. */
    fun displayName(resolver: ContentResolver, treeUri: Uri): String {
        val docId = DocumentsContract.getTreeDocumentId(treeUri)
        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
        try {
            resolver.query(docUri, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0)?.takeIf { it.isNotBlank() }?.let { return it }
            }
        } catch (_: Exception) {
        }
        return docId.substringAfterLast(':').substringAfterLast('/').ifBlank { "Folder" }
    }
}
