package com.example.engine

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class SafDocumentInfo(
  val uri: Uri,
  val displayName: String,
  val sizeBytes: Long,
)

object SafFileHelper {

  /**
   * Custom unregistered MIME type prevents AOSP FileSystemProvider from appending ".bin"
   * to extensionless OPL ul.* split parts or ul.cfg.
   */
  private const val RAW_BINARY_MIME_TYPE = "application/x-ps2assist-bin"

  fun takePersistablePermission(context: Context, uri: Uri, writeAccess: Boolean) {
    val flags =
      if (writeAccess) {
        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
      } else {
        Intent.FLAG_GRANT_READ_URI_PERMISSION
      }
    runCatching {
      context.contentResolver.takePersistableUriPermission(uri, flags)
    }
  }

  fun resolveTreeDisplayName(context: Context, treeUri: Uri): String {
    val resolver = context.contentResolver
    val treeDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
    if (treeDocId != null) {
      val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
      runCatching {
        resolver.query(
          rootDocUri,
          arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
          null,
          null,
          null,
        )?.use { cursor ->
          if (cursor.moveToFirst()) {
            val idx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            if (idx >= 0) {
              val name = cursor.getString(idx)
              if (!name.isNullOrBlank()) return name
            }
          }
        }
      }
      val fallback = treeDocId.substringAfterLast(':').trim('/')
      if (fallback.isNotBlank()) return fallback
    }
    return treeUri.lastPathSegment?.substringAfterLast(':') ?: "Selected Folder"
  }

