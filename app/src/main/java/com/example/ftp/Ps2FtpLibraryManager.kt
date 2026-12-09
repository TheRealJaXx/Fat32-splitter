package com.example.ftp

import android.content.Context
import android.net.Uri
import com.example.engine.Ps2ArtworkManager
import com.example.engine.Ps2ArtworkType
import com.example.engine.Ps2DriveGame
import com.example.engine.Ps2DriveLibrary
import com.example.engine.Ps2GameArtworkSet
import com.example.engine.Ps2GameSource
import com.example.engine.Ps2SmbBuilder
import com.example.engine.Ps2SmbFolder
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

data class FtpLibraryScanResult(
  val effectiveBasePath: String,
  val existingUpperFolderNames: Set<String>,
  val library: Ps2DriveLibrary,
)

object Ps2FtpLibraryManager {

  private const val MAX_ART_CACHE_FILES = 250

  suspend fun listSubdirectories(
    config: FtpConnectionConfig,
    path: String,
  ): List<FtpRemoteEntry> =
    withContext(Dispatchers.IO) {
      FtpDriveClient(config).use { client ->
        client.connect()
        client
          .listDirectory(path)
          .filter { it.isDirectory }
          .sortedBy { it.name.lowercase() }
      }
    }

  suspend fun createOplFolders(
    config: FtpConnectionConfig,
    basePath: String,
    folders: List<Ps2SmbFolder> = Ps2SmbFolder.entries.filter { it.defaultSelected },
  ): List<String> =
    withContext(Dispatchers.IO) {
      FtpDriveClient(config).use { client ->
        client.connect()
        client.ensureDirectory(basePath)
        val existingUpper =
          client.listDirectory(basePath).filter { it.isDirectory }.map { it.name.uppercase() }.toSet()
        val created = mutableListOf<String>()
        for (folder in folders) {
          if (folder.folderName.uppercase() !in existingUpper) {
            client.ensureDirectory(FtpPathUtils.joinPath(basePath, folder.folderName))
            created.add(folder.folderName)
          }
        }
        created
      }
    }

  suspend fun syncAndScanFtpLibrary(
    context: Context,
    config: FtpConnectionConfig,
  ): FtpLibraryScanResult =
    withContext(Dispatchers.IO) {
      FtpDriveClient(config).use { client ->
        client.connect()
        val (basePath, baseEntries) = resolveEffectiveBasePath(client, config.normalizedPath)
        val existingUpperDirs = baseEntries.filter { it.isDirectory }.map { it.name.uppercase() }.toSet()
        val baseFiles = baseEntries.filter { !it.isDirectory }

        val cfgEntry = baseFiles.firstOrNull { it.name.equals(Ps2SmbBuilder.UL_CFG_FILE_NAME, ignoreCase = true) }
        val cfgBytes =
          cfgEntry?.let { entry ->
            client.readFileBytes(FtpPathUtils.joinPath(basePath, entry.name))
          }
        val parsedEntries = Ps2SmbBuilder.parseUlCfgBytes(cfgBytes)
        val sync = Ps2SmbBuilder.reconcileUlCfgEntries(parsedEntries, baseFiles.map { it.name })

        if (sync.updatedUlCfg && cfgEntry != null) {
          val cfgPath = FtpPathUtils.joinPath(basePath, Ps2SmbBuilder.UL_CFG_FILE_NAME)
          if (sync.entries.isEmpty()) {
            runCatching { client.deleteFile(cfgPath) }
          } else {
            client.writeBytes(cfgPath, Ps2SmbBuilder.encodeUlCfgEntries(sync.entries))
          }
        }

        val artDirEntry = baseEntries.firstOrNull { it.isDirectory && it.name.equals(Ps2SmbFolder.ART.folderName, ignoreCase = true) }
        val artMap =
          if (artDirEntry != null) {
            scanAndCacheFtpArtDirectory(
              context = context,
              client = client,
              config = config,
              artDirPath = FtpPathUtils.joinPath(basePath, artDirEntry.name),
            )
          } else {
            emptyMap()
          }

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

        for (folder in listOf(Ps2SmbFolder.DVD, Ps2SmbFolder.CD)) {
          val matchingDir =
            baseEntries.firstOrNull { it.isDirectory && it.name.equals(folder.folderName, ignoreCase = true) }
              ?: continue
          val folderPath = FtpPathUtils.joinPath(basePath, matchingDir.name)
          val isoEntries =
            runCatching { client.listDirectory(folderPath) }
              .getOrDefault(emptyList())
              .filter { !it.isDirectory && it.name.endsWith(".iso", ignoreCase = true) }

          for (iso in isoEntries) {
            val remoteIsoPath = FtpPathUtils.joinPath(folderPath, iso.name)
            val resolvedId =
              Ps2SmbBuilder.deriveGameIdFromFileName(iso.name)
                ?: runCatching {
                  client.peekFilePrefix(remoteIsoPath)?.let { prefix ->
                    FtpIsoMetadataHelper.parseSystemCnfFromPrefixBytes(prefix)
                  }
                }.getOrNull()
                ?: "SLUS_000.00"
            val cleanId = Ps2SmbBuilder.sanitizeGameId(resolvedId)
            val cleanTitle = Ps2SmbBuilder.deriveTitleFromFileName(iso.name)
            val artSet = artMap[cleanId] ?: Ps2GameArtworkSet()
            unifiedGames.add(
              Ps2DriveGame(
                id = "iso:${matchingDir.name}:${iso.name}",
                displayTitle = cleanTitle,
                gameId = cleanId,
                artUri = artSet.frontCoverUri,
                source =
                  Ps2GameSource.DirectIso(
                    folderName = matchingDir.name,
                    fileUri = Uri.parse(config.displayEndpoint(remoteIsoPath)),
                    fileName = iso.name,
                  ),
                artwork = artSet,
              )
            )
          }
        }

        unifiedGames.sortBy { it.displayTitle.lowercase() }

        FtpLibraryScanResult(
          effectiveBasePath = basePath,
          existingUpperFolderNames = existingUpperDirs,
          library =
            Ps2DriveLibrary(
              games = unifiedGames,
              autoSyncedUlCfg = sync.updatedUlCfg && cfgEntry != null,
              removedStaleCount = sync.removedStaleCount,
              updatedPartCountCount = sync.updatedPartCountCount,
            ),
        )
      }
    }

