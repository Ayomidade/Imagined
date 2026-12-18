package com.ayomidade.journal.android.backup

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import java.io.InputStream
import java.io.OutputStream

data class StoredDocument(
    val uri: Uri,
    val displayName: String,
    val mimeType: String?,
    val lastModified: Long,
    val sizeBytes: Long,
)

/**
 * Abstraction over Android Storage Access Framework (DocumentsContract + ContentResolver)
 * so destination rotation, overwrite recovery, read-back verification, and cancellation can be
 * tested without adding androidx.documentfile or external providers.
 */
interface BackupDestinationStorage {
    fun hasPersistedReadWritePermission(uri: Uri): Boolean
    fun takePersistablePermission(uri: Uri): Boolean
    fun releasePersistablePermission(uri: Uri)
    fun resolveDisplayLabel(uri: Uri, type: BackupDestinationType): String?
    fun listFolderChildren(treeUri: Uri): List<StoredDocument>
    fun createFolderFile(treeUri: Uri, mimeType: String, displayName: String): Uri?
    fun openOutputStream(uri: Uri, mode: String): OutputStream?
    fun openInputStream(uri: Uri): InputStream?
    fun deleteDocument(uri: Uri): Boolean
}

class SafBackupDestinationStorage(context: Context) : BackupDestinationStorage {
    private val resolver: ContentResolver = context.applicationContext.contentResolver

    override fun hasPersistedReadWritePermission(uri: Uri): Boolean {
        val target = uri.toString()
        return resolver.persistedUriPermissions.any { perm ->
            perm.uri.toString() == target && perm.isWritePermission
        }
    }

    override fun takePersistablePermission(uri: Uri): Boolean {
        val readWrite = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        return try {
            resolver.takePersistableUriPermission(uri, readWrite)
            true
        } catch (_: SecurityException) {
            // Some providers grant write-only persistable permissions; still check after attempting write-only.
            try {
                resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                true
            } catch (_: SecurityException) {
                hasPersistedReadWritePermission(uri)
            }
        }
    }

    override fun releasePersistablePermission(uri: Uri) {
        val readWrite = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { resolver.releasePersistableUriPermission(uri, readWrite) }
    }

    override fun resolveDisplayLabel(uri: Uri, type: BackupDestinationType): String? {
        return when (type) {
            BackupDestinationType.LOCAL_FOLDER -> {
                val treeDocId = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull()
                if (treeDocId != null) {
                    val docUri = DocumentsContract.buildDocumentUriUsingTree(uri, treeDocId)
                    queryDisplayName(docUri)?.takeIf { it.isNotBlank() }
                        ?: treeDocId.substringAfter(':').substringAfterLast('/').takeIf { it.isNotBlank() }
                } else {
                    queryDisplayName(uri)
                }
            }
            BackupDestinationType.CLOUD_FILE -> {
                queryDisplayName(uri)?.takeIf { it.isNotBlank() }
                    ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            }
        }
    }

    override fun listFolderChildren(treeUri: Uri): List<StoredDocument> {
        val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            DocumentsContract.Document.COLUMN_SIZE,
        )
        val results = mutableListOf<StoredDocument>()
        resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
            val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
            while (cursor.moveToNext()) {
                if (idIdx < 0 || nameIdx < 0) continue
                val docId = cursor.getString(idIdx) ?: continue
                val name = cursor.getString(nameIdx) ?: continue
                val mime = if (mimeIdx >= 0 && !cursor.isNull(mimeIdx)) cursor.getString(mimeIdx) else null
                val modified = if (modIdx >= 0 && !cursor.isNull(modIdx)) cursor.getLong(modIdx) else 0L
                val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else 0L
                results.add(
                    StoredDocument(
                        uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId),
                        displayName = name,
                        mimeType = mime,
                        lastModified = modified,
                        sizeBytes = size,
                    ),
                )
            }
        }
        return results
    }

    override fun createFolderFile(treeUri: Uri, mimeType: String, displayName: String): Uri? {
        val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
        return DocumentsContract.createDocument(resolver, parentDocUri, mimeType, displayName)
    }

    override fun openOutputStream(uri: Uri, mode: String): OutputStream? =
        resolver.openOutputStream(uri, mode)

    override fun openInputStream(uri: Uri): InputStream? =
        resolver.openInputStream(uri)

    override fun deleteDocument(uri: Uri): Boolean =
        runCatching { DocumentsContract.deleteDocument(resolver, uri) }.getOrDefault(false)

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
    }
}
