package com.example.engine

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

enum class Ps2ArtworkType(
  val suffix: String,
  val displayLabel: String,
  val defaultExtension: String,
) {
  FRONT_COVER(suffix = "COV", displayLabel = "Box Art", defaultExtension = "jpg"),
  FULL_COVER(suffix = "COV2", displayLabel = "Full Cover", defaultExtension = "jpg"),
  DISC_ART(suffix = "ICO", displayLabel = "CD / Disc Art", defaultExtension = "png"),
  SCREENSHOT_1(suffix = "SCR", displayLabel = "Screenshot 1", defaultExtension = "jpg"),
  SCREENSHOT_2(suffix = "SCR2", displayLabel = "Screenshot 2", defaultExtension = "jpg"),
}

data class Ps2GameArtworkSet(
  val frontCoverUri: Uri? = null,
  val fullCoverUri: Uri? = null,
  val discArtUri: Uri? = null,
  val screenshot1Uri: Uri? = null,
  val screenshot2Uri: Uri? = null,
) {
  fun uriFor(type: Ps2ArtworkType): Uri? =
    when (type) {
      Ps2ArtworkType.FRONT_COVER -> frontCoverUri
      Ps2ArtworkType.FULL_COVER -> fullCoverUri
      Ps2ArtworkType.DISC_ART -> discArtUri
      Ps2ArtworkType.SCREENSHOT_1 -> screenshot1Uri
      Ps2ArtworkType.SCREENSHOT_2 -> screenshot2Uri
    }

  fun withUri(type: Ps2ArtworkType, uri: Uri?): Ps2GameArtworkSet =
    when (type) {
      Ps2ArtworkType.FRONT_COVER -> copy(frontCoverUri = uri)
      Ps2ArtworkType.FULL_COVER -> copy(fullCoverUri = uri)
      Ps2ArtworkType.DISC_ART -> copy(discArtUri = uri)
      Ps2ArtworkType.SCREENSHOT_1 -> copy(screenshot1Uri = uri)
      Ps2ArtworkType.SCREENSHOT_2 -> copy(screenshot2Uri = uri)
    }

  fun mergeMissingWith(other: Ps2GameArtworkSet): Ps2GameArtworkSet =
    Ps2GameArtworkSet(
      frontCoverUri = frontCoverUri ?: other.frontCoverUri,
      fullCoverUri = fullCoverUri ?: other.fullCoverUri,
      discArtUri = discArtUri ?: other.discArtUri,
      screenshot1Uri = screenshot1Uri ?: other.screenshot1Uri,
      screenshot2Uri = screenshot2Uri ?: other.screenshot2Uri,
    )

  val downloadedCount: Int
    get() = Ps2ArtworkType.entries.count { uriFor(it) != null }

  val totalSlots: Int
    get() = Ps2ArtworkType.entries.size

  val hasAnyArtwork: Boolean
    get() = downloadedCount > 0

  val missingTypes: List<Ps2ArtworkType>
    get() = Ps2ArtworkType.entries.filter { uriFor(it) == null }
}

data class DownloadedCoverArt(
  val type: Ps2ArtworkType,
  val bytes: ByteArray,
  val extension: String,
)

object Ps2ArtworkManager {

  private const val MAX_ART_BYTES = 8 * 1024 * 1024
  private const val XLENORE_BASE_URL = "https://raw.githubusercontent.com/xlenore/ps2-covers/main/covers"
  private const val LUDEN_OPL_ART_BASE_URL =
    "https://raw.githubusercontent.com/Luden02/psx-ps2-opl-art-database/main/PS2"
  private const val HOWLING_OPL_ART_BASE_URL =
    "https://raw.githubusercontent.com/HowlingWolfHWC/PS2-Art-and-Info-for-OPL-and-XEBPlus/main/ART"
  private const val LIBRETRO_PS2_BASE_URL =
    "https://raw.githubusercontent.com/libretro-thumbnails/Sony_-_PlayStation_2/master"

  private val gameIdRegex = Regex("""^([A-Za-z]{4})[_-]?(\d{3})\.?(\d{2})$""")
  private val artFileRegex =
    Regex("""^([A-Za-z]{4})[_-]?(\d{3})\.?(\d{2})_(COV2|COV|ICO|SCR2|SCR)\.(jpg|jpeg|png)$""", RegexOption.IGNORE_CASE)