  suspend fun downloadArtworkPackToFtp(
    context: Context,
    config: FtpConnectionConfig,
    basePath: String,
    gameId: String,
    displayTitle: String? = null,
    typesToFetch: List<Ps2ArtworkType> = Ps2ArtworkType.entries,
  ): Ps2GameArtworkSet =
    withContext(Dispatchers.IO) {
      if (!Ps2ArtworkManager.isDownloadableGameId(gameId) || typesToFetch.isEmpty()) {
        return@withContext Ps2GameArtworkSet()
      }

      val downloadedItems =
        coroutineScope {
          typesToFetch
            .map { type ->
              async { Ps2ArtworkManager.fetchArtworkBytes(gameId = gameId, type = type, displayTitle = displayTitle) }
            }
            .awaitAll()
            .filterNotNull()
        }

      if (downloadedItems.isEmpty()) return@withContext Ps2GameArtworkSet()

      val cacheDir = artCacheDir(context, config)
      val artDirPath = FtpPathUtils.joinPath(basePath, Ps2SmbFolder.ART.folderName)
      var savedSet = Ps2GameArtworkSet()

      FtpDriveClient(config).use { client ->
        client.connect()
        client.ensureDirectory(artDirPath)
        for (art in downloadedItems) {
          val fileName = Ps2ArtworkManager.oplArtFileName(gameId = gameId, type = art.type, extension = art.extension)
          val remoteArtPath = FtpPathUtils.joinPath(artDirPath, fileName)
          client.writeBytes(remoteArtPath, art.bytes)

          val localFile = File(cacheDir, fileName)
          runCatching { localFile.writeBytes(art.bytes) }
          if (localFile.exists()) {
            savedSet = savedSet.withUri(art.type, Uri.fromFile(localFile))
          }
        }
      }
      savedSet
    }

