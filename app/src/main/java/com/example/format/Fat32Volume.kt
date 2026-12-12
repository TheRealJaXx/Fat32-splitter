package com.example.format

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import kotlin.math.ceil

data class Fat32FileEntry(
  val name: String,
  val shortName: String,
  val isDirectory: Boolean,
  val sizeBytes: Long,
  val firstCluster: Long,
  val attributes: Int,
)

/**
 * Pure Kotlin FAT32 Read/Write filesystem driver operating directly over a [BlockDevice].
 * Used by Open2Loader to browse, create folders, and copy FreeMcBoot apps (.elf), configs,
 * or PS2 files directly to MBR + FAT32 USB sticks via USB Host SCSI, bypassing Android's
 * read-only / blocked MBR SAF mount restrictions.
 */
class Fat32Volume private constructor(
  private val device: BlockDevice,
  val partitionScheme: PartitionScheme,
  val partitionStartLba: Long,
  val partitionSectors: Long,
  val volumeLabel: String,
  val bytesPerSector: Int,
  val sectorsPerCluster: Int,
  val reservedSectors: Int,
  val numFats: Int,
  val fatSizeSectors: Long,
  val rootCluster: Long,
  val fsInfoSectorOffset: Int,
  val backupBootSectorOffset: Int,
) {

  val clusterBytes: Int = bytesPerSector * sectorsPerCluster
  val fatStartLba: Long = partitionStartLba + reservedSectors
  val dataStartLba: Long = fatStartLba + numFats.toLong() * fatSizeSectors
  val totalDataClusters: Long =
    ((partitionSectors - (dataStartLba - partitionStartLba)) / sectorsPerCluster).coerceAtLeast(0L)
  val maxValidCluster: Long = totalDataClusters + 1L

  private val fatSectorCache = HashMap<Long, ByteArray>()
  private val dirtyFatSectors = HashSet<Long>()
  private var nextFreeHint: Long = 3L
  private var freeClusterCountHint: Long = -1L

  private suspend fun loadFsInfoHint() {
    if (fsInfoSectorOffset <= 0 || fsInfoSectorOffset >= reservedSectors) return
    val sec = device.readSectors(partitionStartLba + fsInfoSectorOffset.toLong(), 1)
    if (sec.size >= 512 &&
      LittleEndian.getU32(sec, 0) == 0x41615252L &&
      LittleEndian.getU32(sec, 484) == 0x61417272L
    ) {
      val freeCnt = LittleEndian.getU32(sec, 488)
      val nxtFree = LittleEndian.getU32(sec, 492)
      if (freeCnt in 0L..totalDataClusters) {
        freeClusterCountHint = freeCnt
      }
      if (nxtFree in 2L..maxValidCluster) {
        nextFreeHint = nxtFree
      }
    }
  }

  suspend fun getFreeSpaceBytes(): Long {
    if (freeClusterCountHint in 0L..totalDataClusters) {
      return freeClusterCountHint * clusterBytes.toLong()
    }
    var freeCount = 0L
    for (cluster in 2L..maxValidCluster) {
      if (readFatEntry(cluster) == 0L) freeCount++
    }
    freeClusterCountHint = freeCount
    return freeCount * clusterBytes.toLong()
  }

  fun getTotalSpaceBytes(): Long = totalDataClusters * clusterBytes.toLong()

  suspend fun listDirectory(path: String): List<Fat32FileEntry> {
    val dirCluster = resolveDirectoryCluster(path)
    return readDirectoryRecords(dirCluster)
      .map { it.entry }
      .sortedWith(compareByDescending<Fat32FileEntry> { it.isDirectory }.thenBy { it.name.lowercase() })
  }

  suspend fun ensureDirectory(path: String): Long {
    val segments = splitPath(path)
    var currentCluster = rootCluster
    for (segment in segments) {
      val cleanName = sanitizeFileName(segment)
      val existing = readDirectoryRecords(currentCluster).firstOrNull {
        it.entry.name.equals(cleanName, ignoreCase = true)
      }
      if (existing != null) {
        if (!existing.entry.isDirectory) {
          throw IOException("Cannot create folder '$cleanName': a file with that name already exists")
        }
        currentCluster = existing.entry.firstCluster.takeIf { it >= 2L } ?: rootCluster
      } else {
        currentCluster = createSubdirectory(currentCluster, cleanName)
      }
    }
    return currentCluster
  }

  suspend fun readFileBytes(
    dirPath: String,
    fileName: String,
    maxBytes: Int = 16 * 1024 * 1024,
  ): ByteArray? {
    val dirCluster = resolveDirectoryCluster(dirPath)
    val record =
      readDirectoryRecords(dirCluster).firstOrNull {
        !it.entry.isDirectory && it.entry.name.equals(fileName, ignoreCase = true)
      } ?: return null

    val size = record.entry.sizeBytes
    if (size > maxBytes) {
      throw IOException("File $fileName ($size bytes) exceeds $maxBytes byte read limit")
    }
    if (size == 0L || record.entry.firstCluster < 2L) return ByteArray(0)

    val out = ByteArrayOutputStream(size.toInt())
    val chain = walkChain(record.entry.firstCluster)
    var remaining = size
    for (c in chain) {
      if (remaining <= 0L) break
      val clusterBuf = readCluster(c)
      val toCopy = minOf(remaining, clusterBuf.size.toLong()).toInt()
      out.write(clusterBuf, 0, toCopy)
      remaining -= toCopy
    }
    return out.toByteArray()
  }

  suspend fun writeBytes(
    dirPath: String,
    fileName: String,
    bytes: ByteArray,
    overwrite: Boolean = true,
  ) {
    bytes.inputStream().use { input ->
      writeFile(
        dirPath = dirPath,
        fileName = fileName,
        input = input,
        overwrite = overwrite,
      )
    }
  }

  suspend fun writeFile(
    dirPath: String,
    fileName: String,
    input: InputStream,
    overwrite: Boolean = true,
    onProgress: suspend (Long) -> Unit = {},
  ): Fat32FileEntry {
    val cleanName = sanitizeFileName(fileName)
    val dirCluster = ensureDirectory(dirPath)
    val existingRecords = readDirectoryRecords(dirCluster)
    val collision = existingRecords.firstOrNull { it.entry.name.equals(cleanName, ignoreCase = true) }

    if (collision != null) {
      if (collision.entry.isDirectory) {
        throw IOException("Cannot overwrite folder '$cleanName' with a file")
      }
      if (!overwrite) {
        throw IOException("File '$cleanName' already exists on drive")
      }
      deleteRecordInDirectory(dirCluster, collision)
    }

    val buffer = ByteArray(clusterBytes)
    var totalWritten = 0L
    var firstCluster = 0L
    var previousCluster = 0L

    try {
      while (true) {
        var filled = 0
        while (filled < clusterBytes) {
          val n = input.read(buffer, filled, clusterBytes - filled)
          if (n <= 0) break
          filled += n
        }
        if (filled <= 0) break

        val allocated = allocateFreeCluster()
        if (firstCluster == 0L) {
          firstCluster = allocated
        } else {
          writeFatEntry(previousCluster, allocated)
        }
        writeFatEntry(allocated, FAT_EOC)
        previousCluster = allocated

        if (filled < clusterBytes) {
          buffer.fill(0, filled, clusterBytes)
        }
        device.writeSectors(clusterToLba(allocated), buffer)
        totalWritten += filled
        onProgress(totalWritten)
      }

      if (totalWritten > 0xFFFFFFFFL) {
        throw IOException("File exceeds FAT32 maximum file size (4 GiB - 1 byte)")
      }

      val entry =
        insertDirectoryEntry(
          dirCluster = dirCluster,
          name = cleanName,
          isDirectory = false,
          sizeBytes = totalWritten,
          firstCluster = firstCluster,
        )
      flushMetadata()
      return entry
    } catch (t: Throwable) {
      if (firstCluster >= 2L) {
        runCatching {
          freeClusterChain(firstCluster)
          flushMetadata()
        }
      }
      throw t
    }
  }

  suspend fun deleteEntry(path: String): Boolean {
    val segments = splitPath(path)
    if (segments.isEmpty()) return false
    val parentPath = "/" + segments.dropLast(1).joinToString("/")
    val targetName = segments.last()
    val parentCluster = resolveDirectoryCluster(parentPath)
    val record =
      readDirectoryRecords(parentCluster).firstOrNull {
        it.entry.name.equals(targetName, ignoreCase = true)
      } ?: return false

    if (record.entry.isDirectory && record.entry.firstCluster >= 2L) {
      val children = readDirectoryRecords(record.entry.firstCluster)
      if (children.isNotEmpty()) {
        throw IOException("Folder '$targetName' is not empty. Delete files inside it first.")
      }
    }

    deleteRecordInDirectory(parentCluster, record)
    flushMetadata()
    return true
  }

  suspend fun flushMetadata() {
    if (dirtyFatSectors.isNotEmpty()) {
      val sorted = dirtyFatSectors.sorted()
      for (secIdx in sorted) {
        val secBytes = fatSectorCache[secIdx] ?: continue
        for (fatCopy in 0 until numFats) {
          val targetLba = fatStartLba + fatCopy.toLong() * fatSizeSectors + secIdx
          device.writeSectors(targetLba, secBytes)
        }
      }
      dirtyFatSectors.clear()
    }

    if (fsInfoSectorOffset in 1 until reservedSectors) {
      val fsInfoLba = partitionStartLba + fsInfoSectorOffset.toLong()
      val fsSec = device.readSectors(fsInfoLba, 1)
      if (fsSec.size >= 512 &&
        LittleEndian.getU32(fsSec, 0) == 0x41615252L &&
        LittleEndian.getU32(fsSec, 484) == 0x61417272L
      ) {
        val freeVal =
          if (freeClusterCountHint in 0L..totalDataClusters) freeClusterCountHint else 0xFFFFFFFFL
        val nextVal = nextFreeHint.coerceIn(2L, maxValidCluster)
        LittleEndian.putU32(fsSec, 488, freeVal)
        LittleEndian.putU32(fsSec, 492, nextVal)
        device.writeSectors(fsInfoLba, fsSec)
        if (backupBootSectorOffset in 1 until reservedSectors &&
          backupBootSectorOffset + fsInfoSectorOffset < reservedSectors
        ) {
          device.writeSectors(
            partitionStartLba + backupBootSectorOffset.toLong() + fsInfoSectorOffset.toLong(),
            fsSec,
          )
        }
      }
    }

    device.syncCache()
  }

  private suspend fun resolveDirectoryCluster(path: String): Long {
    var current = rootCluster
    for (segment in splitPath(path)) {
      val match =
        readDirectoryRecords(current).firstOrNull {
          it.entry.isDirectory && it.entry.name.equals(segment, ignoreCase = true)
        } ?: throw IOException("Folder '$segment' not found in path $path")
      current = match.entry.firstCluster.takeIf { it >= 2L } ?: rootCluster
    }
    return current
  }

  private suspend fun createSubdirectory(parentCluster: Long, folderName: String): Long {
    val newCluster = allocateFreeCluster()
    writeFatEntry(newCluster, FAT_EOC)

    val dirClusterBytes = ByteArray(clusterBytes)
    // "." entry
    writeDotEntry(dirClusterBytes, 0, ".          ", newCluster)
    // ".." entry (FAT32 spec: cluster is 0 if parent is root)
    val parentDotCluster = if (parentCluster == rootCluster) 0L else parentCluster
    writeDotEntry(dirClusterBytes, 32, "..         ", parentDotCluster)
    device.writeSectors(clusterToLba(newCluster), dirClusterBytes)

    insertDirectoryEntry(
      dirCluster = parentCluster,
      name = folderName,
      isDirectory = true,
      sizeBytes = 0L,
      firstCluster = newCluster,
    )
    flushMetadata()
    return newCluster
  }

  private fun writeDotEntry(buf: ByteArray, offset: Int, name11: String, cluster: Long) {
    LittleEndian.asciiBytes(name11, 11).copyInto(buf, offset)
    buf[offset + 11] = ATTR_DIRECTORY.toByte()
    LittleEndian.putU16(buf, offset + 20, ((cluster ushr 16) and 0xFFFFL).toInt())
    LittleEndian.putU16(buf, offset + 26, (cluster and 0xFFFFL).toInt())
    LittleEndian.putU32(buf, offset + 28, 0L)
  }

  private data class RawDirRecord(
    val entry: Fat32FileEntry,
    val startSlotIndex: Int,
    val endSlotIndexInclusive: Int,
    val shortName11: ByteArray,
  )

  private suspend fun readDirectoryRecords(dirCluster: Long): List<RawDirRecord> {
    val chain = walkChain(dirCluster)
    val totalSlots = chain.size * (clusterBytes / 32)
    val allBytes = ByteArray(chain.size * clusterBytes)
    chain.forEachIndexed { idx, c ->
      readCluster(c).copyInto(allBytes, idx * clusterBytes)
    }

    val out = mutableListOf<RawDirRecord>()
    val lfnPieces = mutableMapOf<Int, String>()
    var lfnChecksumExpected = -1
    var lfnStartSlot = -1

    for (slot in 0 until totalSlots) {
      val off = slot * 32
      val firstByte = allBytes[off].toInt() and 0xFF
      if (firstByte == 0x00) break
      if (firstByte == 0xE5) {
        lfnPieces.clear()
        lfnChecksumExpected = -1
        lfnStartSlot = -1
        continue
      }

      val attr = allBytes[off + 11].toInt() and 0xFF
      if (attr == ATTR_LONG_NAME) {
        val ord = firstByte and 0x1F
        val isLast = (firstByte and 0x40) != 0
        val chksum = allBytes[off + 13].toInt() and 0xFF
        if (isLast) {
          lfnPieces.clear()
          lfnChecksumExpected = chksum
          lfnStartSlot = slot
        }
        if (ord in 1..20 && chksum == lfnChecksumExpected) {
          lfnPieces[ord] = decodeLfnChunk(allBytes, off)
        }
        continue
      }

      if ((attr and ATTR_VOLUME_ID) != 0) {
        lfnPieces.clear()
        lfnChecksumExpected = -1
        lfnStartSlot = -1
        continue
      }

      val short11 = allBytes.copyOfRange(off, off + 11)
      val shortFormatted = formatShortName(short11)
      if (shortFormatted == "." || shortFormatted == "..") {
        lfnPieces.clear()
        lfnChecksumExpected = -1
        lfnStartSlot = -1
        continue
      }

      val computedSum = lfnChecksum(short11)
      val longName =
        if (lfnPieces.isNotEmpty() && lfnChecksumExpected == computedSum) {
          (1..lfnPieces.size).joinToString("") { idx -> lfnPieces[idx].orEmpty() }
            .trimEnd('\u0000', '\uFFFF')
        } else {
          null
        }
      val startSlot = if (longName != null && lfnStartSlot >= 0) lfnStartSlot else slot

      lfnPieces.clear()
      lfnChecksumExpected = -1
      lfnStartSlot = -1

      val hiCluster = LittleEndian.getU16(allBytes, off + 20).toLong()
      val loCluster = LittleEndian.getU16(allBytes, off + 26).toLong()
      val firstCluster = (hiCluster shl 16) or loCluster
      val size = LittleEndian.getU32(allBytes, off + 28)
      val isDir = (attr and ATTR_DIRECTORY) != 0
      val displayName = longName?.takeIf { it.isNotBlank() } ?: shortFormatted

      out.add(
        RawDirRecord(
          entry =
            Fat32FileEntry(
              name = displayName,
              shortName = shortFormatted,
              isDirectory = isDir,
              sizeBytes = if (isDir) 0L else size,
              firstCluster = firstCluster,
              attributes = attr,
            ),
          startSlotIndex = startSlot,
          endSlotIndexInclusive = slot,
          shortName11 = short11,
        )
      )
    }
    return out
  }

  private suspend fun deleteRecordInDirectory(dirCluster: Long, record: RawDirRecord) {
    val chain = walkChain(dirCluster)
    val slotsPerCluster = clusterBytes / 32
    val dirtyClusterIndices = HashSet<Int>()
    val clusterBuffers = chain.map { readCluster(it) }.toMutableList()

    for (slot in record.startSlotIndex..record.endSlotIndexInclusive) {
      val cIdx = slot / slotsPerCluster
      val sIdx = slot % slotsPerCluster
      if (cIdx in clusterBuffers.indices) {
        clusterBuffers[cIdx][sIdx * 32] = 0xE5.toByte()
        dirtyClusterIndices.add(cIdx)
      }
    }

    for (cIdx in dirtyClusterIndices) {
      writeCluster(chain[cIdx], clusterBuffers[cIdx])
    }

    if (record.entry.firstCluster >= 2L) {
      freeClusterChain(record.entry.firstCluster)
    }
  }

  private suspend fun insertDirectoryEntry(
    dirCluster: Long,
    name: String,
    isDirectory: Boolean,
    sizeBytes: Long,
    firstCluster: Long,
  ): Fat32FileEntry {
    val existing = readDirectoryRecords(dirCluster)
    val existingShortNames = existing.map { formatShortName(it.shortName11).uppercase() }.toSet()
    val short11 = generateUniqueShortName11(name, existingShortNames)
    val shortFormatted = formatShortName(short11)
    val needsLfn = !name.equals(shortFormatted, ignoreCase = false) || !isStrictly83(name)
    val lfnEntries = if (needsLfn) buildLfnEntries(name, lfnChecksum(short11)) else emptyList()
    val neededSlots = lfnEntries.size + 1

    val chain = walkChain(dirCluster).toMutableList()
    val slotsPerCluster = clusterBytes / 32
    val clusterBuffers = chain.map { readCluster(it) }.toMutableList()

    fun slotFirstByte(flatSlot: Int): Int {
      val cIdx = flatSlot / slotsPerCluster
      val sIdx = flatSlot % slotsPerCluster
      return clusterBuffers[cIdx][sIdx * 32].toInt() and 0xFF
    }

    // Find first free contiguous span (either E5-deleted slots or 0x00 end-of-directory tail)
    var runStart = -1
    var runLen = 0
    val totalCurrentSlots = clusterBuffers.size * slotsPerCluster
    var hitZero = false
    for (s in 0 until totalCurrentSlots) {
      val marker = slotFirstByte(s)
      if (marker == 0x00) {
        if (runStart < 0) runStart = s
        runLen += totalCurrentSlots - s
        hitZero = true
        break
      } else if (marker == 0xE5) {
        if (runStart < 0) runStart = s
        runLen++
        if (runLen >= neededSlots) break
      } else {
        runStart = -1
        runLen = 0
      }
    }

    if (runStart < 0) {
      runStart = totalCurrentSlots
      runLen = 0
    }

    while (runLen < neededSlots) {
      val newDirCluster = allocateFreeCluster()
      writeFatEntry(chain.last(), newDirCluster)
      writeFatEntry(newDirCluster, FAT_EOC)
      chain.add(newDirCluster)
      clusterBuffers.add(ByteArray(clusterBytes))
      runLen += slotsPerCluster
    }

    // Build all 32-byte raw records to insert
    val rawSlots = ArrayList<ByteArray>(neededSlots)
    rawSlots.addAll(lfnEntries)

    val mainEntry = ByteArray(32)
    short11.copyInto(mainEntry, 0)
    val attr = if (isDirectory) ATTR_DIRECTORY else ATTR_ARCHIVE
    mainEntry[11] = attr.toByte()
    LittleEndian.putU16(mainEntry, 20, ((firstCluster ushr 16) and 0xFFFFL).toInt())
    LittleEndian.putU16(mainEntry, 26, (firstCluster and 0xFFFFL).toInt())
    LittleEndian.putU32(mainEntry, 28, if (isDirectory) 0L else sizeBytes)
    rawSlots.add(mainEntry)

    val dirtyClusters = HashSet<Int>()
    for (i in 0 until neededSlots) {
      val flatSlot = runStart + i
      val cIdx = flatSlot / slotsPerCluster
      val sIdx = flatSlot % slotsPerCluster
      rawSlots[i].copyInto(clusterBuffers[cIdx], sIdx * 32)
      dirtyClusters.add(cIdx)
    }

    if (hitZero) {
      val endSlot = runStart + neededSlots
      if (endSlot < clusterBuffers.size * slotsPerCluster) {
        val cIdx = endSlot / slotsPerCluster
        val sIdx = endSlot % slotsPerCluster
        if (clusterBuffers[cIdx][sIdx * 32].toInt() and 0xFF != 0x00) {
          clusterBuffers[cIdx][sIdx * 32] = 0x00
          dirtyClusters.add(cIdx)
        }
      }
    }

    for (cIdx in dirtyClusters) {
      writeCluster(chain[cIdx], clusterBuffers[cIdx])
    }

    return Fat32FileEntry(
      name = name,
      shortName = shortFormatted,
      isDirectory = isDirectory,
      sizeBytes = if (isDirectory) 0L else sizeBytes,
      firstCluster = firstCluster,
      attributes = attr,
    )
  }

  private suspend fun allocateFreeCluster(): Long {
    var cursor = nextFreeHint.coerceIn(2L, maxValidCluster)
    var scanned = 0L
    while (scanned < totalDataClusters) {
      if (readFatEntry(cursor) == 0L) {
        nextFreeHint = if (cursor + 1L <= maxValidCluster) cursor + 1L else 2L
        if (freeClusterCountHint > 0L) freeClusterCountHint--
        return cursor
      }
      cursor = if (cursor + 1L <= maxValidCluster) cursor + 1L else 2L
      scanned++
    }
    throw IOException("USB drive is out of free space")
  }

  private suspend fun freeClusterChain(startCluster: Long) {
    val chain = walkChain(startCluster)
    for (c in chain) {
      if (readFatEntry(c) != 0L) {
        writeFatEntry(c, 0L)
        if (freeClusterCountHint >= 0L && freeClusterCountHint < totalDataClusters) {
          freeClusterCountHint++
        }
      }
    }
    if (startCluster in 2L until nextFreeHint) {
      nextFreeHint = startCluster
    }
  }

  private suspend fun walkChain(startCluster: Long): List<Long> {
    if (startCluster < 2L || startCluster > maxValidCluster) return emptyList()
    val result = ArrayList<Long>()
    val seen = HashSet<Long>()
    var cur = startCluster
    while (cur in 2L..maxValidCluster && seen.add(cur)) {
      result.add(cur)
      val next = readFatEntry(cur)
      if (next >= FAT_EOC_MIN || next == 0L) break
      cur = next
    }
    return result
  }

  private suspend fun readFatEntry(cluster: Long): Long {
    val byteOffset = cluster * 4L
    val sectorIdx = byteOffset / bytesPerSector
    val inSectorOffset = (byteOffset % bytesPerSector).toInt()
    val sector = getFatSector(sectorIdx)
    return LittleEndian.getU32(sector, inSectorOffset) and 0x0FFFFFFFL
  }

  private suspend fun writeFatEntry(cluster: Long, value: Long) {
    val byteOffset = cluster * 4L
    val sectorIdx = byteOffset / bytesPerSector
    val inSectorOffset = (byteOffset % bytesPerSector).toInt()
    val sector = getFatSector(sectorIdx)
    val existingUpper = LittleEndian.getU32(sector, inSectorOffset) and 0xF0000000L
    LittleEndian.putU32(sector, inSectorOffset, existingUpper or (value and 0x0FFFFFFFL))
    dirtyFatSectors.add(sectorIdx)
  }

  private suspend fun getFatSector(sectorIdx: Long): ByteArray {
    fatSectorCache[sectorIdx]?.let { return it }
    if (fatSectorCache.size > 4096 && dirtyFatSectors.isEmpty()) {
      fatSectorCache.clear()
    }
    val bytes = device.readSectors(fatStartLba + sectorIdx, 1)
    fatSectorCache[sectorIdx] = bytes
    return bytes
  }

  private fun clusterToLba(cluster: Long): Long =
    dataStartLba + (cluster - 2L) * sectorsPerCluster.toLong()

  private suspend fun readCluster(cluster: Long): ByteArray =
    device.readSectors(clusterToLba(cluster), sectorsPerCluster)

  private suspend fun writeCluster(cluster: Long, data: ByteArray) {
    require(data.size == clusterBytes)
    device.writeSectors(clusterToLba(cluster), data)
  }

  companion object {
    private const val ATTR_DIRECTORY = 0x10
    private const val ATTR_ARCHIVE = 0x20
    private const val ATTR_VOLUME_ID = 0x08
    private const val ATTR_LONG_NAME = 0x0F
    private const val FAT_EOC = 0x0FFFFFFFL
    private const val FAT_EOC_MIN = 0x0FFFFFF8L

    suspend fun open(device: BlockDevice): Fat32Volume {
      val sectorSize = device.sectorSizeBytes
      val sec0 = device.readSectors(0L, 1)
      val sec1 = if (device.totalSectors > 1L) device.readSectors(1L, 1) else null
      val scheme = MbrWriter.inspectPartitionScheme(sec0, sec1)

      val (partStartLba, partSectors) =
        findFat32Partition(device, sec0, sec1, scheme)
          ?: throw IOException(
            "No FAT32 partition found on drive (${scheme.label}). Format it to MBR + FAT32 first."
          )

      val vbr = device.readSectors(partStartLba, 1)
      if (!isFat32Vbr(vbr, sectorSize)) {
        throw IOException("Selected partition is not FAT32 (detected $scheme). Format to MBR + FAT32 first.")
      }

      val bytesPerSec = LittleEndian.getU16(vbr, 11)
      val spc = vbr[13].toInt() and 0xFF
      val reserved = LittleEndian.getU16(vbr, 14)
      val numFats = vbr[16].toInt() and 0xFF
      val fatSize32 = LittleEndian.getU32(vbr, 36)
      val rootCluster = LittleEndian.getU32(vbr, 44)
      val fsInfoSec = LittleEndian.getU16(vbr, 48)
      val backupBootSec = LittleEndian.getU16(vbr, 50)
      val label = String(vbr, 71, 11, Charsets.US_ASCII).trim().ifBlank { "USB FAT32" }

      return Fat32Volume(
        device = device,
        partitionScheme = scheme,
        partitionStartLba = partStartLba,
        partitionSectors = partSectors,
        volumeLabel = label,
        bytesPerSector = bytesPerSec,
        sectorsPerCluster = spc,
        reservedSectors = reserved,
        numFats = numFats,
        fatSizeSectors = fatSize32,
        rootCluster = rootCluster,
        fsInfoSectorOffset = fsInfoSec,
        backupBootSectorOffset = backupBootSec,
      ).also { it.loadFsInfoHint() }
    }

    private suspend fun findFat32Partition(
      device: BlockDevice,
      sec0: ByteArray,
      sec1: ByteArray?,
      scheme: PartitionScheme,
    ): Pair<Long, Long>? {
      if (isFat32Vbr(sec0, device.sectorSizeBytes)) {
        return 0L to device.totalSectors
      }
      if (scheme == PartitionScheme.GPT && sec1 != null && sec1.size >= 92) {
        val entriesLba = LittleEndian.getU64(sec1, 0x48)
        val entryCount = LittleEndian.getU32(sec1, 0x50).coerceIn(1L, 128L).toInt()
        val entrySize = LittleEndian.getU32(sec1, 0x54).toInt().coerceAtLeast(128)
        val totalBytes = entryCount * entrySize
        val sectorCount = ((totalBytes + device.sectorSizeBytes - 1) / device.sectorSizeBytes)
        val arrayBytes = device.readSectors(entriesLba, sectorCount)
        for (i in 0 until entryCount) {
          val off = i * entrySize
          val isEmpty = (0 until 16).all { arrayBytes[off + it] == 0.toByte() }
          if (isEmpty) continue
          val startLba = LittleEndian.getU64(arrayBytes, off + 32)
          val endLba = LittleEndian.getU64(arrayBytes, off + 40)
          if (startLba > 0L && endLba > startLba && endLba < device.totalSectors) {
            val vbr = device.readSectors(startLba, 1)
            if (isFat32Vbr(vbr, device.sectorSizeBytes)) {
              return startLba to (endLba - startLba + 1L)
            }
          }
        }
      }

      if (sec0.size >= 512) {
        for (slot in 0 until 4) {
          val off = 0x1BE + slot * 16
          val type = sec0[off + 4].toInt() and 0xFF
          val start = LittleEndian.getU32(sec0, off + 8)
          val count = LittleEndian.getU32(sec0, off + 12)
          if (type != 0x00 && type != 0xEE && start > 0L && count > 0L && start < device.totalSectors) {
            val vbr = device.readSectors(start, 1)
            if (isFat32Vbr(vbr, device.sectorSizeBytes)) {
              return start to count
            }
          }
        }
      }
      return null
    }

    private fun isFat32Vbr(vbr: ByteArray, expectedSectorSize: Int): Boolean {
      if (vbr.size < 512) return false
      if ((vbr[510].toInt() and 0xFF) != 0x55 || (vbr[511].toInt() and 0xFF) != 0xAA) return false
      val bps = LittleEndian.getU16(vbr, 11)
      val spc = vbr[13].toInt() and 0xFF
      val reserved = LittleEndian.getU16(vbr, 14)
      val numFats = vbr[16].toInt() and 0xFF
      val fat16Sz = LittleEndian.getU16(vbr, 22)
      val fat32Sz = LittleEndian.getU32(vbr, 36)
      val rootCluster = LittleEndian.getU32(vbr, 44)
      val fsType = String(vbr, 82, 8, Charsets.US_ASCII)
      return bps == expectedSectorSize &&
        spc > 0 &&
        reserved > 0 &&
        numFats >= 1 &&
        fat16Sz == 0 &&
        fat32Sz > 0L &&
        rootCluster >= 2L &&
        fsType == "FAT32   "
    }

    private fun splitPath(path: String): List<String> =
      path.replace('\\', '/').split('/').map { it.trim() }.filter { it.isNotEmpty() && it != "." && it != ".." }

    internal fun sanitizeFileName(raw: String): String =
      raw
        .trim()
        .replace(Regex("""[\\/:*?"<>|]"""), "_")
        .trimEnd('.', ' ')
        .take(255)
        .ifBlank { "file.bin" }

    private fun decodeLfnChunk(buf: ByteArray, off: Int): String {
      val chars = CharArray(13)
      var idx = 0
      val offsets = intArrayOf(1, 3, 5, 7, 9, 14, 16, 18, 20, 22, 24, 28, 30)
      for (pos in offsets) {
        val code = LittleEndian.getU16(buf, off + pos)
        if (code == 0x0000 || code == 0xFFFF) break
        chars[idx++] = code.toChar()
      }
      return String(chars, 0, idx)
    }

    internal fun lfnChecksum(shortName11: ByteArray): Int {
      var sum = 0
      for (i in 0 until 11) {
        val oddBit = if ((sum and 1) != 0) 0x80 else 0
        sum = (oddBit + (sum ushr 1) + (shortName11[i].toInt() and 0xFF)) and 0xFF
      }
      return sum
    }

    private fun formatShortName(short11: ByteArray): String {
      val name = String(short11, 0, 8, Charsets.US_ASCII).trimEnd()
      val ext = String(short11, 8, 3, Charsets.US_ASCII).trimEnd()
      return if (ext.isEmpty()) name else "$name.$ext"
    }

    private fun isStrictly83(name: String): Boolean {
      if (name.contains(' ')) return false
      val dot = name.lastIndexOf('.')
      val base = if (dot >= 0) name.substring(0, dot) else name
      val ext = if (dot >= 0) name.substring(dot + 1) else ""
      if (base.isEmpty() || base.length > 8 || ext.length > 3) return false
      val allowed = { c: Char -> c in 'A'..'Z' || c in '0'..'9' || c in "!#\$%&'()-@^_`{}~" }
      return base.all(allowed) && ext.all(allowed)
    }

    internal fun generateUniqueShortName11(longName: String, existingShortNamesUpper: Set<String>): ByteArray {
      fun cleanDosChar(ch: Char): String {
        val up = ch.uppercaseChar()
        return if (up in 'A'..'Z' || up in '0'..'9' || up in "!#\$%&'()-@^_`{}~") {
          up.toString()
        } else {
          "_"
        }
      }

      val trimmed = longName.trimStart('.').trim()
      val dotIdx = trimmed.lastIndexOf('.')
      val rawBase = if (dotIdx > 0) trimmed.substring(0, dotIdx) else trimmed
      val rawExt = if (dotIdx > 0 && dotIdx < trimmed.lastIndex) trimmed.substring(dotIdx + 1) else ""

      val cleanBase =
        rawBase.filter { !it.isWhitespace() && it != '.' }.map { cleanDosChar(it) }.joinToString("")
          .ifBlank { "FILE" }
      val cleanExt =
        rawExt.filter { !it.isWhitespace() && it != '.' }.map { cleanDosChar(it) }.joinToString("")
          .take(3)

      val directCandidate =
        if (cleanBase.length <= 8 && rawBase.none { it.isWhitespace() || it == '.' } && rawExt.none { it.isWhitespace() } && cleanBase == rawBase.uppercase()) {
          if (cleanExt.isEmpty()) cleanBase else "$cleanBase.$cleanExt"
        } else {
          null
        }

      val chosen =
        if (directCandidate != null && directCandidate !in existingShortNamesUpper) {
          directCandidate
        } else {
          var suffixNum = 1
          var result: String
          while (true) {
            val tilde = "~$suffixNum"
            val prefixLen = (8 - tilde.length).coerceAtLeast(1)
            val basePart = cleanBase.take(prefixLen) + tilde
            val cand = if (cleanExt.isEmpty()) basePart else "$basePart.$cleanExt"
            if (cand !in existingShortNamesUpper) {
              result = cand
              break
            }
            suffixNum++
          }
          result
        }

      val out = ByteArray(11) { 0x20 }
      val cDot = chosen.indexOf('.')
      val b = if (cDot >= 0) chosen.substring(0, cDot) else chosen
      val e = if (cDot >= 0) chosen.substring(cDot + 1) else ""
      b.toByteArray(Charsets.US_ASCII).copyInto(out, 0, 0, minOf(b.length, 8))
      e.toByteArray(Charsets.US_ASCII).copyInto(out, 8, 0, minOf(e.length, 3))
      return out
    }

    internal fun buildLfnEntries(longName: String, checksum: Int): List<ByteArray> {
      val units = IntArray(longName.length) { i -> longName[i].code }
      val totalChunks = ceil(units.size / 13.0).toInt().coerceAtLeast(1)
      val out = ArrayList<ByteArray>(totalChunks)
      val offsets = intArrayOf(1, 3, 5, 7, 9, 14, 16, 18, 20, 22, 24, 28, 30)

      for (chunkNum in totalChunks downTo 1) {
        val entry = ByteArray(32)
        val ordByte = if (chunkNum == totalChunks) chunkNum or 0x40 else chunkNum
        entry[0] = ordByte.toByte()
        entry[11] = ATTR_LONG_NAME.toByte()
        entry[12] = 0
        entry[13] = (checksum and 0xFF).toByte()
        entry[26] = 0
        entry[27] = 0

        val startUnit = (chunkNum - 1) * 13
        for (i in 0 until 13) {
          val uIdx = startUnit + i
          val codeUnit =
            when {
              uIdx < units.size -> units[uIdx]
              uIdx == units.size -> 0x0000
              else -> 0xFFFF
            }
          LittleEndian.putU16(entry, offsets[i], codeUnit)
        }
        out.add(entry)
      }
      return out
    }
  }
}