  fun isDownloadableGameId(gameId: String): Boolean {
    val clean = Ps2SmbBuilder.sanitizeGameId(gameId)
    val match = gameIdRegex.matchEntire(clean) ?: return false
    val numberPart = match.groupValues[2] + match.groupValues[3]
    return numberPart != "00000"
  }

  /**
   * Converts OPL Game ID (`SLUS_203.12`) into cover repository serial (`SLUS-20312`).
   */
  fun toCoverRepoSerial(gameId: String): String? {
    val clean = Ps2SmbBuilder.sanitizeGameId(gameId)
    val match = gameIdRegex.matchEntire(clean) ?: return null
    val prefix = match.groupValues[1].uppercase()
    val digits = match.groupValues[2] + match.groupValues[3]
    if (digits == "00000") return null
    return "$prefix-$digits"
  }

  /**
   * Builds the Open PS2 Loader artwork filename inside `ART/` (e.g., `SLUS_203.12_COV.jpg`,
   * `SLUS_203.12_COV2.jpg`, `SLUS_203.12_ICO.png`, `SLUS_203.12_SCR.jpg`, `SLUS_203.12_SCR2.jpg`).
   */
  fun oplArtFileName(
    gameId: String,
    type: Ps2ArtworkType = Ps2ArtworkType.FRONT_COVER,
    extension: String = type.defaultExtension,
  ): String {
    val cleanId = Ps2SmbBuilder.sanitizeGameId(gameId)
    val cleanExt =
      when (extension.trim('.').lowercase()) {
        "png" -> "png"
        else -> "jpg"
      }
    return "${cleanId}_${type.suffix}.$cleanExt"
  }

  fun oplCoverFileName(gameId: String, extension: String = "jpg"): String =
    oplArtFileName(gameId = gameId, type = Ps2ArtworkType.FRONT_COVER, extension = extension)

  fun artUrlCandidates(
    gameId: String,
    type: Ps2ArtworkType,
    displayTitle: String? = null,
  ): List<String> {
    val serial = toCoverRepoSerial(gameId) ?: return emptyList()
    val oplId = Ps2SmbBuilder.sanitizeGameId(gameId)
    return when (type) {
      Ps2ArtworkType.FRONT_COVER ->
        listOf(
          "$XLENORE_BASE_URL/default/$serial.jpg",
          "$XLENORE_BASE_URL/default/$serial.png",
          "$LUDEN_OPL_ART_BASE_URL/${oplId}_COV.jpg",
          "$LUDEN_OPL_ART_BASE_URL/${oplId}_COV.png",
          "$LUDEN_OPL_ART_BASE_URL/${serial}_COV.jpg",
          "$HOWLING_OPL_ART_BASE_URL/${oplId}_COV.jpg",
        )

      Ps2ArtworkType.FULL_COVER ->
        listOf(
          "$LUDEN_OPL_ART_BASE_URL/${oplId}_COV2.jpg",
          "$LUDEN_OPL_ART_BASE_URL/${oplId}_COV2.png",
          "$LUDEN_OPL_ART_BASE_URL/${serial}_COV2.jpg",
          "$HOWLING_OPL_ART_BASE_URL/${oplId}_COV2.jpg",
          "$XLENORE_BASE_URL/3d/$serial.png",
        )

      Ps2ArtworkType.DISC_ART ->
        listOf(
          "$LUDEN_OPL_ART_BASE_URL/${oplId}_ICO.png",
          "$LUDEN_OPL_ART_BASE_URL/${oplId}_ICO.jpg",
          "$LUDEN_OPL_ART_BASE_URL/${serial}_ICO.png",
          "$HOWLING_OPL_ART_BASE_URL/${oplId}_ICO.png",
        )

      Ps2ArtworkType.SCREENSHOT_1 ->
        buildList {
          add("$LUDEN_OPL_ART_BASE_URL/${oplId}_SCR.jpg")
          add("$LUDEN_OPL_ART_BASE_URL/${oplId}_SCR.png")
          add("$LUDEN_OPL_ART_BASE_URL/${serial}_SCR.jpg")
          add("$HOWLING_OPL_ART_BASE_URL/${oplId}_SCR.jpg")
          addAll(libretroScreenshotCandidates(displayTitle, folder = "Named_Snaps"))
        }

      Ps2ArtworkType.SCREENSHOT_2 ->
        buildList {
          add("$LUDEN_OPL_ART_BASE_URL/${oplId}_SCR2.jpg")
          add("$LUDEN_OPL_ART_BASE_URL/${oplId}_SCR2.png")
          add("$LUDEN_OPL_ART_BASE_URL/${serial}_SCR2.jpg")
          add("$HOWLING_OPL_ART_BASE_URL/${oplId}_SCR2.jpg")
          addAll(libretroScreenshotCandidates(displayTitle, folder = "Named_Titles"))
        }
    }
  }

