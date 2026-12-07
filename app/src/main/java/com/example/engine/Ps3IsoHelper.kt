package com.example.engine

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Helper for standard PS3 CFW / HEN (webMAN MOD, multiMAN, irisMAN) ISO naming and /PS3ISO routing.
 */
object Ps3IsoHelper {

  private val ps3TitleIdRegex =
    Regex("""\b([BN][CLPEHJK][AEUJKMSBT][A-Z])[-_]?(\d{5})\b""", RegexOption.IGNORE_CASE)
  private val fat32IllegalChars = Regex("""[<>:"/\\|?*]""")

  fun extractTitleIdFromFileName(fileName: String): String? {
    val match = ps3TitleIdRegex.find(fileName) ?: return null
    return "${match.groupValues[1].uppercase()}${match.groupValues[2]}"
  }

  fun parsePs3DiscSfbTitleId(bytes: ByteArray): String? {
    val ascii = String(bytes, Charsets.US_ASCII)
    val match = ps3TitleIdRegex.find(ascii) ?: return null
    return "${match.groupValues[1].uppercase()}${match.groupValues[2]}"
  }

  /**
   * Formats a PS3 .iso filename using the standard webMAN / multiMAN convention:
   * `<Game Title> [<TITLE_ID>].iso` when a PS3 Title ID is known, and strips FAT32-illegal
   * characters cleanly while keeping non-PS3 files untouched except FAT32 char cleanup.
   */
  fun formatPs3IsoFileName(
    originalName: String,
    detectedTitleId: String?,
  ): String {
    if (!originalName.endsWith(".iso", ignoreCase = true)) {
      return sanitizeFat32FileName(originalName)
    }
    val ext = originalName.substringAfterLast('.', "iso")
    val base = originalName.substringBeforeLast('.')
    val resolvedId = detectedTitleId ?: extractTitleIdFromFileName(originalName)
    if (resolvedId == null) {
      val cleanBase = sanitizeFat32FileName(base).trimEnd('.', ' ').ifBlank { "PS3_GAME" }
      return "$cleanBase.$ext"
    }

    val normalizedId = resolvedId.uppercase()
    var strippedTitle =
      base
        .replace(Regex("""\[?\b${Regex.escape(normalizedId)}\b\]?""", RegexOption.IGNORE_CASE), "")
        .replace(
          Regex(
            """\[?\b${Regex.escape(normalizedId.take(4))}[-_]${Regex.escape(normalizedId.drop(4))}\b\]?""",
            RegexOption.IGNORE_CASE,
          ),
          "",
        )
    strippedTitle =
      fat32IllegalChars
        .replace(strippedTitle, " ")
        .replace('_', ' ')
        .trim(' ', '-', '.', '_')
        .replace(Regex("""\s+"""), " ")

    return if (strippedTitle.isBlank()) {
      "$normalizedId.$ext"
    } else {
      "$strippedTitle [$normalizedId].$ext"
    }
  }

  fun sanitizeFat32FileName(name: String): String {
    val cleaned =
      fat32IllegalChars
        .replace(name, " ")
        .replace(Regex("""\s+"""), " ")
        .trim()
        .trimEnd('.', ' ')
    return cleaned.ifBlank { "output_file" }
  }

  fun resolveOutputRelativePath(
    displayName: String,
    relativePath: String,
    detectedTitleId: String?,
    usePs3IsoConvention: Boolean,
    destinationFolderName: String?,
  ): String {
    val isNested = relativePath.contains('/')
    if (isNested) {
      val segments = relativePath.split('/').filter { it.isNotBlank() }
      return segments.joinToString("/") { sanitizeFat32FileName(it) }
    }
    if (!usePs3IsoConvention) {
      return sanitizeFat32FileName(displayName)
    }
    if (displayName.endsWith(".iso", ignoreCase = true)) {
      val formattedName = formatPs3IsoFileName(displayName, detectedTitleId)
      return if (destinationFolderName.equals("PS3ISO", ignoreCase = true)) {
        formattedName
      } else {
        "PS3ISO/$formattedName"
      }
    }
    return sanitizeFat32FileName(displayName)
  }

