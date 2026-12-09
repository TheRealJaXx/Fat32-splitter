package com.example.engine

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

sealed interface Ps2GameSource {
  data class UlSplit(val entry: UlCfgEntry) : Ps2GameSource

  data class DirectIso(
    val folderName: String,
    val fileUri: Uri,
    val fileName: String,
  ) : Ps2GameSource
}

data class Ps2DriveGame(
  val id: String,
  val displayTitle: String,
  val gameId: String,
  val artUri: Uri? = null,
  val source: Ps2GameSource,
  val artwork: Ps2GameArtworkSet = Ps2GameArtworkSet(frontCoverUri = artUri),
) {
  val effectiveArtwork: Ps2GameArtworkSet
    get() = if (artwork.frontCoverUri == null && artUri != null) artwork.copy(frontCoverUri = artUri) else artwork

  val hasArtwork: Boolean
    get() = effectiveArtwork.frontCoverUri != null

  val hasAnyArtwork: Boolean
    get() = effectiveArtwork.hasAnyArtwork

  val hasMissingAnyArtwork: Boolean
    get() = canDownloadArtwork && effectiveArtwork.missingTypes.isNotEmpty()

  val canDownloadArtwork: Boolean
    get() = Ps2ArtworkManager.isDownloadableGameId(gameId)
}

data class Ps2DriveLibrary(
  val games: List<Ps2DriveGame>,
  val autoSyncedUlCfg: Boolean,
  val removedStaleCount: Int,
  val updatedPartCountCount: Int,
) {
  val missingArtworkCount: Int
    get() = games.count { it.hasMissingAnyArtwork }
}

object Ps2DriveLibraryManager {

  /**
   * Scans the drive for all OPL games (`ul.cfg` + `CD/` + `DVD/`), auto-syncs `ul.cfg`,
   * matches downloaded `ART/` artwork (`_COV`, `_COV2`, `_ICO`, `_SCR`, `_SCR2`), and returns a unified list.
   */
  suspend fun syncAndScanDriveLibrary(
    context: Context,
    treeUri: Uri,
    rootMode: Ps2RootMode,
  ): Ps2DriveLibrary =
    withContext(Dispatchers.IO) {
      val resolver = context.contentResolver
      val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
      val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)
      val baseDocUri =
        when (rootMode) {
          Ps2RootMode.PS2SMB_SUBFOLDER ->
            SafFileHelper.findChildDirectoryUri(resolver, treeUri, rootDocUri, Ps2SmbBuilder.PS2SMB_DIR_NAME)
          Ps2RootMode.DRIVE_ROOT -> rootDocUri
        }

      if (baseDocUri == null) {
        return@withContext Ps2DriveLibrary(
          games = emptyList(),
          autoSyncedUlCfg = false,
          removedStaleCount = 0,
          updatedPartCountCount = 0,
        )
      }

      val childFiles = SafFileHelper.listChildFiles(resolver, treeUri, baseDocUri)
      val cfgUri =
        SafFileHelper.findChildFileUri(resolver, treeUri, baseDocUri, Ps2SmbBuilder.UL_CFG_FILE_NAME)
      val cfgBytes = cfgUri?.let { uri -> resolver.openInputStream(uri)?.use { it.readBytes() } }
      val parsedEntries = Ps2SmbBuilder.parseUlCfgBytes(cfgBytes)
      val sync = Ps2SmbBuilder.reconcileUlCfgEntries(parsedEntries, childFiles.map { it.second })

      if (sync.updatedUlCfg && cfgUri != null) {
        if (sync.entries.isEmpty()) {
          runCatching { DocumentsContract.deleteDocument(resolver, cfgUri) }
        } else {
          val outUri =
            SafFileHelper.createOrReplaceDocument(
              resolver = resolver,
              treeUri = treeUri,
              parentDocUri = baseDocUri,
              fileName = Ps2SmbBuilder.UL_CFG_FILE_NAME,
              isSplitPart = true,
              overwriteExisting = true,
              ignoreCase = true,
            )
          val bytes = Ps2SmbBuilder.encodeUlCfgEntries(sync.entries)
          (resolver.openOutputStream(outUri, "w") ?: resolver.openOutputStream(outUri))?.use { out ->
            out.write(bytes)
            out.flush()
          }
        }
      }