  suspend fun probeTreeWriteAccess(context: Context, treeUri: Uri): Result<String> =
    withContext(Dispatchers.IO) {
      runCatching {
        takePersistablePermission(context, treeUri, writeAccess = true)
        val resolver = context.contentResolver
        val treeName = resolveTreeDisplayName(context, treeUri)
        val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)
        val probeName = ".ps2assist_probe_${System.currentTimeMillis()}"
        val createdUri =
          DocumentsContract.createDocument(resolver, rootDocUri, RAW_BINARY_MIME_TYPE, probeName)
            ?: throw IOException("Android denied write access to '$treeName' (mounted read-only).")
        try {
          resolver.openOutputStream(createdUri, "w")?.use { out ->
            out.write(byteArrayOf(0x50, 0x53, 0x32, 0x21))
            out.flush()
          } ?: throw IOException("Could not open write stream on '$treeName'.")
        } finally {
          runCatching { DocumentsContract.deleteDocument(resolver, createdUri) }
        }
        "Read-write verified on '$treeName' — Android can create PS2SMB folders & copy files."
      }
    }

  suspend fun querySingleDocument(context: Context, uri: Uri): SafDocumentInfo? =
    withContext(Dispatchers.IO) {
      val resolver = context.contentResolver
      var name: String? = null
      var size: Long = -1L

      resolver.query(
        uri,
        arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
        null,
        null,
        null,
      )?.use { cursor ->
        if (cursor.moveToFirst()) {
          val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
          val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
          if (nameIdx >= 0) name = cursor.getString(nameIdx)
          if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
        }
      }

      val resolvedName =
        name?.takeIf { it.isNotBlank() }
          ?: uri.lastPathSegment?.substringAfterLast('/')
          ?: "unknown_file"

      if (size < 0L) {
        size =
          runCatching {
            resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: 0L
          }.getOrDefault(0L)
      }

      SafDocumentInfo(
        uri = uri,
        displayName = resolvedName,
        sizeBytes = size.coerceAtLeast(0L),
      )
    }

  fun ensureSingleDirectory(
    resolver: ContentResolver,
    treeUri: Uri,
    parentDocUri: Uri,
    folderName: String,
  ): Uri {
    val existing = findChildByName(resolver, treeUri, parentDocUri, folderName, ignoreCase = true)
    if (existing != null && existing.isDirectory) {
      return existing.uri
    }
    return DocumentsContract.createDocument(
      resolver,
      parentDocUri,
      DocumentsContract.Document.MIME_TYPE_DIR,
      folderName,
    ) ?: throw IOException("Could not create folder: $folderName")
  }

  fun findChildDirectoryUri(
    resolver: ContentResolver,
    treeUri: Uri,
    parentDocUri: Uri,
    folderName: String,
  ): Uri? {
    val child = findChildByName(resolver, treeUri, parentDocUri, folderName, ignoreCase = true)
    return if (child != null && child.isDirectory) child.uri else null
  }

  fun findChildFileUri(
    resolver: ContentResolver,
    treeUri: Uri,
    parentDocUri: Uri,
    fileName: String,
  ): Uri? {
    val child = findChildByName(resolver, treeUri, parentDocUri, fileName, ignoreCase = true)
    return if (child != null && !child.isDirectory) child.uri else null
  }

  fun listChildDirectoryNames(
    resolver: ContentResolver,
    treeUri: Uri,
    parentDocUri: Uri,
  ): Set<String> {
    val parentDocId = DocumentsContract.getDocumentId(parentDocUri)
    val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
    val projection =
      arrayOf(
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE,
      )
    val dirs = linkedSetOf<String>()
    resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
      val nameCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
      val mimeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
      while (cursor.moveToNext()) {
        val mime = if (mimeCol >= 0) cursor.getString(mimeCol) else null
        val name = if (nameCol >= 0) cursor.getString(nameCol) else null
        if (mime == DocumentsContract.Document.MIME_TYPE_DIR && !name.isNullOrBlank()) {
          dirs.add(name)
        }
      }
    }
    return dirs
  }

  fun listChildFiles(
    resolver: ContentResolver,
    treeUri: Uri,
    parentDocUri: Uri,
  ): List<Pair<Uri, String>> {
    val parentDocId = DocumentsContract.getDocumentId(parentDocUri)
    val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
    val projection =
      arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE,
      )
    val files = mutableListOf<Pair<Uri, String>>()
    resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
      val idCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
      val nameCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
      val mimeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
      while (cursor.moveToNext()) {
        val mime = if (mimeCol >= 0) cursor.getString(mimeCol) else null
        val name = if (nameCol >= 0) cursor.getString(nameCol) else null
        val docId = if (idCol >= 0) cursor.getString(idCol) else null
        if (mime != DocumentsContract.Document.MIME_TYPE_DIR && !name.isNullOrBlank() && docId != null) {
          files.add(DocumentsContract.buildDocumentUriUsingTree(treeUri, docId) to name)
        }
      }
    }
    return files
  }

  fun createOrReplaceDocument(
    resolver: ContentResolver,
    treeUri: Uri,
    parentDocUri: Uri,
    fileName: String,
    isSplitPart: Boolean,
    overwriteExisting: Boolean,
    ignoreCase: Boolean = false,
  ): Uri {
    val existing = findChildByName(resolver, treeUri, parentDocUri, fileName, ignoreCase = ignoreCase)
    if (existing != null && !existing.isDirectory) {
      if (overwriteExisting) {
        val deleted = runCatching { DocumentsContract.deleteDocument(resolver, existing.uri) }.getOrDefault(false)
        if (!deleted) {
          return existing.uri
        }
      } else {
        throw IOException("File already exists: $fileName")
      }
    }

    val mimeType =
      if (isSplitPart) {
        RAW_BINARY_MIME_TYPE
      } else {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: RAW_BINARY_MIME_TYPE
      }

    return DocumentsContract.createDocument(resolver, parentDocUri, mimeType, fileName)
      ?: throw IOException("Could not create output file: $fileName")
  }

  private data class ChildInfo(val uri: Uri, val isDirectory: Boolean)

  private fun findChildByName(
    resolver: ContentResolver,
    treeUri: Uri,
    parentDocUri: Uri,
    targetName: String,
    ignoreCase: Boolean = false,
  ): ChildInfo? {
    val parentDocId = DocumentsContract.getDocumentId(parentDocUri)
    val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
    val projection =
      arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE,
      )
    resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
      val idCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
      val nameCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
      val mimeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
      while (cursor.moveToNext()) {
        val name = if (nameCol >= 0) cursor.getString(nameCol) else null
        if (name != null && name.equals(targetName, ignoreCase = ignoreCase)) {
          val docId = cursor.getString(idCol)
          val mime = if (mimeCol >= 0) cursor.getString(mimeCol) else null
          val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
          return ChildInfo(
            uri = docUri,
            isDirectory = mime == DocumentsContract.Document.MIME_TYPE_DIR,
          )
        }
      }
    }
    return null
  }
}
