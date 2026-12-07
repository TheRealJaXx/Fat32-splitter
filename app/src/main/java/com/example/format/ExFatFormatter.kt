package com.example.format

import kotlin.random.Random

/**
 * Pure Kotlin Microsoft exFAT Quick Formatter for MBR and GPT partitions.
 * Writes Main + Backup 12-sector Boot Regions with exact VBR checksum, FAT table,
 * Cluster Allocation Bitmap (0x81), 65,536-entry Unicode Up-case Table (0x82),
 * and Root Directory with optional Volume Label (0x83).
 */
object ExFatFormatter {

  private const val BOOT_REGION_SECTORS = 12
  private const val FAT_OFFSET_SECTORS = 24L
  private const val FIRST_CLUSTER = 2L
  private const val UPCASE_ENTRY_COUNT = 65536
  private const val UPCASE_BYTES = UPCASE_ENTRY_COUNT * 2L

  fun sanitizeVolumeLabel(raw: String): String =
    raw
      .filter { it >= ' ' && it != '\\' && it != '/' && it != ':' && it != '*' && it != '?' && it != '"' && it != '<' && it != '>' && it != '|' }
      .trim()
      .take(11)
      .ifBlank { "PS2USB" }

  suspend fun format(
    device: BlockDevice,
    layout: PartitionLayout,
    volumeLabel: String,
    requestedClusterBytes: Int,
    onProgress: suspend (String, Float) -> Unit,
  ) {
    val sectorSize = device.sectorSizeBytes
    val bytesPerSectorShift = log2Exact(sectorSize)
    val maxClusterBytes = 32 * 1024 * 1024 // exFAT spec max cluster size = 32 MiB
    val clusterBytes =
      nearestPowerOfTwo(requestedClusterBytes.coerceIn(maxOf(sectorSize, 4096), maxClusterBytes))
    val spc = (clusterBytes / sectorSize).coerceAtLeast(1)
    val sectorsPerClusterShift = log2Exact(spc)

    val partStart = layout.partitionStartLba
    val partSectors = layout.partitionSectors

    // Compute aligned FAT length, ClusterHeapOffset, and ClusterCount iteratively
    var fatLength = 1L
    var clusterHeapOffset = alignUp(FAT_OFFSET_SECTORS + fatLength, spc.toLong())
    var clusterCount = ((partSectors - clusterHeapOffset) / spc).coerceAtLeast(0L)
    repeat(6) {
      val fatBytes = (clusterCount + 2L) * 4L
      fatLength = ((fatBytes + sectorSize - 1L) / sectorSize).coerceAtLeast(1L)
      clusterHeapOffset = alignUp(FAT_OFFSET_SECTORS + fatLength, spc.toLong())
      clusterCount = ((partSectors - clusterHeapOffset) / spc).coerceAtLeast(0L)
    }

    require(clusterCount >= 16L) {
      "Partition too small for exFAT ($clusterCount clusters)"
    }
    require(clusterCount <= 0xFFFFFFF5L) {
      "Cluster count exceeds exFAT 32-bit limit; pick a larger cluster size"
    }

    val cleanLabel = sanitizeVolumeLabel(volumeLabel)
    val serial = Random.nextLong(1L, 0xFFFFFFFEL)

    val bitmapBytes = ((clusterCount + 7L) / 8L).toLong()
    val bitmapClusters = ((bitmapBytes + clusterBytes - 1L) / clusterBytes).coerceAtLeast(1L)
    val bitmapCluster = FIRST_CLUSTER

    val upCaseClusters = ((UPCASE_BYTES + clusterBytes - 1L) / clusterBytes).coerceAtLeast(1L)
    val upCaseCluster = bitmapCluster + bitmapClusters

    val rootDirClusters = 1L
    val rootDirCluster = upCaseCluster + upCaseClusters
    val totalAllocatedClusters = bitmapClusters + upCaseClusters + rootDirClusters

    require(totalAllocatedClusters <= clusterCount) {
      "Partition too small to hold exFAT metadata"
    }

    val percentInUse = ((totalAllocatedClusters * 100L) / clusterCount).toInt().coerceIn(0, 100)

    onProgress("Building exFAT Boot Region & VBR Checksum...", 0.22f)
    val bootRegion =
      buildBootRegion(
        sectorSize = sectorSize,
        bytesPerSectorShift = bytesPerSectorShift,
        sectorsPerClusterShift = sectorsPerClusterShift,
        partitionOffset = partStart,
        volumeLength = partSectors,
        fatOffset = FAT_OFFSET_SECTORS,
        fatLength = fatLength,
        clusterHeapOffset = clusterHeapOffset,
        clusterCount = clusterCount,
        rootDirFirstCluster = rootDirCluster,
        serial = serial,
        percentInUse = percentInUse,
      )
    // Main Boot Region (0..11) and Backup Boot Region (12..23)
    device.writeSectors(partStart, bootRegion)
    device.writeSectors(partStart + BOOT_REGION_SECTORS.toLong(), bootRegion)

    // Write FAT table + clear alignment padding between FAT end and ClusterHeapOffset
    onProgress("Initializing exFAT FAT table...", 0.35f)
    val fatStartLba = partStart + FAT_OFFSET_SECTORS
    val preHeapTotalSectors = clusterHeapOffset - FAT_OFFSET_SECTORS
    val zeroBatchSectors = 256
    val zeroBuf = ByteArray(zeroBatchSectors * sectorSize)
    var writtenSectors = 0L
    while (writtenSectors < preHeapTotalSectors) {
      val count = minOf(zeroBatchSectors.toLong(), preHeapTotalSectors - writtenSectors).toInt()
      val payload = if (count == zeroBatchSectors) zeroBuf else ByteArray(count * sectorSize)
      device.writeSectors(fatStartLba + writtenSectors, payload)
      writtenSectors += count
      val pct = 0.35f + 0.30f * (writtenSectors.toFloat() / preHeapTotalSectors.toFloat())
      onProgress("Zeroing exFAT allocation table...", pct.coerceIn(0.35f, 0.65f))
    }

    // Write FAT entries for Cluster 0..1 and metadata cluster chains
    val fatHeadSectors = (((2L + totalAllocatedClusters) * 4L + sectorSize - 1L) / sectorSize).toInt()
    val fatHead = ByteArray(fatHeadSectors * sectorSize)
    LittleEndian.putU32(fatHead, 0, 0xFFFFFFF8L)
    LittleEndian.putU32(fatHead, 4, 0xFFFFFFFFL)
    writeContiguousFatChain(fatHead, bitmapCluster, bitmapClusters)
    writeContiguousFatChain(fatHead, upCaseCluster, upCaseClusters)
    writeContiguousFatChain(fatHead, rootDirCluster, rootDirClusters)
    writeChunked(device, fatStartLba, fatHead, sectorSize)

    // Cluster Allocation Bitmap
    onProgress("Writing exFAT Allocation Bitmap...", 0.72f)
    val bitmapArea = ByteArray((bitmapClusters * clusterBytes).toInt())
    for (idx in 0L until totalAllocatedClusters) {
      val byteIdx = (idx / 8L).toInt()
      val bitIdx = (idx % 8L).toInt()
      bitmapArea[byteIdx] = (bitmapArea[byteIdx].toInt() or (1 shl bitIdx)).toByte()
    }
    writeChunked(device, clusterLba(partStart, clusterHeapOffset, spc, bitmapCluster), bitmapArea, sectorSize)

    // Unicode Up-case Table
    onProgress("Writing exFAT Unicode Up-case Table...", 0.84f)
    val upCaseTable = buildUpCaseTable()
    val upCaseChecksum = computeChecksum(upCaseTable, 0, upCaseTable.size)
    val upCaseArea = ByteArray((upCaseClusters * clusterBytes).toInt())
    upCaseTable.copyInto(upCaseArea, 0)
    writeChunked(device, clusterLba(partStart, clusterHeapOffset, spc, upCaseCluster), upCaseArea, sectorSize)

    // Root Directory
    onProgress("Writing exFAT Root Directory...", 0.93f)
    val rootDirArea = ByteArray((rootDirClusters * clusterBytes).toInt())
    var entryOff = 0

    // Volume Label Directory Entry (0x83)
    rootDirArea[entryOff] = 0x83.toByte()
    rootDirArea[entryOff + 1] = cleanLabel.length.toByte()
    val labelBytes = LittleEndian.utf16LeBytes(cleanLabel)
    labelBytes.copyInto(rootDirArea, entryOff + 2, 0, minOf(labelBytes.size, 22))
    entryOff += 32

    // Allocation Bitmap Directory Entry (0x81)
    rootDirArea[entryOff] = 0x81.toByte()
    rootDirArea[entryOff + 1] = 0x00 // First bitmap
    LittleEndian.putU32(rootDirArea, entryOff + 20, bitmapCluster)
    LittleEndian.putU64(rootDirArea, entryOff + 24, bitmapBytes)
    entryOff += 32

    // Up-case Table Directory Entry (0x82)
    rootDirArea[entryOff] = 0x82.toByte()
    LittleEndian.putU32(rootDirArea, entryOff + 4, upCaseChecksum)
    LittleEndian.putU32(rootDirArea, entryOff + 20, upCaseCluster)
    LittleEndian.putU64(rootDirArea, entryOff + 24, UPCASE_BYTES)

    writeChunked(device, clusterLba(partStart, clusterHeapOffset, spc, rootDirCluster), rootDirArea, sectorSize)

    onProgress("Flushing USB cache...", 0.98f)
    device.syncCache()
  }

