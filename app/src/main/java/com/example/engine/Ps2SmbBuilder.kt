package com.example.engine

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.example.model.ChunkSizePreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class Ps2RootMode(
  val id: String,
  val title: String,
  val subtitle: String,
) {
  PS2SMB_SUBFOLDER(
    id = "ps2smb",
    title = "PS2SMB/ Folder",
    subtitle = "Creates <Drive>/PS2SMB/DVD, CD, ART... (standard OPL SMB & backup tree)",
  ),
  DRIVE_ROOT(
    id = "root",
    title = "Drive Root (/)",
    subtitle = "Creates DVD, CD, ART... directly at drive root for PS2 USB FAT32 mode",
  ),
}

enum class Ps2SmbFolder(
  val folderName: String,
  val roleBadge: String,
  val description: String,
  val defaultSelected: Boolean,
) {
  DVD(
    folderName = "DVD",
    roleBadge = "PS2 DVD ISOs",
    description = "PS2 DVD game images (.iso) over 700 MiB up to the 4 GiB - 1 B FAT32 ceiling.",
    defaultSelected = true,
  ),
  CD(
    folderName = "CD",
    roleBadge = "PS2 CD Images",
    description = "Blue-disc PS2 CD images (<= 700 MiB .iso / .bin).",
    defaultSelected = true,
  ),
  ART(
    folderName = "ART",
    roleBadge = "Covers & Icons",
    description = "OPL box art, disc icons, backgrounds & screenshots.",
    defaultSelected = true,
  ),
  CFG(
    folderName = "CFG",
    roleBadge = "Game Configs",
    description = "Per-game OPL compatibility mode & GSM display configs.",
    defaultSelected = true,
  ),
  CHT(
    folderName = "CHT",
    roleBadge = "Cheat Files",
    description = "PS2RD cheat files named <GAME_ID>.cht.",
    defaultSelected = true,
  ),
  THM(
    folderName = "THM",
    roleBadge = "OPL Themes",
    description = "Custom OPL skin & UI theme folders (thm_*).",
    defaultSelected = true,
  ),
  VMC(
    folderName = "VMC",
    roleBadge = "Virtual MC",
    description = "Virtual Memory Card .bin images for OPL saves.",
    defaultSelected = true,
  ),
  APPS(
    folderName = "APPS",
    roleBadge = "ELF Homebrew",
    description = "PS2 homebrew .elf tools (uLaunchELF / OPL apps) & conf_apps.cfg.",
    defaultSelected = true,
  ),
  LNG(
    folderName = "LNG",
    roleBadge = "Languages",
    description = "Optional OPL UI translation .lng & font files.",
    defaultSelected = false,
  ),
  POPS(
    folderName = "POPS",
    roleBadge = "PS1 POPStarter",
    description = "Optional PS1 .VCD images and POPS_IOX.PAK.",
    defaultSelected = false,
  ),
}

data class Ps2TreeInspection(
  val treeDisplayName: String,
  val resolvedTargetLabel: String,
  val hasPs2SmbFolder: Boolean,
  val existingUpperNames: Set<String>,
)

data class Ps2BuildSummary(
  val treeDisplayName: String,
  val targetPathLabel: String,
  val createdFolders: List<String>,
  val existingFolders: List<String>,
  val createdPs2SmbRoot: Boolean,
)

data class Ps2FileClassification(
  val fileName: String,
  val sizeBytes: Long,
  val targetFolder: Ps2SmbFolder?,
  val fitsFat32SingleFile: Boolean,
  val note: String,
)

data class Ps2IsoMetadata(
  val gameId: String,
  val gameTitle: String,
  val detectedFromSystemCnf: Boolean,
  val volumeId: String?,
  val suggestedMediaTypeByte: Int,
)

data class UlCfgEntry(
  val gameTitle: String,
  val gameId: String,
  val crc32Hex: String,
  val partCount: Int,
  val mediaTypeByte: Int,
)

data class UlCfgSyncResult(
  val entries: List<UlCfgEntry>,
  val updatedUlCfg: Boolean,
  val removedStaleCount: Int,
  val updatedPartCountCount: Int,
)

data class Ps2DriveLibrary(
  val ulEntries: List<UlCfgEntry>,
  val dvdIsos: List<String>,
  val cdIsos: List<String>,
  val autoSyncedUlCfg: Boolean,
  val removedStaleCount: Int,
  val updatedPartCountCount: Int,
)

object Ps2SmbBuilder {

