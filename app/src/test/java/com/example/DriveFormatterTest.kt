package com.example

import com.example.format.BlockDevice
import com.example.format.DriveFormatCoordinator
import com.example.format.ExFatFormatter
import com.example.format.GptWriter
import com.example.format.LittleEndian
import com.example.format.MbrWriter
import com.example.format.NtfsFormatter
import com.example.format.PartitionScheme
import com.example.format.PartitionTableType
import com.example.format.TargetFilesystem
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private class SparseMemoryBlockDevice(
  override val sectorSizeBytes: Int = 512,
  override val totalSectors: Long = 1_048_576L, // 512 MiB
) : BlockDevice {
  private val sectors = HashMap<Long, ByteArray>()

  override suspend fun readSectors(startLba: Long, sectorCount: Int): ByteArray {
    val out = ByteArray(sectorCount * sectorSizeBytes)
    for (i in 0 until sectorCount) {
      val s = sectors[startLba + i.toLong()]
      if (s != null) {
        s.copyInto(out, i * sectorSizeBytes)
      }
    }
    return out
  }

  override suspend fun writeSectors(startLba: Long, data: ByteArray) {
    require(data.size % sectorSizeBytes == 0)
    val count = data.size / sectorSizeBytes
    for (i in 0 until count) {
      sectors[startLba + i.toLong()] =
        data.copyOfRange(i * sectorSizeBytes, (i + 1) * sectorSizeBytes)
    }
  }

  override suspend fun syncCache() {}

  override fun close() {}
}

class DriveFormatterTest {