  private fun clusterLba(
    partStart: Long,
    clusterHeapOffset: Long,
    spc: Int,
    clusterNum: Long,
  ): Long = partStart + clusterHeapOffset + (clusterNum - FIRST_CLUSTER) * spc.toLong()

  private fun writeContiguousFatChain(fat: ByteArray, startCluster: Long, count: Long) {
    for (i in 0L until count) {
      val c = startCluster + i
      val next = if (i == count - 1L) 0xFFFFFFFFL else c + 1L
      LittleEndian.putU32(fat, (c * 4L).toInt(), next)
    }
  }

  private fun buildBootRegion(
    sectorSize: Int,
    bytesPerSectorShift: Int,
    sectorsPerClusterShift: Int,
    partitionOffset: Long,
    volumeLength: Long,
    fatOffset: Long,
    fatLength: Long,
    clusterHeapOffset: Long,
    clusterCount: Long,
    rootDirFirstCluster: Long,
    serial: Long,
    percentInUse: Int,
  ): ByteArray {
    val region = ByteArray(BOOT_REGION_SECTORS * sectorSize)

    // Sector 0: Main Boot Sector
    region[0x00] = 0xEB.toByte()
    region[0x01] = 0x76
    region[0x02] = 0x90.toByte()
    LittleEndian.asciiBytes("EXFAT   ", 8).copyInto(region, 0x03)
    LittleEndian.putU64(region, 0x40, partitionOffset)
    LittleEndian.putU64(region, 0x48, volumeLength)
    LittleEndian.putU32(region, 0x50, fatOffset)
    LittleEndian.putU32(region, 0x54, fatLength)
    LittleEndian.putU32(region, 0x58, clusterHeapOffset)
    LittleEndian.putU32(region, 0x5C, clusterCount)
    LittleEndian.putU32(region, 0x60, rootDirFirstCluster)
    LittleEndian.putU32(region, 0x64, serial)
    LittleEndian.putU16(region, 0x68, 0x0100) // Revision 1.00
    LittleEndian.putU16(region, 0x6A, 0x0000) // Clean VolumeFlags
    region[0x6C] = bytesPerSectorShift.toByte()
    region[0x6D] = sectorsPerClusterShift.toByte()
    region[0x6E] = 1 // NumberOfFats = 1
    region[0x6F] = 0x80.toByte()
    region[0x70] = percentInUse.toByte()
    region[510] = 0x55
    region[511] = 0xAA.toByte()

    // Sectors 1..8: Extended Boot Sectors with 0xAA550000 at last 4 bytes of each sector
    for (sec in 1..8) {
      val extEnd = sec * sectorSize + sectorSize - 4
      LittleEndian.putU32(region, extEnd, 0xAA550000L)
    }

    // Sector 9 (OEM Params) & Sector 10 (Reserved) are zeros
    // Sector 11: Boot Checksum repeated across the entire sector
    val checksum = computeBootChecksum(region, sectorSize)
    val checksumSecStart = 11 * sectorSize
    for (off in 0 until sectorSize step 4) {
      LittleEndian.putU32(region, checksumSecStart + off, checksum)
    }
    return region
  }