  const val PS2SMB_DIR_NAME = "PS2SMB"
  const val PS2_CD_MAX_BYTES = 734_003_200L // 700 MiB threshold between CD and DVD ISOs
  const val FAT32_MAX_FILE_BYTES = ChunkSizePreset.FAT32_MAX_BYTES
  const val PS2_UL_CHUNK_BYTES = 1_073_741_824L // 1 GiB (Open PS2 Loader ul.* split chunk size)
  const val PS2_MEDIA_CD = 0x12
  const val PS2_MEDIA_DVD = 0x14
  const val UL_CFG_FILE_NAME = "ul.cfg"
  const val UL_CFG_RECORD_SIZE = 64

  private val oplCrcTable = IntArray(256).also { tab ->
    for (table in 0 until 256) {
      var crc = table shl 24
      for (bit in 0 until 8) {
        crc = if (crc < 0) crc shl 1 else (crc shl 1) xor 0x04C11DB7
      }
      tab[255 - table] = crc
    }
  }

  private val systemCnfBootRegex =
    Regex("""BOOT2\s*=\s*cdrom0:[\\/]*([A-Za-z]{4})[_-]?(\d{3})\.?(\d{2})""", RegexOption.IGNORE_CASE)
  private val filenameIdPrefixRegex =
    Regex("""^([A-Za-z]{4})[_-]?(\d{3})\.?(\d{2})[\s._-]*(.*)$""", RegexOption.IGNORE_CASE)

  /**
   * Sanitizes a PS2 game title to printable ASCII <= 31 characters so it always includes a null
   * terminator inside the 32-byte ul.cfg name field and matches USBA_crc32.
   */
  fun sanitizeGameTitle(raw: String): String {
    val ascii =
      buildString(raw.length) {
        for (ch in raw) {
          val code = ch.code
          if (code in 0x20..0x7E) append(ch)
        }
      }.trim().replace(Regex("""\s+"""), " ")
    return ascii.ifBlank { "PS2_Game" }.take(31)
  }

  /**
   * Normalizes a PS2 Game ID into standard OPL format (e.g., SLUS_203.12), capped at 11 ASCII chars
   * so "ul.<GAME_ID>" fits cleanly inside the 15-byte ul.cfg image field with null termination.
   */
  fun sanitizeGameId(raw: String): String {
    val trimmed = raw.trim().uppercase()
    val match = Regex("""([A-Z]{4})[_-]?(\d{3})\.?(\d{2})""").find(trimmed)
    if (match != null) {
      val (prefix, p1, p2) = match.destructured
      return "${prefix}_${p1}.${p2}"
    }
    val cleaned =
      buildString(trimmed.length) {
        for (ch in trimmed) {
          if (ch in 'A'..'Z' || ch in '0'..'9' || ch == '_' || ch == '.' || ch == '-') {
            append(ch)
          }
        }
      }.take(11)
    return cleaned.ifBlank { "SLUS_000.00" }
  }

  /**
   * Exact Open PS2 Loader iso2opl.c USBA_crc32 (MSB-first polynomial 0x04C11DB7 including trailing NUL).
   */
  fun computeUsbaCrc32(gameTitle: String): String {
    val clean = sanitizeGameTitle(gameTitle)
    val bytes = clean.toByteArray(Charsets.US_ASCII)
    var crc = 0
    for (i in 0..bytes.size) {
      val b = if (i < bytes.size) bytes[i].toInt() and 0xFF else 0
      val idx = b xor ((crc ushr 24) and 0xFF)
      crc = oplCrcTable[idx] xor (crc shl 8)
    }
    return String.format("%08X", crc)
  }

  /**
   * Builds the standard OPL / USBUtil split part filename: ul.<CRC32>.<GAME_ID>.<XX>
   */
  fun ulPartFileName(gameTitle: String, gameId: String, partIndex: Int): String {
    val cleanTitle = sanitizeGameTitle(gameTitle)
    val cleanId = sanitizeGameId(gameId)
    val crcHex = computeUsbaCrc32(cleanTitle)
    return "ul.$crcHex.$cleanId.${String.format("%02d", partIndex.coerceAtLeast(0))}"
  }

  private val fat32IllegalFilenameChars = Regex("""[<>:"/\\|?*]""")