  @Test
  fun formatMbrDriveToGptNtfsReplacesMbrAndWritesValidNtfsStructures() = runTest {
    val dev = SparseMemoryBlockDevice(sectorSizeBytes = 512, totalSectors = 1_048_576L)

    // Pre-seed a legacy MBR table at sector 0 to verify GPT writer cleanly replaces it
    val legacyMbr = ByteArray(512)
    legacyMbr[0x1BE + 4] = 0x0C
    LittleEndian.putU32(legacyMbr, 0x1BE + 8, 2048L)
    LittleEndian.putU32(legacyMbr, 0x1BE + 12, dev.totalSectors - 2048L)
    legacyMbr[510] = 0x55
    legacyMbr[511] = 0xAA.toByte()
    dev.writeSectors(0L, legacyMbr)

    assertEquals(PartitionScheme.MBR, MbrWriter.inspectPartitionScheme(dev.readSectors(0, 1), dev.readSectors(1, 1)))

    val completed =
      DriveFormatCoordinator.formatBlockDevice(
        device = dev,
        deviceTitle = "Test USB 512MB",
        partitionTable = PartitionTableType.GPT,
        filesystem = TargetFilesystem.NTFS,
        volumeLabel = "PS2GAMES",
        clusterSizeBytes = 4096,
        onProgress = { _, _ -> },
      )

    assertEquals("PS2GAMES", completed.volumeLabel)
    assertEquals(PartitionTableType.GPT, completed.partitionTable)
    assertEquals(2048L, completed.partitionStartLba)

    // Verify Protective MBR + Primary/Backup GPT headers
    val sec0 = dev.readSectors(0L, 1)
    val sec1 = dev.readSectors(1L, 1)
    val tailSec = dev.readSectors(dev.totalSectors - 1L, 1)
    assertEquals(PartitionScheme.GPT, MbrWriter.inspectPartitionScheme(sec0, sec1))
    assertEquals(0xEE, sec0[0x1BE + 4].toInt() and 0xFF)
    assertEquals("EFI PART", String(sec1, 0, 8, Charsets.US_ASCII))
    assertEquals("EFI PART", String(tailSec, 0, 8, Charsets.US_ASCII))

    // Verify NTFS Boot Sector and Backup Boot Sector
    val ntfsBoot = dev.readSectors(completed.partitionStartLba, 1)
    val ntfsBackupBoot =
      dev.readSectors(completed.partitionStartLba + completed.partitionSectors - 1L, 1)
    assertEquals("NTFS    ", String(ntfsBoot, 3, 8, Charsets.US_ASCII))
    assertEquals(512, LittleEndian.getU16(ntfsBoot, 0x0B))
    assertEquals(8, ntfsBoot[0x0D].toInt() and 0xFF)
    assertEquals(0x00800080L, LittleEndian.getU32(ntfsBoot, 0x24))
    assertEquals(1, ntfsBoot[0x44].toInt())
    assertEquals(completed.partitionSectors - 1L, LittleEndian.getU64(ntfsBoot, 0x28))
    assertArrayEquals(ntfsBoot, ntfsBackupBoot)

    // Verify $MFT and $MFTMirr match on records 0..3 and carry "FILE" magic + USA fixup
    val mftCluster = LittleEndian.getU64(ntfsBoot, 0x30)
    val mftMirrCluster = LittleEndian.getU64(ntfsBoot, 0x38)
    val spc = ntfsBoot[0x0D].toInt() and 0xFF
    val mftHead = dev.readSectors(completed.partitionStartLba + mftCluster * spc, 8)
    val mftMirr = dev.readSectors(completed.partitionStartLba + mftMirrCluster * spc, 8)
    assertEquals("FILE", String(mftHead, 0, 4, Charsets.US_ASCII))
    assertEquals("FILE", String(mftHead, 1024, 4, Charsets.US_ASCII))
    assertEquals(1, LittleEndian.getU16(mftHead, 510)) // USA fixup applied at end of sector 0
    assertArrayEquals(mftHead, mftMirr)

    // Verify MFT record 9 ($Secure) has $SDH (0x12) before $SII (0x10) and non-resident $SDS
    val mftAll = dev.readSectors(completed.partitionStartLba + mftCluster * spc, 48)
    val secureRec = undoUsaFixup(mftAll.copyOfRange(9 * 1024, 10 * 1024))
    assertEquals("FILE", String(secureRec, 0, 4, Charsets.US_ASCII))
    val attrs = parseMftAttributes(secureRec)
    val indexRoots = attrs.filter { it.type == 0x90 }
    assertEquals(listOf("\$SDH", "\$SII"), indexRoots.map { it.name })
    assertEquals(0x12L, LittleEndian.getU32(secureRec, indexRoots[0].bodyOffset + 4))
    assertEquals(0x10L, LittleEndian.getU32(secureRec, indexRoots[1].bodyOffset + 4))

    // Verify $Bitmap marks boot, MFT, and $SDS clusters allocated
    val rec6 = undoUsaFixup(mftAll.copyOfRange(6 * 1024, 7 * 1024))
    val bitmapAttr = parseMftAttributes(rec6).first { it.type == 0x80 }
    val bitmapFirstCluster = decodeFirstRunStartCluster(rec6, bitmapAttr.runOffset)
    val bitmapSector =
      dev.readSectors(completed.partitionStartLba + bitmapFirstCluster * spc, 1)
    assertTrue((bitmapSector[0].toInt() and 0x01) != 0) // Cluster 0 ($Boot) allocated

    val sdsAttr = attrs.first { it.type == 0x80 && it.name == "\$SDS" }
    val sdsStartCluster = decodeFirstRunStartCluster(secureRec, sdsAttr.runOffset)
    val sdsByteIdx = (sdsStartCluster / 8L).toInt()
    val sdsBitMask = 1 shl (sdsStartCluster % 8L).toInt()
    assertTrue((bitmapSector[sdsByteIdx].toInt() and sdsBitMask) != 0)

    // Verify $SDS primary (0x0) and mirror (0x40000) security descriptor entries
    val sdsPrimarySec =
      dev.readSectors(completed.partitionStartLba + sdsStartCluster * spc, 1)
    val sdsMirrorSec =
      dev.readSectors(
        completed.partitionStartLba + sdsStartCluster * spc + (0x40000L / 512L),
        1,
      )
    assertEquals(256L, LittleEndian.getU32(sdsPrimarySec, 4))
    assertEquals(0L, LittleEndian.getU64(sdsPrimarySec, 8))
    assertEquals(256L, LittleEndian.getU32(sdsMirrorSec, 4))
    assertEquals(0x40000L, LittleEndian.getU64(sdsMirrorSec, 8))
    assertEquals(LittleEndian.getU32(sdsPrimarySec, 0), LittleEndian.getU32(sdsMirrorSec, 0))
  }