  private fun libretroScreenshotCandidates(displayTitle: String?, folder: String): List<String> {
    val cleanTitle =
      displayTitle
        ?.trim()
        ?.takeIf { it.isNotBlank() }
        ?.replace(Regex("""[&*/:<>?\\|]"""), "_")
        ?: return emptyList()
    val encodedTitle = URLEncoder.encode(cleanTitle, "UTF-8").replace("+", "%20")
    return listOf("USA", "Europe", "Japan").map { region ->
      "$LIBRETRO_PS2_BASE_URL/$folder/$encodedTitle%20($region).png"
    }
  }

  fun coverUrlCandidates(gameId: String): List<String> =
    artUrlCandidates(gameId, Ps2ArtworkType.FRONT_COVER)

  fun parseArtFileName(fileName: String): Pair<String, Ps2ArtworkType>? {
    val match = artFileRegex.matchEntire(fileName.trim()) ?: return null
    val normalizedId = "${match.groupValues[1].uppercase()}_${match.groupValues[2]}.${match.groupValues[3]}"
    val suffix = match.groupValues[4].uppercase()
    val type = Ps2ArtworkType.entries.firstOrNull { it.suffix == suffix } ?: return null
    return normalizedId to type
  }

  fun parseGameIdFromArtFileName(fileName: String): String? =
    parseArtFileName(fileName)?.first

  fun detectImageExtension(bytes: ByteArray): String? {
    if (bytes.size >= 3 &&
      bytes[0] == 0xFF.toByte() &&
      bytes[1] == 0xD8.toByte() &&
      bytes[2] == 0xFF.toByte()
    ) {
      return "jpg"
    }
    if (bytes.size >= 8 &&
      bytes[0] == 0x89.toByte() &&
      bytes[1] == 0x50.toByte() &&
      bytes[2] == 0x4E.toByte() &&
      bytes[3] == 0x47.toByte()
    ) {
      return "png"
    }
    return null
  }

  fun scanArtDirectory(
    context: Context,
    treeUri: Uri,
    rootMode: Ps2RootMode,
  ): Map<String, Ps2GameArtworkSet> {
    val resolver = context.contentResolver
    val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
    val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)
    val baseDocUri =
      when (rootMode) {
        Ps2RootMode.PS2SMB_SUBFOLDER ->
          SafFileHelper.findChildDirectoryUri(resolver, treeUri, rootDocUri, Ps2SmbBuilder.PS2SMB_DIR_NAME)
        Ps2RootMode.DRIVE_ROOT -> rootDocUri
      } ?: return emptyMap()

    val artDir =
      SafFileHelper.findChildDirectoryUri(resolver, treeUri, baseDocUri, Ps2SmbFolder.ART.folderName)
        ?: return emptyMap()