  /**
   * Builds the standard Open PS2 Loader direct-copy filename for CD/ and DVD/ folders on FAT32:
   * `<GAME_ID>.<Sanitized Title>.iso` (e.g. `SCUS_974.81.God of War II.iso`).
   */
  fun oplIsoFileName(
    gameId: String,
    gameTitle: String,
    extension: String = "iso",
  ): String {
    val cleanId = sanitizeGameId(gameId)
    val rawTitle =
      fat32IllegalFilenameChars
        .replace(sanitizeGameTitle(gameTitle), " ")
        .trim()
        .replace(Regex("""\s+"""), " ")
    val strippedDuplicateId =
      if (rawTitle.startsWith(cleanId, ignoreCase = true)) {
        rawTitle.substring(cleanId.length).trimStart('.', '_', '-', ' ')
      } else {
        rawTitle
      }
    val safeTitle = strippedDuplicateId.trimEnd('.', ' ').ifBlank { "PS2_Game" }.take(31)
    val safeExt = extension.trim('.').lowercase().replace(fat32IllegalFilenameChars, "").ifBlank { "iso" }
    return "$cleanId.$safeTitle.$safeExt"
  }

  /**
   * Builds one 64-byte Open PS2 Loader ul.cfg entry:
   * - 0x00..0x1F (32B): Game display title (ASCII, null-padded)
   * - 0x20..0x2E (15B): "ul." + Game ID (ASCII, null-padded)
   * - 0x2F       (1B): Part count (1..255)
   * - 0x30       (1B): Media type (0x12 = CD, 0x14 = DVD)
   * - 0x31..0x3F (15B): Reserved zeros
   */
  fun buildUlCfgRecord(
    gameTitle: String,
    gameId: String,
    partCount: Int,
    mediaTypeByte: Int,
  ): ByteArray {
    val record = ByteArray(UL_CFG_RECORD_SIZE)
    val titleBytes = sanitizeGameTitle(gameTitle).toByteArray(Charsets.US_ASCII)
    titleBytes.copyInto(record, destinationOffset = 0, startIndex = 0, endIndex = minOf(titleBytes.size, 31))

    val imageField = "ul.${sanitizeGameId(gameId)}".toByteArray(Charsets.US_ASCII)
    imageField.copyInto(record, destinationOffset = 0x20, startIndex = 0, endIndex = minOf(imageField.size, 14))

    record[0x2F] = partCount.coerceIn(1, 255).toByte()
    record[0x30] = (if (mediaTypeByte == PS2_MEDIA_CD) PS2_MEDIA_CD else PS2_MEDIA_DVD).toByte()
    return record
  }

  /**
   * Merges a 64-byte ul.cfg record into an existing ul.cfg buffer, replacing any matching Game ID
   * entry in place or appending a new entry.
   */
  fun upsertUlCfgBytes(existing: ByteArray?, newRecord: ByteArray): ByteArray {
    require(newRecord.size == UL_CFG_RECORD_SIZE) { "ul.cfg record must be exactly 64 bytes" }
    if (existing == null || existing.isEmpty()) {
      return newRecord.copyOf()
    }
    val fullRecordCount = existing.size / UL_CFG_RECORD_SIZE
    val newImageId = extractUlImageField(newRecord, 0)
    val out = ByteArray(fullRecordCount * UL_CFG_RECORD_SIZE)
    existing.copyInto(out, destinationOffset = 0, startIndex = 0, endIndex = fullRecordCount * UL_CFG_RECORD_SIZE)

    for (i in 0 until fullRecordCount) {
      val offset = i * UL_CFG_RECORD_SIZE
      if (extractUlImageField(out, offset) == newImageId) {
        newRecord.copyInto(out, destinationOffset = offset)
        return out
      }
    }

    return out + newRecord
  }

  private fun extractUlImageField(buffer: ByteArray, recordOffset: Int): String {
    val start = recordOffset + 0x20
    val end = minOf(recordOffset + 0x2F, buffer.size)
    val len = (start until end).firstOrNull { buffer[it] == 0.toByte() }?.let { it - start } ?: (end - start)
    return String(buffer, start, len, Charsets.US_ASCII)
  }

  private fun extractAsciiField(buffer: ByteArray, start: Int, maxLen: Int): String {
    val end = minOf(start + maxLen, buffer.size)
    val len = (start until end).firstOrNull { buffer[it] == 0.toByte() }?.let { it - start } ?: (end - start)
    return String(buffer, start, len, Charsets.US_ASCII)
  }

  private val ulPartNameRegex = Regex("""^ul\.([0-9A-Fa-f]{8})\.(.+)\.(\d{2,})$""")