      val artMap = Ps2ArtworkManager.scanArtDirectory(context, treeUri, rootMode)
      val unifiedGames = mutableListOf<Ps2DriveGame>()

      for (entry in sync.entries) {
        val cleanId = Ps2SmbBuilder.sanitizeGameId(entry.gameId)
        val artSet = artMap[cleanId] ?: Ps2GameArtworkSet()
        unifiedGames.add(
          Ps2DriveGame(
            id = "ul:${entry.crc32Hex}:$cleanId",
            displayTitle = entry.gameTitle,
            gameId = cleanId,
            artUri = artSet.frontCoverUri,
            source = Ps2GameSource.UlSplit(entry),
            artwork = artSet,
          )
        )
      }

      val mediaFolders = listOf(Ps2SmbFolder.DVD.folderName, Ps2SmbFolder.CD.folderName)
      for (folderName in mediaFolders) {
        val dirUri = SafFileHelper.findChildDirectoryUri(resolver, treeUri, baseDocUri, folderName) ?: continue
        val isoFiles =
          SafFileHelper.listChildFiles(resolver, treeUri, dirUri)
            .filter { it.second.endsWith(".iso", ignoreCase = true) }
        for ((fileUri, fileName) in isoFiles) {
          val idFromName = Ps2SmbBuilder.deriveGameIdFromFileName(fileName)
          val resolvedId =
            idFromName
              ?: Ps2SmbBuilder.extractGameIdFromIsoQuick(context, fileUri)
              ?: "SLUS_000.00"
          val cleanId = Ps2SmbBuilder.sanitizeGameId(resolvedId)
          val cleanTitle = Ps2SmbBuilder.deriveTitleFromFileName(fileName)
          val artSet = artMap[cleanId] ?: Ps2GameArtworkSet()
          unifiedGames.add(
            Ps2DriveGame(
              id = "iso:$folderName:$fileName",
              displayTitle = cleanTitle,
              gameId = cleanId,
              artUri = artSet.frontCoverUri,
              source =
                Ps2GameSource.DirectIso(
                  folderName = folderName,
                  fileUri = fileUri,
                  fileName = fileName,
                ),
              artwork = artSet,
            )
          )
        }
      }

      unifiedGames.sortBy { it.displayTitle.lowercase() }

      Ps2DriveLibrary(
        games = unifiedGames,
        autoSyncedUlCfg = sync.updatedUlCfg && cfgUri != null,
        removedStaleCount = sync.removedStaleCount,
        updatedPartCountCount = sync.updatedPartCountCount,
      )
    }

  suspend fun deleteGameFromDrive(
    context: Context,
    treeUri: Uri,
    rootMode: Ps2RootMode,
    game: Ps2DriveGame,
  ): Ps2DriveLibrary =
    withContext(Dispatchers.IO) {
      val resolver = context.contentResolver
      when (val src = game.source) {
        is Ps2GameSource.UlSplit -> {
          val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
          val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)
          val baseDocUri =
            when (rootMode) {
              Ps2RootMode.PS2SMB_SUBFOLDER ->
                SafFileHelper.findChildDirectoryUri(resolver, treeUri, rootDocUri, Ps2SmbBuilder.PS2SMB_DIR_NAME)
              Ps2RootMode.DRIVE_ROOT -> rootDocUri
            }
          if (baseDocUri != null) {
            val childFiles = SafFileHelper.listChildFiles(resolver, treeUri, baseDocUri)
            for ((uri, name) in childFiles) {
              val parsed = Ps2SmbBuilder.parseUlPartFileName(name) ?: continue
              if (parsed.first.equals(src.entry.crc32Hex, ignoreCase = true) &&
                parsed.second.equals(src.entry.gameId, ignoreCase = true)
              ) {
                runCatching { DocumentsContract.deleteDocument(resolver, uri) }
              }
            }
          }
        }
        is Ps2GameSource.DirectIso -> {
          runCatching { DocumentsContract.deleteDocument(resolver, src.fileUri) }
        }
      }
      syncAndScanDriveLibrary(context, treeUri, rootMode)
    }
}