  @Test
  fun formatNtfsWith64KClustersEncodes4KIndexBlockSize() = runTest {
    val dev = SparseMemoryBlockDevice(sectorSizeBytes = 512, totalSectors = 2_097_152L) // 1 GiB
    val completed =
      DriveFormatCoordinator.formatBlockDevice(
        device = dev,
        deviceTitle = "Test USB 1GB",
        partitionTable = PartitionTableType.GPT,
        filesystem = TargetFilesystem.NTFS,
        volumeLabel = "PS2BIG",
        clusterSizeBytes = 65536,
        onProgress = { _, _ -> },
      )
    val ntfsBoot = dev.readSectors(completed.partitionStartLba, 1)
    assertEquals(128, ntfsBoot[0x0D].toInt() and 0xFF) // 65536 / 512
    assertEquals(-12, ntfsBoot[0x44].toInt()) // 2^12 = 4096-byte INDX blocks
  }

  @Test
  fun formatDriveToGptFat32WritesValidGptBpbFsInfoAndFatTables() = runTest {
    val dev = SparseMemoryBlockDevice(sectorSizeBytes = 512, totalSectors = 1_048_576L)

    val completed =
      DriveFormatCoordinator.formatBlockDevice(
        device = dev,
        deviceTitle = "Test USB GPT FAT32",
        partitionTable = PartitionTableType.GPT,
        filesystem = TargetFilesystem.FAT32,
        volumeLabel = "ps2_fat32!",
        clusterSizeBytes = 4096,
        onProgress = { _, _ -> },
      )

    assertEquals("GPT + FAT32", completed.formatComboLabel)
    assertEquals("PS2_FAT32", completed.volumeLabel)
    val sec0 = dev.readSectors(0L, 1)
    val sec1 = dev.readSectors(1L, 1)
    assertEquals(PartitionScheme.GPT, MbrWriter.inspectPartitionScheme(sec0, sec1))
    assertEquals(0xEE, sec0[0x1BE + 4].toInt() and 0xFF)

    val vbr = dev.readSectors(completed.partitionStartLba, 1)
    val backupVbr = dev.readSectors(completed.partitionStartLba + 6L, 1)
    assertEquals("MSDOS5.0", String(vbr, 3, 8, Charsets.US_ASCII))
    assertEquals("FAT32   ", String(vbr, 82, 8, Charsets.US_ASCII))
    assertArrayEquals(vbr, backupVbr)

    val fsInfo = dev.readSectors(completed.partitionStartLba + 1L, 1)
    assertEquals(0x41615252L, LittleEndian.getU32(fsInfo, 0))
    assertEquals(0x61417272L, LittleEndian.getU32(fsInfo, 484))
    assertEquals(0xAA550000L, LittleEndian.getU32(fsInfo, 508))

    val fat1Sec0 = dev.readSectors(completed.partitionStartLba + 32L, 1)
    assertEquals(0x0FFFFFF8L, LittleEndian.getU32(fat1Sec0, 0))
    assertEquals(0x0FFFFFFFL, LittleEndian.getU32(fat1Sec0, 4))
    assertEquals(0x0FFFFFFFL, LittleEndian.getU32(fat1Sec0, 8))

    val fatSize = LittleEndian.getU32(vbr, 36)
    val rootDirSec0 = dev.readSectors(completed.partitionStartLba + 32L + 2L * fatSize, 1)
    assertEquals(0x08, rootDirSec0[11].toInt() and 0xFF)
    assertEquals(0x5821, LittleEndian.getU16(rootDirSec0, 24))
  }