  /**
   * Parses `ul.<CRC32>.<GAME_ID>.<XX>` returning `(crcHexUpper, gameId, partIndex)`.
   */
  fun parseUlPartFileName(fileName: String): Triple<String, String, Int>? {
    val match = ulPartNameRegex.matchEntire(fileName) ?: return null
    val crcHex = match.groupValues[1].uppercase()
    val gameId = match.groupValues[2]
    val partIdx = match.groupValues[3].toIntOrNull() ?: return null
    return Triple(crcHex, gameId, partIdx)
  }

  fun parseUlCfgBytes(bytes: ByteArray?): List<UlCfgEntry> {
    if (bytes == null || bytes.size < UL_CFG_RECORD_SIZE) return emptyList()
    val count = bytes.size / UL_CFG_RECORD_SIZE
    val entries = ArrayList<UlCfgEntry>(count)
    for (i in 0 until count) {
      val off = i * UL_CFG_RECORD_SIZE
      val title = extractAsciiField(bytes, off, 32).trim()
      val imageRaw = extractAsciiField(bytes, off + 0x20, 15).trim()
      val gameId = imageRaw.removePrefix("ul.").removePrefix("UL.").ifBlank { continue }
      if (title.isBlank()) continue
      val parts = (bytes[off + 0x2F].toInt() and 0xFF).coerceAtLeast(1)
      val media = bytes[off + 0x30].toInt() and 0xFF
      entries.add(
        UlCfgEntry(
          gameTitle = title,
          gameId = gameId,
          crc32Hex = computeUsbaCrc32(title),
          partCount = parts,
          mediaTypeByte = if (media == PS2_MEDIA_CD) PS2_MEDIA_CD else PS2_MEDIA_DVD,
        )
      )
    }
    return entries
  }

  fun encodeUlCfgEntries(entries: List<UlCfgEntry>): ByteArray {
    if (entries.isEmpty()) return ByteArray(0)
    val out = ByteArray(entries.size * UL_CFG_RECORD_SIZE)
    entries.forEachIndexed { idx, entry ->
      val rec = buildUlCfgRecord(entry.gameTitle, entry.gameId, entry.partCount, entry.mediaTypeByte)
      rec.copyInto(out, destinationOffset = idx * UL_CFG_RECORD_SIZE)
    }
    return out
  }

  /**
   * Reconciles ul.cfg entries against the actual `ul.<CRC32>.<GAME_ID>.<XX>` files on the drive:
   * preserves all valid games, drops stale entries whose part files were deleted, and repairs
   * mismatched part counts automatically.
   */
  fun reconcileUlCfgEntries(
    existingEntries: List<UlCfgEntry>,
    diskFileNames: Collection<String>,
  ): UlCfgSyncResult {
    val partsByKey = mutableMapOf<Pair<String, String>, MutableSet<Int>>()
    for (name in diskFileNames) {
      val parsed = parseUlPartFileName(name) ?: continue
      val key = parsed.first.uppercase() to parsed.second.uppercase()
      partsByKey.getOrPut(key) { mutableSetOf() }.add(parsed.third)
    }

    val kept = mutableListOf<UlCfgEntry>()
    var removedStale = 0
    var updatedCounts = 0

    for (entry in existingEntries) {
      val key = entry.crc32Hex.uppercase() to entry.gameId.uppercase()
      val partIndices = partsByKey[key]
      if (partIndices == null || 0 !in partIndices) {
        removedStale++
      } else {
        val actualCount = partIndices.size
        if (actualCount != entry.partCount) {
          updatedCounts++
          kept.add(entry.copy(partCount = actualCount))
        } else {
          kept.add(entry)
        }
      }
    }

    return UlCfgSyncResult(
      entries = kept,
      updatedUlCfg = removedStale > 0 || updatedCounts > 0,
      removedStaleCount = removedStale,
      updatedPartCountCount = updatedCounts,
    )
  }

  suspend fun syncUlCfgWithDrive(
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
            SafFileHelper.findChildDirectoryUri(resolver, treeUri, rootDocUri, PS2SMB_DIR_NAME)
          Ps2RootMode.DRIVE_ROOT -> rootDocUri
        }

      if (baseDocUri == null) {
        return@withContext Ps2DriveLibrary(
          ulEntries = emptyList(),
          dvdIsos = emptyList(),
          cdIsos = emptyList(),
          autoSyncedUlCfg = false,
          removedStaleCount = 0,
          updatedPartCountCount = 0,
        )
      }