  suspend fun deleteGameFromFtp(
    context: Context,
    config: FtpConnectionConfig,
    basePath: String,
    game: Ps2DriveGame,
  ): FtpLibraryScanResult =
    withContext(Dispatchers.IO) {
      FtpDriveClient(config).use { client ->
        client.connect()
        when (val src = game.source) {
          is Ps2GameSource.UlSplit -> {
            val baseFiles = client.listDirectory(basePath).filter { !it.isDirectory }
            for (entry in baseFiles) {
              val parsed = Ps2SmbBuilder.parseUlPartFileName(entry.name) ?: continue
              if (parsed.first.equals(src.entry.crc32Hex, ignoreCase = true) &&
                parsed.second.equals(src.entry.gameId, ignoreCase = true)
              ) {
                runCatching { client.deleteFile(FtpPathUtils.joinPath(basePath, entry.name)) }
              }
            }
          }
          is Ps2GameSource.DirectIso -> {
            val remoteIso = FtpPathUtils.joinPath(FtpPathUtils.joinPath(basePath, src.folderName), src.fileName)
            runCatching { client.deleteFile(remoteIso) }
          }
        }
      }
      syncAndScanFtpLibrary(context, config)
    }

  internal fun resolveEffectiveBasePath(
    client: FtpDriveClient,
    configuredPath: String,
  ): Pair<String, List<FtpRemoteEntry>> {
    val cleanConfigured = FtpPathUtils.normalizePath(configuredPath)
    val entries = client.listDirectory(cleanConfigured)
    val hasDirectOplStructure =
      entries.any { entry ->
        (entry.isDirectory &&
          (entry.name.equals(Ps2SmbFolder.DVD.folderName, ignoreCase = true) ||
            entry.name.equals(Ps2SmbFolder.CD.folderName, ignoreCase = true) ||
            entry.name.equals(Ps2SmbFolder.ART.folderName, ignoreCase = true))) ||
          (!entry.isDirectory && entry.name.equals(Ps2SmbBuilder.UL_CFG_FILE_NAME, ignoreCase = true))
      }
    if (hasDirectOplStructure) {
      return cleanConfigured to entries
    }

    val ps2SmbSub =
      entries.firstOrNull {
        it.isDirectory && it.name.equals(Ps2SmbBuilder.PS2SMB_DIR_NAME, ignoreCase = true)
      }
    if (ps2SmbSub != null) {
      val subPath = FtpPathUtils.joinPath(cleanConfigured, ps2SmbSub.name)
      val subEntries = runCatching { client.listDirectory(subPath) }.getOrNull()
      if (subEntries != null) {
        return subPath to subEntries
      }
    }
    return cleanConfigured to entries
  }

  private fun scanAndCacheFtpArtDirectory(
    context: Context,
    client: FtpDriveClient,
    config: FtpConnectionConfig,
    artDirPath: String,
  ): Map<String, Ps2GameArtworkSet> {
    val artEntries =
      runCatching { client.listDirectory(artDirPath) }
        .getOrDefault(emptyList())
        .filter { !it.isDirectory }
        .take(MAX_ART_CACHE_FILES)

    if (artEntries.isEmpty()) return emptyMap()
    val cacheDir = artCacheDir(context, config)
    val map = linkedMapOf<String, Ps2GameArtworkSet>()

    for (entry in artEntries) {
      val (parsedId, artType) = Ps2ArtworkManager.parseArtFileName(entry.name) ?: continue
      val localFile = File(cacheDir, entry.name)
      val cacheValid =
        localFile.exists() &&
          localFile.length() > 0L &&
          (entry.sizeBytes <= 0L || localFile.length() == entry.sizeBytes)

      if (!cacheValid) {
        val bytes =
          runCatching {
            client.readFileBytes(FtpPathUtils.joinPath(artDirPath, entry.name), maxBytes = 8 * 1024 * 1024)
          }.getOrNull()
        if (bytes != null && Ps2ArtworkManager.detectImageExtension(bytes) != null) {
          runCatching { localFile.writeBytes(bytes) }
        }
      }

      if (localFile.exists() && localFile.length() > 0L) {
        val current = map[parsedId] ?: Ps2GameArtworkSet()
        val existingUri = current.uriFor(artType)
        val preferredExt = artType.defaultExtension
        if (existingUri == null || entry.name.endsWith(".$preferredExt", ignoreCase = true)) {
          map[parsedId] = current.withUri(artType, Uri.fromFile(localFile))
        }
      }
    }
    return map
  }

  private fun artCacheDir(context: Context, config: FtpConnectionConfig): File {
    val dir = File(File(context.cacheDir, "ftp_art_cache"), config.cacheKey)
    if (!dir.exists()) dir.mkdirs()
    return dir
  }
}