  @Test
  fun formatDriveToGptExFatWritesValidGptBootChecksumBitmapUpCaseAndRoot() = runTest {
    val dev = SparseMemoryBlockDevice(sectorSizeBytes = 512, totalSectors = 1_048_576L)

    val completed =
      DriveFormatCoordinator.formatBlockDevice(
        device = dev,
        deviceTitle = "Test USB GPT exFAT",
        partitionTable = PartitionTableType.GPT,
        filesystem = TargetFilesystem.EXFAT,
        volumeLabel = "ANDROIDUSB",
        clusterSizeBytes = 32768,
        onProgress = { _, _ -> },
      )

    assertEquals("GPT + exFAT", completed.formatComboLabel)
    assertEquals("ANDROIDUSB", completed.volumeLabel)

    val sec0 = dev.readSectors(0L, 1)
    val primaryHdr = dev.readSectors(1L, 1)
    val entries = dev.readSectors(2L, 32)
    val backupHdr = dev.readSectors(dev.totalSectors - 1L, 1)

    assertEquals(PartitionScheme.GPT, MbrWriter.inspectPartitionScheme(sec0, primaryHdr))
    assertEquals(0xEE, sec0[0x1BE + 4].toInt() and 0xFF)
    assertEquals("EFI PART", String(primaryHdr, 0, 8, Charsets.US_ASCII))
    assertEquals("EFI PART", String(backupHdr, 0, 8, Charsets.US_ASCII))
    assertEquals(1L, LittleEndian.getU64(primaryHdr, 0x18))
    assertEquals(dev.totalSectors - 1L, LittleEndian.getU64(primaryHdr, 0x20))
    assertEquals(dev.totalSectors - 1L, LittleEndian.getU64(backupHdr, 0x18))
    assertEquals(1L, LittleEndian.getU64(backupHdr, 0x20))

    // Verify GPT partition entry array CRC & header CRC
    assertEquals(GptWriter.crc32(entries), LittleEndian.getU32(primaryHdr, 0x58))
    val hdrCopy = primaryHdr.copyOf(92)
    LittleEndian.putU32(hdrCopy, 0x10, 0L)
    assertEquals(GptWriter.crc32(hdrCopy), LittleEndian.getU32(primaryHdr, 0x10))

    // Verify Partition 0 start/end LBAs
    assertEquals(completed.partitionStartLba, LittleEndian.getU64(entries, 32))
    assertEquals(
      completed.partitionStartLba + completed.partitionSectors - 1L,
      LittleEndian.getU64(entries, 40),
    )

    // Main (0..11) and Backup (12..23) 12-sector boot regions must match identically
    val mainRegion = dev.readSectors(completed.partitionStartLba, 12)
    val backupRegion = dev.readSectors(completed.partitionStartLba + 12L, 12)
    assertArrayEquals(mainRegion, backupRegion)
    assertEquals("EXFAT   ", String(mainRegion, 3, 8, Charsets.US_ASCII))
    assertEquals(9, mainRegion[0x6C].toInt() and 0xFF) // 512B sector shift
    assertEquals(6, mainRegion[0x6D].toInt() and 0xFF) // 64 sectors/cluster (32 KiB)
    assertEquals(1, mainRegion[0x6E].toInt() and 0xFF) // 1 FAT

    // Extended boot sector 1 signature at end of sector
    assertEquals(0xAA550000L, LittleEndian.getU32(mainRegion, 512 + 508))

    // Boot checksum at sector 11 matches computed checksum
    val expectedChecksum = ExFatFormatter.computeBootChecksum(mainRegion, 512)
    assertEquals(expectedChecksum, LittleEndian.getU32(mainRegion, 11 * 512))
    assertEquals(expectedChecksum, LittleEndian.getU32(mainRegion, 11 * 512 + 508))

    val fatOffset = LittleEndian.getU32(mainRegion, 0x50)
    val clusterHeapOffset = LittleEndian.getU32(mainRegion, 0x58)
    val rootCluster = LittleEndian.getU32(mainRegion, 0x60)
    assertEquals(24L, fatOffset)
    assertTrue(rootCluster >= 7L)

    // Verify FAT head entries
    val fatHead = dev.readSectors(completed.partitionStartLba + fatOffset, 1)
    assertEquals(0xFFFFFFF8L, LittleEndian.getU32(fatHead, 0))
    assertEquals(0xFFFFFFFFL, LittleEndian.getU32(fatHead, 4))
    assertEquals(0xFFFFFFFFL, LittleEndian.getU32(fatHead, (rootCluster * 4L).toInt()))

    // Verify Root Directory entries (0x83 VolumeLabel, 0x81 Bitmap, 0x82 UpCase)
    val spc = 1 shl (mainRegion[0x6D].toInt() and 0xFF)
    val rootSec =
      dev.readSectors(completed.partitionStartLba + clusterHeapOffset + (rootCluster - 2L) * spc, 1)
    assertEquals(0x83, rootSec[0].toInt() and 0xFF)
    assertEquals(10, rootSec[1].toInt() and 0xFF)
    assertEquals("ANDROIDUSB", String(rootSec, 2, 20, Charsets.UTF_16LE))

    assertEquals(0x81, rootSec[32].toInt() and 0xFF)
    assertEquals(2L, LittleEndian.getU32(rootSec, 32 + 20)) // Bitmap starts at cluster 2

    assertEquals(0x82, rootSec[64].toInt() and 0xFF)
    assertEquals(131072L, LittleEndian.getU64(rootSec, 64 + 24)) // UpCase table size
  }

