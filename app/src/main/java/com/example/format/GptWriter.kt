package com.example.format

import java.util.UUID
import java.util.zip.CRC32
import kotlin.random.Random

/**
 * Pure Kotlin UEFI GUID Partition Table (GPT) writer.
 * Writes Protective MBR (LBA 0), Primary GPT Header + 128-entry Array, and Backup GPT Array + Header.
 */
object GptWriter {

  private const val PARTITION_ENTRY_COUNT = 128
  private const val PARTITION_ENTRY_SIZE = 128
  private const val FAT32_MAX_SECTORS = 0xFFFFFFFFL

  // Microsoft Basic Data Partition GUID: EBD0A0A2-B9E5-4433-87C0-68B6B72699C7
  private val BASIC_DATA_TYPE_GUID =
    byteArrayOf(
      0xA2.toByte(), 0xA0.toByte(), 0xD0.toByte(), 0xEB.toByte(),
      0xE5.toByte(), 0xB9.toByte(),
      0x33, 0x44,
      0x87.toByte(), 0xC0.toByte(),
      0x68, 0xB6.toByte(), 0xB7.toByte(), 0x26, 0x99.toByte(), 0xC7.toByte(),
    )

  fun computeLayout(
    totalSectors: Long,
    sectorSizeBytes: Int,
    filesystem: TargetFilesystem,
  ): PartitionLayout {
    require(sectorSizeBytes == 512 || sectorSizeBytes == 4096) {
      "Unsupported physical sector size: $sectorSizeBytes bytes"
    }
    val entryArrayBytes = PARTITION_ENTRY_COUNT * PARTITION_ENTRY_SIZE
    val entryArraySectors = (entryArrayBytes / sectorSizeBytes).toLong()
    val firstUsableLba = maxOf(2048L, (1_048_576L / sectorSizeBytes).toLong())
    val lastUsableLba = totalSectors - 2L - entryArraySectors

    require(lastUsableLba > firstUsableLba + 4096L) {
      "Drive capacity too small for GPT + ${filesystem.title}"
    }

    val rawSectors = (lastUsableLba - firstUsableLba + 1L).coerceAtLeast(1L)
    val partitionSectors =
      if (filesystem == TargetFilesystem.FAT32) {
        minOf(rawSectors, FAT32_MAX_SECTORS)
      } else {
        rawSectors
      }

    return PartitionLayout(
      partitionTable = PartitionTableType.GPT,
      partitionStartLba = firstUsableLba,
      partitionSectors = partitionSectors,
      mbrTypeByte = 0xEE,
      diskSignature = Random.nextLong(1L, 0xFFFFFFFEL),
    )
  }

  suspend fun writeCleanGpt(
    device: BlockDevice,
    layout: PartitionLayout,
    partitionName: String,
    onProgress: suspend (String, Float) -> Unit,
  ) {
    val sectorSize = device.sectorSizeBytes
    val totalSectors = device.totalSectors
    val entryArrayBytes = PARTITION_ENTRY_COUNT * PARTITION_ENTRY_SIZE
    val entryArraySectors = (entryArrayBytes / sectorSize).toLong()
    val backupHeaderLba = totalSectors - 1L
    val backupEntriesLba = backupHeaderLba - entryArraySectors
    val lastUsableLba = backupEntriesLba - 1L

    onProgress("Building Protective MBR & GPT partition entries...", 0.06f)
    val protectiveMbr = buildProtectiveMbr(totalSectors, sectorSize)
    val diskGuid = randomGptGuid()
    val partGuid = randomGptGuid()
    val entryArray = buildPartitionEntryArray(layout, partGuid, partitionName)
    val entriesCrc = crc32(entryArray)

    val primaryHeader =
      buildGptHeader(
        sectorSize = sectorSize,
        myLba = 1L,
        alternateLba = backupHeaderLba,
        firstUsableLba = layout.partitionStartLba,
        lastUsableLba = lastUsableLba,
        diskGuid = diskGuid,
        partitionEntryLba = 2L,
        entriesCrc32 = entriesCrc,
      )
    val backupHeader =
      buildGptHeader(
        sectorSize = sectorSize,
        myLba = backupHeaderLba,
        alternateLba = 1L,
        firstUsableLba = layout.partitionStartLba,
        lastUsableLba = lastUsableLba,
        diskGuid = diskGuid,
        partitionEntryLba = backupEntriesLba,
        entriesCrc32 = entriesCrc,
      )

    onProgress("Writing Primary & Backup GPT tables...", 0.14f)
    device.writeSectors(0L, protectiveMbr)
    device.writeSectors(1L, primaryHeader)
    device.writeSectors(2L, entryArray)

    // Clear gap up to partitionStartLba if any stale boot/partition remnants remain
    val clearFrom = 2L + entryArraySectors
    val gapSectors = (layout.partitionStartLba - clearFrom).toInt()
    if (gapSectors > 0) {
      val maxZeroBatch = 128
      var offset = 0
      while (offset < gapSectors) {
        val batch = minOf(maxZeroBatch, gapSectors - offset)
        device.writeSectors(clearFrom + offset, ByteArray(batch * sectorSize))
        offset += batch
      }
    }

    device.writeSectors(backupEntriesLba, entryArray)
    device.writeSectors(backupHeaderLba, backupHeader)
  }