      val childFiles = SafFileHelper.listChildFiles(resolver, treeUri, baseDocUri)
      val cfgUri =
        SafFileHelper.findChildFileUri(resolver, treeUri, baseDocUri, UL_CFG_FILE_NAME)
      val cfgBytes = cfgUri?.let { uri -> resolver.openInputStream(uri)?.use { it.readBytes() } }
      val parsedEntries = parseUlCfgBytes(cfgBytes)
      val sync = reconcileUlCfgEntries(parsedEntries, childFiles.map { it.second })

      if (sync.updatedUlCfg && cfgUri != null) {
        if (sync.entries.isEmpty()) {
          runCatching { DocumentsContract.deleteDocument(resolver, cfgUri) }
        } else {
          val outUri =
            SafFileHelper.createOrReplaceDocument(
              resolver = resolver,
              treeUri = treeUri,
              parentDocUri = baseDocUri,
              fileName = UL_CFG_FILE_NAME,
              isSplitPart = true,
              overwriteExisting = true,
              ignoreCase = true,
            )
          val bytes = encodeUlCfgEntries(sync.entries)
          (resolver.openOutputStream(outUri, "w") ?: resolver.openOutputStream(outUri))?.use { out ->
            out.write(bytes)
            out.flush()
          }
        }
      }

      val dvdDir = SafFileHelper.findChildDirectoryUri(resolver, treeUri, baseDocUri, Ps2SmbFolder.DVD.folderName)
      val cdDir = SafFileHelper.findChildDirectoryUri(resolver, treeUri, baseDocUri, Ps2SmbFolder.CD.folderName)
      val dvdIsos =
        dvdDir?.let { dir ->
          SafFileHelper.listChildFiles(resolver, treeUri, dir)
            .map { it.second }
            .filter { it.endsWith(".iso", ignoreCase = true) }
            .sorted()
        }.orEmpty()
      val cdIsos =
        cdDir?.let { dir ->
          SafFileHelper.listChildFiles(resolver, treeUri, dir)
            .map { it.second }
            .filter { it.endsWith(".iso", ignoreCase = true) }
            .sorted()
        }.orEmpty()