    val map = linkedMapOf<String, Ps2GameArtworkSet>()
    val files = SafFileHelper.listChildFiles(resolver, treeUri, artDir)
    for ((uri, name) in files) {
      val (parsedId, artType) = parseArtFileName(name) ?: continue
      val current = map[parsedId] ?: Ps2GameArtworkSet()
      val existingUri = current.uriFor(artType)
      val preferredExt = artType.defaultExtension
      if (existingUri == null || name.endsWith(".$preferredExt", ignoreCase = true)) {
        map[parsedId] = current.withUri(artType, uri)
      }
    }
    return map
  }

  suspend fun fetchArtworkBytes(
    gameId: String,
    type: Ps2ArtworkType,
    displayTitle: String? = null,
  ): DownloadedCoverArt? =
    withContext(Dispatchers.IO) {
      val candidates = artUrlCandidates(gameId, type, displayTitle)
      for (urlStr in candidates) {
        val downloaded = fetchUrlBytes(urlStr) ?: continue
        val ext = detectImageExtension(downloaded) ?: continue
        return@withContext DownloadedCoverArt(type = type, bytes = downloaded, extension = ext)
      }
      null
    }

  suspend fun fetchCoverImageBytes(gameId: String): DownloadedCoverArt? =
    fetchArtworkBytes(gameId, Ps2ArtworkType.FRONT_COVER)

  private fun fetchUrlBytes(urlStr: String): ByteArray? {
    var conn: HttpURLConnection? = null
    return try {
      val url = URL(urlStr)
      conn =
        (url.openConnection() as? HttpURLConnection)?.apply {
          connectTimeout = 10_000
          readTimeout = 15_000
          instanceFollowRedirects = true
          requestMethod = "GET"
          setRequestProperty("User-Agent", "Open2Loader-Android/1.0")
        } ?: return null

      if (conn.responseCode !in 200..299) {
        return null
      }

      conn.inputStream.use { input ->
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16_384)
        var total = 0
        while (true) {
          val read = input.read(buf)
          if (read <= 0) break
          total += read
          if (total > MAX_ART_BYTES) return null
          out.write(buf, 0, read)
        }
        out.toByteArray()
      }
    } catch (_: Throwable) {
      null
    } finally {
      conn?.disconnect()
    }
  }

  /**
   * Downloads missing OPL artwork files (`_COV`, `_COV2`, `_ICO`, `_SCR`, `_SCR2`) into `ART/`.
   */
  suspend fun downloadArtworkPackToDrive(
    context: Context,
    treeUri: Uri,
    rootMode: Ps2RootMode,
    gameId: String,
    displayTitle: String? = null,
    typesToFetch: List<Ps2ArtworkType> = Ps2ArtworkType.entries,
  ): Ps2GameArtworkSet =
    withContext(Dispatchers.IO) {
      if (!isDownloadableGameId(gameId) || typesToFetch.isEmpty()) {
        return@withContext Ps2GameArtworkSet()
      }

      val downloadedItems =
        coroutineScope {
          typesToFetch
            .map { type ->
              async { fetchArtworkBytes(gameId = gameId, type = type, displayTitle = displayTitle) }
            }
            .awaitAll()
            .filterNotNull()
        }

      if (downloadedItems.isEmpty()) {
        return@withContext Ps2GameArtworkSet()
      }

      val resolver = context.contentResolver
      val baseDocUri = Ps2SmbBuilder.resolveOrCreateBaseDocUri(resolver, treeUri, rootMode)
      val artDirUri =
        SafFileHelper.ensureSingleDirectory(
          resolver = resolver,
          treeUri = treeUri,
          parentDocUri = baseDocUri,
          folderName = Ps2SmbFolder.ART.folderName,
        )

      var savedSet = Ps2GameArtworkSet()
      for (art in downloadedItems) {
        val fileName = oplArtFileName(gameId = gameId, type = art.type, extension = art.extension)
        val outUri =
          SafFileHelper.createOrReplaceDocument(
            resolver = resolver,
            treeUri = treeUri,
            parentDocUri = artDirUri,
            fileName = fileName,
            isSplitPart = false,
            overwriteExisting = true,
            ignoreCase = true,
          )
        (resolver.openOutputStream(outUri, "w")
          ?: resolver.openOutputStream(outUri)
          ?: throw IOException("Cannot write $fileName in ART/")).use { out ->
          out.write(art.bytes)
          out.flush()
        }
        savedSet = savedSet.withUri(art.type, outUri)
      }
      savedSet
    }

  /**
   * Downloads official OPL box art (`<GAME_ID>_COV.jpg` / `.png`) into the drive's `ART/` folder.
   */
  suspend fun downloadCoverToDrive(
    context: Context,
    treeUri: Uri,
    rootMode: Ps2RootMode,
    gameId: String,
  ): Uri? =
    downloadArtworkPackToDrive(
      context = context,
      treeUri = treeUri,
      rootMode = rootMode,
      gameId = gameId,
      typesToFetch = listOf(Ps2ArtworkType.FRONT_COVER),
    ).frontCoverUri
}