  private fun buildProtectiveMbr(totalSectors: Long, sectorSizeBytes: Int): ByteArray {
    val sector = ByteArray(sectorSizeBytes)
    val p0 = 0x1BE
    sector[p0] = 0x00
    sector[p0 + 1] = 0x00
    sector[p0 + 2] = 0x02
    sector[p0 + 3] = 0x00
    sector[p0 + 4] = 0xEE.toByte()
    sector[p0 + 5] = 0xFF.toByte()
    sector[p0 + 6] = 0xFF.toByte()
    sector[p0 + 7] = 0xFF.toByte()
    LittleEndian.putU32(sector, p0 + 8, 1L)
    LittleEndian.putU32(sector, p0 + 12, minOf(totalSectors - 1L, 0xFFFFFFFFL))
    sector[510] = 0x55
    sector[511] = 0xAA.toByte()
    return sector
  }

  private fun buildPartitionEntryArray(
    layout: PartitionLayout,
    uniquePartGuid: ByteArray,
    partitionName: String,
  ): ByteArray {
    val array = ByteArray(PARTITION_ENTRY_COUNT * PARTITION_ENTRY_SIZE)
    BASIC_DATA_TYPE_GUID.copyInto(array, 0)
    uniquePartGuid.copyInto(array, 16)
    LittleEndian.putU64(array, 32, layout.partitionStartLba)
    LittleEndian.putU64(array, 40, layout.partitionStartLba + layout.partitionSectors - 1L)
    LittleEndian.putU64(array, 48, 0L)
    val cleanName = partitionName.ifBlank { "Basic data partition" }.take(36)
    val nameBytes = LittleEndian.utf16LeBytes(cleanName)
    nameBytes.copyInto(array, 56, 0, minOf(nameBytes.size, 72))
    return array
  }

  private fun buildGptHeader(
    sectorSize: Int,
    myLba: Long,
    alternateLba: Long,
    firstUsableLba: Long,
    lastUsableLba: Long,
    diskGuid: ByteArray,
    partitionEntryLba: Long,
    entriesCrc32: Long,
  ): ByteArray {
    val header = ByteArray(sectorSize)
    LittleEndian.asciiBytes("EFI PART", 8).copyInto(header, 0x00)
    LittleEndian.putU32(header, 0x08, 0x00010000L) // Revision 1.0
    LittleEndian.putU32(header, 0x0C, 92L) // Header size
    LittleEndian.putU32(header, 0x10, 0L) // CRC placeholder
    LittleEndian.putU32(header, 0x14, 0L)
    LittleEndian.putU64(header, 0x18, myLba)
    LittleEndian.putU64(header, 0x20, alternateLba)
    LittleEndian.putU64(header, 0x28, firstUsableLba)
    LittleEndian.putU64(header, 0x30, lastUsableLba)
    diskGuid.copyInto(header, 0x38)
    LittleEndian.putU64(header, 0x48, partitionEntryLba)
    LittleEndian.putU32(header, 0x50, PARTITION_ENTRY_COUNT.toLong())
    LittleEndian.putU32(header, 0x54, PARTITION_ENTRY_SIZE.toLong())
    LittleEndian.putU32(header, 0x58, entriesCrc32)

    val headerCrc = crc32(header, 0, 92)
    LittleEndian.putU32(header, 0x10, headerCrc)
    return header
  }

  private fun randomGptGuid(): ByteArray {
    val uuid = UUID.randomUUID()
    val msb = uuid.mostSignificantBits
    val lsb = uuid.leastSignificantBits
    val out = ByteArray(16)
    // TimeLow (u32 LE)
    LittleEndian.putU32(out, 0, (msb ushr 32) and 0xFFFFFFFFL)
    // TimeMid (u16 LE)
    LittleEndian.putU16(out, 4, ((msb ushr 16) and 0xFFFFL).toInt())
    // TimeHiAndVersion (u16 LE)
    LittleEndian.putU16(out, 6, (msb and 0xFFFFL).toInt())
    // ClockSeq + Node (8 bytes BE)
    for (i in 0 until 8) {
      out[8 + i] = ((lsb ushr ((7 - i) * 8)) and 0xFFL).toByte()
    }
    return out
  }

  internal fun crc32(data: ByteArray, offset: Int = 0, len: Int = data.size): Long {
    val crc = CRC32()
    crc.update(data, offset, len)
    return crc.value and 0xFFFFFFFFL
  }
}