  @Test
  fun formatGptDriveToMbrFat32WipesStaleGptHeadersAndWritesValidFat32() = runTest {
    val dev = SparseMemoryBlockDevice(sectorSizeBytes = 512, totalSectors = 1_048_576L)

    // Pre-format as GPT first to verify converting back to MBR erases both Primary and Backup GPT headers
    DriveFormatCoordinator.formatBlockDevice(
      device = dev,
      deviceTitle = "Test USB Pre-GPT",
      partitionTable = PartitionTableType.GPT,
      filesystem = TargetFilesystem.FAT32,
      volumeLabel = "OLDGPT",
      clusterSizeBytes = 32768,
      onProgress = { _, _ -> },
    )
    assertEquals(PartitionScheme.GPT, MbrWriter.inspectPartitionScheme(dev.readSectors(0, 1), dev.readSectors(1, 1)))
    assertEquals("EFI PART", String(dev.readSectors(dev.totalSectors - 1L, 1), 0, 8, Charsets.US_ASCII))

    val completed =
      DriveFormatCoordinator.formatBlockDevice(
        device = dev,
        deviceTitle = "Test USB MBR FAT32",
        partitionTable = PartitionTableType.MBR,
        filesystem = TargetFilesystem.FAT32,
        volumeLabel = "PS2USB",
        clusterSizeBytes = 32768,
        onProgress = { _, _ -> },
      )

    assertEquals("MBR + FAT32", completed.formatComboLabel)
    assertEquals(PartitionTableType.MBR, completed.partitionTable)
    assertEquals("PS2USB", completed.volumeLabel)
    assertEquals(2048L, completed.partitionStartLba)

    val sec0 = dev.readSectors(0L, 1)
    val sec1 = dev.readSectors(1L, 1)
    val tailSec = dev.readSectors(dev.totalSectors - 1L, 1)

    // Scheme must cleanly report MBR and both Primary + Backup GPT headers must be wiped
    assertEquals(PartitionScheme.MBR, MbrWriter.inspectPartitionScheme(sec0, sec1))
    assertEquals(0x0C, sec0[0x1BE + 4].toInt() and 0xFF)
    assertEquals(2048L, LittleEndian.getU32(sec0, 0x1BE + 8))
    assertEquals(dev.totalSectors - 2048L, LittleEndian.getU32(sec0, 0x1BE + 12))
    assertEquals(0x55, sec0[510].toInt() and 0xFF)
    assertEquals(0xAA, sec0[511].toInt() and 0xFF)
    assertTrue(sec1.all { it == 0.toByte() })
    assertTrue(tailSec.all { it == 0.toByte() })

    val vbr = dev.readSectors(completed.partitionStartLba, 1)
    assertEquals("MSDOS5.0", String(vbr, 3, 8, Charsets.US_ASCII))
    assertEquals("FAT32   ", String(vbr, 82, 8, Charsets.US_ASCII))
    assertEquals(2048L, LittleEndian.getU32(vbr, 28))
  }