  /**
   * Best-effort ISO9660 inspection for PS3_DISC.SFB in root directory to read the 9-char TITLE_ID
   * (e.g. BLUS30443). Safely returns null for non-PS3 ISOs or unreadable streams.
   */
  suspend fun detectPs3TitleId(
    context: Context,
    uri: Uri,
    fileName: String,
  ): String? =
    withContext(Dispatchers.IO) {
      if (!fileName.endsWith(".iso", ignoreCase = true)) return@withContext null
      extractTitleIdFromFileName(fileName)?.let { return@withContext it }

      runCatching {
        context.contentResolver.openInputStream(uri)?.use { stream ->
          val pvdOffset = 16L * 2048L
          if (!skipExact(stream, pvdOffset)) return@use null
          val pvd = readExact(stream, 2048) ?: return@use null
          if (pvd[0] != 0x01.toByte() ||
            pvd[1] != 'C'.code.toByte() ||
            pvd[2] != 'D'.code.toByte() ||
            pvd[3] != '0'.code.toByte() ||
            pvd[4] != '0'.code.toByte() ||
            pvd[5] != '1'.code.toByte()
          ) {
            return@use null
          }
          val rootExtentLba = readUInt32Le(pvd, 158)
          val rootDataLen = readUInt32Le(pvd, 166).coerceIn(0L, 65_536L).toInt()
          val currentPos = pvdOffset + 2048L
          val rootOffset = rootExtentLba * 2048L
          if (rootOffset < currentPos || rootDataLen <= 0 || !skipExact(stream, rootOffset - currentPos)) {
            return@use null
          }
          val rootBytes = readExact(stream, rootDataLen) ?: return@use null
          val sfbLoc = findIsoFileEntry(rootBytes, "PS3_DISC.SFB") ?: return@use null
          val sfbOffset = sfbLoc.first * 2048L
          val sfbLen = sfbLoc.second.coerceIn(1, 4096)
          val afterRootPos = rootOffset + rootDataLen
          val sfbBytes =
            if (sfbOffset >= afterRootPos) {
              if (skipExact(stream, sfbOffset - afterRootPos)) readExact(stream, sfbLen) else null
            } else {
              context.contentResolver.openInputStream(uri)?.use { fresh ->
                if (skipExact(fresh, sfbOffset)) readExact(fresh, sfbLen) else null
              }
            }
          sfbBytes?.let(::parsePs3DiscSfbTitleId)
        }
      }.getOrNull()
    }

  private fun findIsoFileEntry(rootBytes: ByteArray, targetName: String): Pair<Long, Int>? {
    var pos = 0
    while (pos < rootBytes.size) {
      val recLen = rootBytes[pos].toInt() and 0xFF
      if (recLen == 0) {
        val nextSector = ((pos / 2048) + 1) * 2048
        if (nextSector >= rootBytes.size) break
        pos = nextSector
        continue
      }
      if (pos + recLen > rootBytes.size || recLen < 34) break
      val flags = rootBytes[pos + 25].toInt() and 0xFF
      val nameLen = rootBytes[pos + 32].toInt() and 0xFF
      if ((flags and 0x02) == 0 && nameLen > 0 && pos + 33 + nameLen <= rootBytes.size) {
        val rawName = String(rootBytes, pos + 33, nameLen, Charsets.US_ASCII)
        val cleanName = rawName.substringBefore(';')
        if (cleanName.equals(targetName, ignoreCase = true)) {
          val lba = readUInt32Le(rootBytes, pos + 2)
          val size = readUInt32Le(rootBytes, pos + 10).toInt()
          return lba to size
        }
      }
      pos += recLen
    }
    return null
  }

  private fun readUInt32Le(buf: ByteArray, offset: Int): Long {
    return (buf[offset].toLong() and 0xFFL) or
      ((buf[offset + 1].toLong() and 0xFFL) shl 8) or
      ((buf[offset + 2].toLong() and 0xFFL) shl 16) or
      ((buf[offset + 3].toLong() and 0xFFL) shl 24)
  }

  private fun skipExact(stream: java.io.InputStream, bytesToSkip: Long): Boolean {
    var remaining = bytesToSkip
    val discard = ByteArray(8192)
    while (remaining > 0L) {
      val skipped = stream.skip(remaining)
      if (skipped > 0L) {
        remaining -= skipped
      } else {
        val read = stream.read(discard, 0, minOf(remaining, discard.size.toLong()).toInt())
        if (read <= 0) return false
        remaining -= read
      }
    }
    return true
  }

  private fun readExact(stream: java.io.InputStream, length: Int): ByteArray? {
    val buf = ByteArray(length)
    var offset = 0
    while (offset < length) {
      val read = stream.read(buf, offset, length - offset)
      if (read <= 0) break
      offset += read
    }
    return if (offset == length) buf else if (offset > 0) buf.copyOf(offset) else null
  }
}
