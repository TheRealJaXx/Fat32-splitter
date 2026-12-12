package com.example.format

import kotlin.random.Random

/**
 * Pure Kotlin Master Boot Record (MBR) partition table reader & writer.
 * Required by PS2 FreeMcBoot (FMCB), uLaunchELF/wLaunchELF (`mass:/`), and classic OPL USB drivers,
 * and cleans out stale primary/backup GPT signatures so Android, Windows, and PS2 mount cleanly.
 */
object MbrWriter {

  private const val PARTITION_TABLE_OFFSET = 0x1BE
  private const val MBR_MAX_SECTORS = 0xFFFFFFFFL

  fun inspectPartitionScheme(sector0: ByteArray, sector1: ByteArray?): PartitionScheme {
    if (sector1 != null && sector1.size >= 8) {
      val efiSig = String(sector1, 0, 8, Charsets.US_ASCII)
      if (efiSig == "EFI PART") return PartitionScheme.GPT
    }

    if (sector0.size < 512) return PartitionScheme.UNKNOWN
    val sig0 = sector0[510].toInt() and 0xFF
    val sig1 = sector0[511].toInt() and 0xFF
    if (sig0 != 0x55 || sig1 != 0xAA) return PartitionScheme.RAW_OR_EMPTY

    var hasPartition = false
    for (slot in 0 until 4) {
      val entryOffset = PARTITION_TABLE_OFFSET + slot * 16
      val type = sector0[entryOffset + 4].toInt() and 0xFF
      val sectorCount = LittleEndian.getU32(sector0, entryOffset + 12)
      if (type == 0xEE && sectorCount > 0L) return PartitionScheme.GPT
      if (type != 0x00 && sectorCount > 0L) hasPartition = true
    }
    return if (hasPartition) PartitionScheme.MBR else PartitionScheme.RAW_OR_EMPTY
  }

  fun computeLayout(
    totalSectors: Long,
    sectorSizeBytes: Int,
    filesystem: TargetFilesystem,
  ): PartitionLayout {
    require(sectorSizeBytes == 512 || sectorSizeBytes == 4096) {
      "Unsupported physical sector size: $sectorSizeBytes bytes"
    }
    val startLba = maxOf(2048L, (1_048_576L / sectorSizeBytes).toLong())
    require(totalSectors > startLba + 4096L) {
      "Drive capacity too small for MBR + ${filesystem.title}"
    }

    val rawSectors = (totalSectors - startLba).coerceAtLeast(1L)
    val partitionSectors = minOf(rawSectors, MBR_MAX_SECTORS)

    return PartitionLayout(
      partitionTable = PartitionTableType.MBR,
      partitionStartLba = startLba,
      partitionSectors = partitionSectors,
      mbrTypeByte = filesystem.mbrTypeByte,
      diskSignature = Random.nextLong(1L, 0xFFFFFFFEL),
    )
  }

  suspend fun writeCleanMbr(
    device: BlockDevice,
    layout: PartitionLayout,
    onProgress: suspend (String, Float) -> Unit,
  ) {
    val sectorSize = device.sectorSizeBytes
    val totalSectors = device.totalSectors

    onProgress("Building Master Boot Record (MBR) & cleaning old headers...", 0.08f)
    val mbrSector = buildMbrSector(layout)
    device.writeSectors(0L, mbrSector)

    // Erase any leftover primary GPT header & partition entry array (LBA 1..33 or up to startLba)
    val clearBeforeStart = minOf(33L, layout.partitionStartLba - 1L)
    if (clearBeforeStart >= 1L) {
      val zeroPrimary = ByteArray(clearBeforeStart.toInt() * sectorSize)
      device.writeSectors(1L, zeroPrimary)
    }

    // Erase any leftover backup GPT entries & header at the end of the disk so Linux/Android/OS
    // never detects phantom "EFI PART" signatures on a drive converted from GPT to MBR.
    val tailStart = maxOf(layout.partitionStartLba, totalSectors - 34L)
    if (tailStart < totalSectors) {
      val tailCount = (totalSectors - tailStart).toInt()
      if (tailCount in 1..64) {
        device.writeSectors(tailStart, ByteArray(tailCount * sectorSize))
      }
    }
  }

  internal fun buildMbrSector(layout: PartitionLayout): ByteArray {
    val sector = ByteArray(512)
    // Optional Windows/Linux NT disk signature (4 bytes at 0x1B8)
    LittleEndian.putU32(sector, 0x1B8, layout.diskSignature)

    val p0 = PARTITION_TABLE_OFFSET
    sector[p0] = 0x00 // Non-bootable data partition
    val startChs = lbaToChsBytes(layout.partitionStartLba)
    sector[p0 + 1] = startChs[0]
    sector[p0 + 2] = startChs[1]
    sector[p0 + 3] = startChs[2]
    sector[p0 + 4] = (layout.mbrTypeByte and 0xFF).toByte()
    val endLba = (layout.partitionStartLba + layout.partitionSectors - 1L).coerceAtLeast(layout.partitionStartLba)
    val endChs = lbaToChsBytes(endLba)
    sector[p0 + 5] = endChs[0]
    sector[p0 + 6] = endChs[1]
    sector[p0 + 7] = endChs[2]
    LittleEndian.putU32(sector, p0 + 8, layout.partitionStartLba)
    LittleEndian.putU32(sector, p0 + 12, layout.partitionSectors)

    sector[510] = 0x55
    sector[511] = 0xAA.toByte()
    return sector
  }

  private fun lbaToChsBytes(lba: Long): ByteArray {
    val heads = 255L
    val sectorsPerTrack = 63L
    val maxChsLba = 1024L * heads * sectorsPerTrack - 1L
    if (lba >= maxChsLba) {
      return byteArrayOf(0xFE.toByte(), 0xFF.toByte(), 0xFF.toByte())
    }
    val cylinder = (lba / (heads * sectorsPerTrack)).toInt().coerceIn(0, 1023)
    val temp = lba % (heads * sectorsPerTrack)
    val head = (temp / sectorsPerTrack).toInt().coerceIn(0, 254)
    val sector = ((temp % sectorsPerTrack) + 1L).toInt().coerceIn(1, 63)

    val byte0 = head.toByte()
    val byte1 = (((cylinder ushr 2) and 0xC0) or (sector and 0x3F)).toByte()
    val byte2 = (cylinder and 0xFF).toByte()
    return byteArrayOf(byte0, byte1, byte2)
  }
}