  @Test
  fun formatDriveToMbrExFatWritesValidMbrPartitionAndExFatBoot() = runTest {
    val dev = SparseMemoryBlockDevice(sectorSizeBytes = 512, totalSectors = 1_048_576L)
    val completed =
      DriveFormatCoordinator.formatBlockDevice(
        device = dev,
        deviceTitle = "Test USB MBR exFAT",
        partitionTable = PartitionTableType.MBR,
        filesystem = TargetFilesystem.EXFAT,
        volumeLabel = "PS2APPS",
        clusterSizeBytes = 32768,
        onProgress = { _, _ -> },
      )

    assertEquals("MBR + exFAT", completed.formatComboLabel)
    val sec0 = dev.readSectors(0L, 1)
    val sec1 = dev.readSectors(1L, 1)
    assertEquals(PartitionScheme.MBR, MbrWriter.inspectPartitionScheme(sec0, sec1))
    assertEquals(0x07, sec0[0x1BE + 4].toInt() and 0xFF)
    val vbr = dev.readSectors(completed.partitionStartLba, 1)
    assertEquals("EXFAT   ", String(vbr, 3, 8, Charsets.US_ASCII))
  }

  @Test
  fun ntfsDataRunEncodingHandlesMultiByteRuns() {
    val runs = NtfsFormatter.encodeDataRuns(listOf(4L to 3L, 1024L to 32L))
    assertTrue(runs.isNotEmpty())
    assertEquals(0x00, runs.last().toInt() and 0xFF)
  }

  private data class ParsedAttr(
    val type: Int,
    val name: String,
    val bodyOffset: Int,
    val runOffset: Int,
  )

  private fun undoUsaFixup(record: ByteArray): ByteArray {
    val usaOff = LittleEndian.getU16(record, 0x04)
    val usaCount = LittleEndian.getU16(record, 0x06)
    for (i in 1 until usaCount) {
      val endOff = i * 512 - 2
      record[endOff] = record[usaOff + i * 2]
      record[endOff + 1] = record[usaOff + i * 2 + 1]
    }
    return record
  }

  private fun parseMftAttributes(record: ByteArray): List<ParsedAttr> {
    val list = mutableListOf<ParsedAttr>()
    var off = LittleEndian.getU16(record, 0x14)
    while (off + 4 <= record.size) {
      val type = LittleEndian.getU32(record, off).toInt()
      if (type == -1) break
      val len = LittleEndian.getU32(record, off + 4).toInt()
      val nonRes = record[off + 8].toInt() and 0xFF
      val nameLen = record[off + 9].toInt() and 0xFF
      val nameOff = LittleEndian.getU16(record, off + 10)
      val name =
        if (nameLen > 0) String(record, off + nameOff, nameLen * 2, Charsets.UTF_16LE) else ""
      val bodyOffset = if (nonRes == 0) off + LittleEndian.getU16(record, off + 20) else 0
      val runOffset = if (nonRes != 0) off + LittleEndian.getU16(record, off + 32) else 0
      list.add(ParsedAttr(type = type, name = name, bodyOffset = bodyOffset, runOffset = runOffset))
      off += len
    }
    return list
  }

  private fun decodeFirstRunStartCluster(record: ByteArray, runOff: Int): Long {
    val hdr = record[runOff].toInt() and 0xFF
    val lenBytes = hdr and 0x0F
    val offBytes = (hdr ushr 4) and 0x0F
    var cluster = 0L
    for (i in 0 until offBytes) {
      cluster = cluster or ((record[runOff + 1 + lenBytes + i].toLong() and 0xFFL) shl (i * 8))
    }
    return cluster
  }
}