      Ps2DriveLibrary(
        ulEntries = sync.entries,
        dvdIsos = dvdIsos,
        cdIsos = cdIsos,
        autoSyncedUlCfg = sync.updatedUlCfg && cfgUri != null,
        removedStaleCount = sync.removedStaleCount,
        updatedPartCountCount = sync.updatedPartCountCount,
      )
    }

  suspend fun deleteUlGameFromDrive(
    context: Context,
    treeUri: Uri,
    rootMode: Ps2RootMode,
    entry: UlCfgEntry,
  ): Ps2DriveLibrary =
    withContext(Dispatchers.IO) {
      val resolver = context.contentResolver
      val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
      val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)
      val baseDocUri =
        when (rootMode) {
          Ps2RootMode.PS2SMB_SUBFOLDER ->
            SafFileHelper.findChildDirectoryUri(resolver, treeUri, rootDocUri, PS2SMB_DIR_NAME)
          Ps2RootMode.DRIVE_ROOT -> rootDocUri
        } ?: return@withContext syncUlCfgWithDrive(context, treeUri, rootMode)

      val childFiles = SafFileHelper.listChildFiles(resolver, treeUri, baseDocUri)
      for ((uri, name) in childFiles) {
        val parsed = parseUlPartFileName(name) ?: continue
        if (parsed.first.equals(entry.crc32Hex, ignoreCase = true) &&
          parsed.second.equals(entry.gameId, ignoreCase = true)
        ) {
          runCatching { DocumentsContract.deleteDocument(resolver, uri) }
        }
      }
      syncUlCfgWithDrive(context, treeUri, rootMode)
    }

  fun parseSystemCnfGameId(systemCnfText: String): String? {
    val match = systemCnfBootRegex.find(systemCnfText) ?: return null
    val (prefix, p1, p2) = match.destructured
    return "${prefix.uppercase()}_${p1}.${p2}"
  }

  fun deriveTitleFromFileName(fileName: String): String {
    val base = fileName.substringBeforeLast('.')
    val match = filenameIdPrefixRegex.find(base)
    val stripped =
      if (match != null && match.groupValues[4].isNotBlank()) {
        match.groupValues[4]
      } else {
        base
      }
    return sanitizeGameTitle(stripped.replace('_', ' '))
  }

  fun deriveGameIdFromFileName(fileName: String): String? {
    val base = fileName.substringBeforeLast('.')
    val match = filenameIdPrefixRegex.find(base) ?: return null
    return "${match.groupValues[1].uppercase()}_${match.groupValues[2]}.${match.groupValues[3]}"
  }

  /**
   * Best-effort ISO9660 Primary Volume Descriptor + SYSTEM.CNF parser for extracting PS2 Game ID
   * and disc title without needing random-access storage permissions.
   */
  suspend fun extractPs2IsoMetadata(
    context: Context,
    uri: Uri,
    fallbackFileName: String,
    sizeBytes: Long,
  ): Ps2IsoMetadata =
    withContext(Dispatchers.IO) {
      val suggestedMedia = if (sizeBytes in 1L..PS2_CD_MAX_BYTES) PS2_MEDIA_CD else PS2_MEDIA_DVD
      var volumeId: String? = null
      var detectedId: String? = null

      runCatching {
        context.contentResolver.openInputStream(uri)?.use { stream ->
          val pvdOffset = 16L * 2048L
          if (skipExact(stream, pvdOffset)) {
            val pvd = readExact(stream, 2048)
            if (pvd != null &&
              pvd[0] == 0x01.toByte() &&
              pvd[1] == 'C'.code.toByte() &&
              pvd[2] == 'D'.code.toByte() &&
              pvd[3] == '0'.code.toByte() &&
              pvd[4] == '0'.code.toByte() &&
              pvd[5] == '1'.code.toByte()
            ) {
              val volRaw = String(pvd, 40, 32, Charsets.US_ASCII).trim()
              if (volRaw.isNotBlank()) {
                volumeId = volRaw
              }
              val rootExtentLba = readUInt32Le(pvd, 158)
              val rootDataLen = readUInt32Le(pvd, 166).coerceIn(0L, 65_536L).toInt()
              val currentPos = pvdOffset + 2048L
              val rootOffset = rootExtentLba * 2048L
              if (rootOffset >= currentPos && rootDataLen > 0 && skipExact(stream, rootOffset - currentPos)) {
                val rootBytes = readExact(stream, rootDataLen)
                if (rootBytes != null) {
                  val sysLoc = findIsoFileEntry(rootBytes, "SYSTEM.CNF")
                  if (sysLoc != null) {
                    val sysOffset = sysLoc.first * 2048L
                    val sysLen = sysLoc.second.coerceIn(1, 4096)
                    val afterRootPos = rootOffset + rootDataLen
                    val sysBytes =
                      if (sysOffset >= afterRootPos) {
                        if (skipExact(stream, sysOffset - afterRootPos)) readExact(stream, sysLen) else null
                      } else {
                        context.contentResolver.openInputStream(uri)?.use { fresh ->
                          if (skipExact(fresh, sysOffset)) readExact(fresh, sysLen) else null
                        }
                      }
                    if (sysBytes != null) {
                      detectedId = parseSystemCnfGameId(String(sysBytes, Charsets.US_ASCII))
                    }
                  }
                }
              }
            }
          }
        }
      }

      val resolvedId = detectedId ?: deriveGameIdFromFileName(fallbackFileName) ?: "SLUS_000.00"
      val fileTitle = deriveTitleFromFileName(fallbackFileName)
      val resolvedTitle =
        if (fileTitle.isNotBlank() && !fileTitle.equals("unknown file", ignoreCase = true)) {
          fileTitle
        } else {
          sanitizeGameTitle(volumeId ?: "PS2_Game")
        }

      Ps2IsoMetadata(
        gameId = resolvedId,
        gameTitle = resolvedTitle,
        detectedFromSystemCnf = detectedId != null,
        volumeId = volumeId,
        suggestedMediaTypeByte = suggestedMedia,
      )
    }

  private fun findIsoFileEntry(rootBytes: ByteArray, targetName: String): Pair<Long, Int>? {
    var pos = 0
    while (pos < rootBytes.size) {
      val recLen = rootBytes[pos].toInt() and 0xFF
      if (recLen == 0) {
        // Jump to next 2048-byte sector boundary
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

  fun resolveOrCreateBaseDocUri(
    resolver: android.content.ContentResolver,
    treeUri: Uri,
    rootMode: Ps2RootMode,
  ): Uri {
    val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
    val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)
    return when (rootMode) {
      Ps2RootMode.PS2SMB_SUBFOLDER -> SafFileHelper.ensureSingleDirectory(resolver, treeUri, rootDocUri, PS2SMB_DIR_NAME)
      Ps2RootMode.DRIVE_ROOT -> rootDocUri
    }
  }

  suspend fun inspectTree(
    context: Context,
    treeUri: Uri,
    rootMode: Ps2RootMode,
  ): Ps2TreeInspection =
    withContext(Dispatchers.IO) {
      val resolver = context.contentResolver
      val treeName = SafFileHelper.resolveTreeDisplayName(context, treeUri)
      val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
      val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)
      val topDirs = SafFileHelper.listChildDirectoryNames(resolver, treeUri, rootDocUri)
      val ps2SmbUri = SafFileHelper.findChildDirectoryUri(resolver, treeUri, rootDocUri, PS2SMB_DIR_NAME)

      val effectiveDirs =
        when (rootMode) {
          Ps2RootMode.PS2SMB_SUBFOLDER ->
            if (ps2SmbUri != null) {
              SafFileHelper.listChildDirectoryNames(resolver, treeUri, ps2SmbUri)
            } else {
              emptySet()
            }
          Ps2RootMode.DRIVE_ROOT -> topDirs
        }

      val targetLabel =
        when (rootMode) {
          Ps2RootMode.PS2SMB_SUBFOLDER -> "$treeName/$PS2SMB_DIR_NAME"
          Ps2RootMode.DRIVE_ROOT -> treeName
        }

      Ps2TreeInspection(
        treeDisplayName = treeName,
        resolvedTargetLabel = targetLabel,
        hasPs2SmbFolder = ps2SmbUri != null,
        existingUpperNames = effectiveDirs.map { it.uppercase() }.toSet(),
      )
    }

  suspend fun buildPs2SmbFolders(
    context: Context,
    treeUri: Uri,
    rootMode: Ps2RootMode,
    folders: List<Ps2SmbFolder>,
  ): Ps2BuildSummary =
    withContext(Dispatchers.IO) {
      val resolver = context.contentResolver
      val treeName = SafFileHelper.resolveTreeDisplayName(context, treeUri)
      val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
      val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)

      var createdPs2SmbRoot = false
      val baseDocUri =
        when (rootMode) {
          Ps2RootMode.PS2SMB_SUBFOLDER -> {
            val existingBase =
              SafFileHelper.findChildDirectoryUri(resolver, treeUri, rootDocUri, PS2SMB_DIR_NAME)
            if (existingBase != null) {
              existingBase
            } else {
              createdPs2SmbRoot = true
              SafFileHelper.ensureSingleDirectory(resolver, treeUri, rootDocUri, PS2SMB_DIR_NAME)
            }
          }
          Ps2RootMode.DRIVE_ROOT -> rootDocUri
        }

      val existingNames =
        SafFileHelper.listChildDirectoryNames(resolver, treeUri, baseDocUri)
          .map { it.uppercase() }
          .toMutableSet()

      val created = mutableListOf<String>()
      val alreadyExisting = mutableListOf<String>()

      for (folder in folders) {
        if (existingNames.contains(folder.folderName.uppercase())) {
          alreadyExisting.add(folder.folderName)
        } else {
          SafFileHelper.ensureSingleDirectory(resolver, treeUri, baseDocUri, folder.folderName)
          existingNames.add(folder.folderName.uppercase())
          created.add(folder.folderName)
        }
      }

      val targetLabel =
        when (rootMode) {
          Ps2RootMode.PS2SMB_SUBFOLDER -> "$treeName/$PS2SMB_DIR_NAME"
          Ps2RootMode.DRIVE_ROOT -> treeName
        }

      Ps2BuildSummary(
        treeDisplayName = treeName,
        targetPathLabel = targetLabel,
        createdFolders = created,
        existingFolders = alreadyExisting,
        createdPs2SmbRoot = createdPs2SmbRoot,
      )
    }

  /**
   * Checks whether a selected PS2 file is valid for FAT32 and which PS2SMB folder it belongs in.
   */
  fun classifyForFat32Ps2(fileName: String, sizeBytes: Long): Ps2FileClassification {
    val ext = fileName.substringAfterLast('.', "").lowercase()
    val fitsFat32 = sizeBytes <= FAT32_MAX_FILE_BYTES
    return when (ext) {
      "iso" ->
        if (!fitsFat32) {
          Ps2FileClassification(
            fileName = fileName,
            sizeBytes = sizeBytes,
            targetFolder = Ps2SmbFolder.DVD,
            fitsFat32SingleFile = false,
            note = "Exceeds FAT32 4 GiB - 1 B limit (${SplitNaming.formatBytesHuman(sizeBytes)}). PS2 FAT32 USB/OPL requires splitting via USBUtil / ul.cfg.",
          )
        } else if (sizeBytes <= PS2_CD_MAX_BYTES) {
          Ps2FileClassification(
            fileName = fileName,
            sizeBytes = sizeBytes,
            targetFolder = Ps2SmbFolder.CD,
            fitsFat32SingleFile = true,
            note = "FAT32 OK • <=700 MiB CD-size ISO -> place in ${Ps2SmbFolder.CD.folderName}/",
          )
        } else {
          Ps2FileClassification(
            fileName = fileName,
            sizeBytes = sizeBytes,
            targetFolder = Ps2SmbFolder.DVD,
            fitsFat32SingleFile = true,
            note = "FAT32 OK • DVD ISO fits cleanly in ${Ps2SmbFolder.DVD.folderName}/",
          )
        }
      "bin", "cue" ->
        Ps2FileClassification(
          fileName = fileName,
          sizeBytes = sizeBytes,
          targetFolder = if (sizeBytes <= 64L * 1024L * 1024L) Ps2SmbFolder.VMC else Ps2SmbFolder.CD,
          fitsFat32SingleFile = fitsFat32,
          note =
            if (!fitsFat32) "Exceeds FAT32 4 GiB limit"
            else if (sizeBytes <= 64L * 1024L * 1024L) "FAT32 OK • Memory Card / small image -> ${Ps2SmbFolder.VMC.folderName}/"
            else "FAT32 OK • Convert BIN/CUE to ISO or place CD image in ${Ps2SmbFolder.CD.folderName}/",
        )
      "elf" ->
        Ps2FileClassification(
          fileName = fileName,
          sizeBytes = sizeBytes,
          targetFolder = Ps2SmbFolder.APPS,
          fitsFat32SingleFile = fitsFat32,
          note = "FAT32 OK • Homebrew ELF -> ${Ps2SmbFolder.APPS.folderName}/",
        )
      "cht" ->
        Ps2FileClassification(
          fileName = fileName,
          sizeBytes = sizeBytes,
          targetFolder = Ps2SmbFolder.CHT,
          fitsFat32SingleFile = fitsFat32,
          note = "FAT32 OK • PS2RD cheat file -> ${Ps2SmbFolder.CHT.folderName}/",
        )
      "cfg" ->
        Ps2FileClassification(
          fileName = fileName,
          sizeBytes = sizeBytes,
          targetFolder = Ps2SmbFolder.CFG,
          fitsFat32SingleFile = fitsFat32,
          note = "FAT32 OK • OPL config -> ${Ps2SmbFolder.CFG.folderName}/",
        )
      "vcd" ->
        Ps2FileClassification(
          fileName = fileName,
          sizeBytes = sizeBytes,
          targetFolder = Ps2SmbFolder.POPS,
          fitsFat32SingleFile = fitsFat32,
          note =
            if (!fitsFat32) "Exceeds FAT32 4 GiB limit"
            else "FAT32 OK • PS1 POPStarter VCD -> ${Ps2SmbFolder.POPS.folderName}/",
        )
      "png", "jpg", "jpeg", "bmp" ->
        Ps2FileClassification(
          fileName = fileName,
          sizeBytes = sizeBytes,
          targetFolder = Ps2SmbFolder.ART,
          fitsFat32SingleFile = fitsFat32,
          note = "FAT32 OK • OPL cover/artwork -> ${Ps2SmbFolder.ART.folderName}/",
        )
      "lng" ->
        Ps2FileClassification(
          fileName = fileName,
          sizeBytes = sizeBytes,
          targetFolder = Ps2SmbFolder.LNG,
          fitsFat32SingleFile = fitsFat32,
          note = "FAT32 OK • OPL language file -> ${Ps2SmbFolder.LNG.folderName}/",
        )
      else ->
        Ps2FileClassification(
          fileName = fileName,
          sizeBytes = sizeBytes,
          targetFolder = null,
          fitsFat32SingleFile = fitsFat32,
          note =
            if (!fitsFat32) "Exceeds FAT32 4 GiB - 1 B single-file limit"
            else "FAT32 OK • Within 4 GiB FAT32 limit",
        )
    }
  }
}
