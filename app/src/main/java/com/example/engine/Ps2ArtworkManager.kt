package com.example.engine

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class DownloadedCoverArt(
  val bytes: ByteArray,
  val extension: String,
)

object Ps2ArtworkManager {

  private const val MAX_ART_BYTES = 8 * 1024 * 1024
  private const val COVER_BASE_URL = "https://raw.githubusercontent.com/xlenore/ps2-covers/main/covers/default"
  private val gameIdRegex = Regex("""^([A-Za-z]{4})[_-]?(\d{3})\.?(\d{2})$""")
  private val artCovFileRegex = Regex("""^([A-Za-z]{4})[_-]?(\d{3})\.?(\d{2})_COV\.(jpg|jpeg|png)$""", RegexOption.IGNORE_CASE)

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
   * Builds the Open PS2 Loader cover filename inside `ART/` (e.g., `SLUS_203.12_COV.jpg`).
   */
  fun oplCoverFileName(gameId: String, extension: String = "jpg"): String {
    val cleanId = Ps2SmbBuilder.sanitizeGameId(gameId)
    val cleanExt =
      when (extension.trim('.').lowercase()) {
        "png" -> "png"
        else -> "jpg"
      }
    return "${cleanId}_COV.$cleanExt"
  }

  fun coverUrlCandidates(gameId: String): List<String> {
    val serial = toCoverRepoSerial(gameId) ?: return emptyList()
    return listOf(
      "$COVER_BASE_URL/$serial.jpg",
      "$COVER_BASE_URL/$serial.png",
    )
  }

  fun parseGameIdFromArtFileName(fileName: String): String? {
    val match = artCovFileRegex.matchEntire(fileName.trim()) ?: return null
    return "${match.groupValues[1].uppercase()}_${match.groupValues[2]}.${match.groupValues[3]}"
  }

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
  ): Map<String, Uri> {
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

    val map = linkedMapOf<String, Uri>()
    val files = SafFileHelper.listChildFiles(resolver, treeUri, artDir)
    for ((uri, name) in files) {
      val parsedId = parseGameIdFromArtFileName(name) ?: continue
      // Prefer .jpg if both exist, or first found
      if (!map.containsKey(parsedId) || name.endsWith(".jpg", ignoreCase = true)) {
        map[parsedId] = uri
      }
    }
    return map
  }

  suspend fun fetchCoverImageBytes(gameId: String): DownloadedCoverArt? =
    withContext(Dispatchers.IO) {
      val candidates = coverUrlCandidates(gameId)
      for (urlStr in candidates) {
        val downloaded = fetchUrlBytes(urlStr) ?: continue
        val ext = detectImageExtension(downloaded) ?: continue
        return@withContext DownloadedCoverArt(bytes = downloaded, extension = ext)
      }
      null
    }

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
   * Downloads official OPL box art (`<GAME_ID>_COV.jpg` / `.png`) into the drive's `ART/` folder.
   */
  suspend fun downloadCoverToDrive(
    context: Context,
    treeUri: Uri,
    rootMode: Ps2RootMode,
    gameId: String,
  ): Uri? =
    withContext(Dispatchers.IO) {
      if (!isDownloadableGameId(gameId)) return@withContext null
      val cover = fetchCoverImageBytes(gameId) ?: return@withContext null

      val resolver = context.contentResolver
      val baseDocUri = Ps2SmbBuilder.resolveOrCreateBaseDocUri(resolver, treeUri, rootMode)
      val artDirUri =
        SafFileHelper.ensureSingleDirectory(
          resolver = resolver,
          treeUri = treeUri,
          parentDocUri = baseDocUri,
          folderName = Ps2SmbFolder.ART.folderName,
        )

      val fileName = oplCoverFileName(gameId, cover.extension)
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
        out.write(cover.bytes)
        out.flush()
      }
      outUri
    }
}