  internal fun computeBootChecksum(region: ByteArray, sectorSize: Int): Long {
    var checksum = 0L
    val len = 11 * sectorSize
    for (i in 0 until len) {
      if (i == 106 || i == 107 || i == 112) continue
      val b = region[i].toLong() and 0xFFL
      val highBit = if ((checksum and 1L) != 0L) 0x80000000L else 0L
      checksum = (highBit + (checksum ushr 1) + b) and 0xFFFFFFFFL
    }
    return checksum
  }

  internal fun computeChecksum(data: ByteArray, offset: Int = 0, len: Int = data.size): Long {
    var checksum = 0L
    for (i in offset until (offset + len)) {
      val b = data[i].toLong() and 0xFFL
      val highBit = if ((checksum and 1L) != 0L) 0x80000000L else 0L
      checksum = (highBit + (checksum ushr 1) + b) and 0xFFFFFFFFL
    }
    return checksum
  }

  private fun buildUpCaseTable(): ByteArray {
    val table = ByteArray(UPCASE_BYTES.toInt())
    for (cp in 0 until UPCASE_ENTRY_COUNT) {
      val up = cp.toChar().uppercaseChar().code
      LittleEndian.putU16(table, cp * 2, up)
    }
    return table
  }

  private suspend fun writeChunked(
    device: BlockDevice,
    startLba: Long,
    data: ByteArray,
    sectorSize: Int,
  ) {
    val maxChunkBytes = 64 * 1024
    var offset = 0
    while (offset < data.size) {
      val len = minOf(maxChunkBytes, data.size - offset)
      val slice = data.copyOfRange(offset, offset + len)
      device.writeSectors(startLba + (offset / sectorSize), slice)
      offset += len
    }
  }

  private fun alignUp(value: Long, alignment: Long): Long =
    ((value + alignment - 1L) / alignment) * alignment

  private fun nearestPowerOfTwo(v: Int): Int {
    var p = 1
    while (p < v && p < (1 shl 25)) p = p shl 1
    return p
  }

  private fun log2Exact(v: Int): Int {
    var shift = 0
    var cur = 1
    while (cur < v) {
      cur = cur shl 1
      shift++
    }
    return shift
  }
}
