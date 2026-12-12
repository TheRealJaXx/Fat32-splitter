package com.example

import com.example.format.BlockDevice
import com.example.format.DriveFormatCoordinator
import com.example.format.Fat32Volume
import com.example.format.LittleEndian
import com.example.format.PartitionScheme
import com.example.format.PartitionTableType
import com.example.format.TargetFilesystem
import java.io.IOException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

private class InMemoryFatBlockDevice(
  override val sectorSizeBytes: Int = 512,
  override val totalSectors: Long = 1_048_576L, // 512 MiB
) : BlockDevice {
  private val sectors = HashMap<Long, ByteArray>()

  override suspend fun readSectors(startLba: Long, sectorCount: Int): ByteArray {
    val out = ByteArray(sectorCount * sectorSizeBytes)
    for (i in 0 until sectorCount) {
      val sec = sectors[startLba + i.toLong()]
      if (sec != null) {
        sec.copyInto(out, i * sectorSizeBytes)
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

class Fat32VolumeTest {

  private suspend fun createFormattedMbrFat32Device(clusterBytes: Int = 4096): InMemoryFatBlockDevice {
    val dev = InMemoryFatBlockDevice(sectorSizeBytes = 512, totalSectors = 1_048_576L)
    DriveFormatCoordinator.formatBlockDevice(
      device = dev,
      deviceTitle = "Test USB MBR FAT32",
      partitionTable = PartitionTableType.MBR,
      filesystem = TargetFilesystem.FAT32,
      volumeLabel = "PS2USB",
      clusterSizeBytes = clusterBytes,
      onProgress = { _, _ -> },
    )
    return dev
  }

  @Test
  fun openMbrFat32CreateFoldersAndVerifyDotEntries() = runTest {
    val dev = createFormattedMbrFat32Device(clusterBytes = 4096)
    val vol = Fat32Volume.open(dev)

    assertEquals(PartitionScheme.MBR, vol.partitionScheme)
    assertEquals("PS2USB", vol.volumeLabel)
    assertEquals(4096, vol.clusterBytes)

    val appsCluster = vol.ensureDirectory("/APPS")
    val oplSubCluster = vol.ensureDirectory("/APPS/OPL")
    vol.ensureDirectory("/BOOT")

    val rootEntries = vol.listDirectory("/")
    assertEquals(listOf("APPS", "BOOT"), rootEntries.map { it.name })
    assertTrue(rootEntries.all { it.isDirectory })

    val appsEntries = vol.listDirectory("/APPS")
    assertEquals(listOf("OPL"), appsEntries.map { it.name })

    // Verify raw "." and ".." directory cluster pointers for /APPS and /APPS/OPL
    val appsRaw = dev.readSectors(vol.dataStartLba + (appsCluster - 2L) * vol.sectorsPerCluster, 1)
    assertEquals(".          ", String(appsRaw, 0, 11, Charsets.US_ASCII))
    assertEquals(appsCluster, LittleEndian.getU16(appsRaw, 26).toLong())
    assertEquals("..         ", String(appsRaw, 32, 11, Charsets.US_ASCII))
    assertEquals(0L, LittleEndian.getU16(appsRaw, 32 + 26).toLong()) // root parent = 0 per FAT32 spec

    val oplRaw = dev.readSectors(vol.dataStartLba + (oplSubCluster - 2L) * vol.sectorsPerCluster, 1)
    assertEquals(oplSubCluster, LittleEndian.getU16(oplRaw, 26).toLong())
    assertEquals(appsCluster, LittleEndian.getU16(oplRaw, 32 + 26).toLong())
  }

  @Test
  fun writeReadOverwriteAndDeleteLongNamedElfFilesAcrossMultipleClusters() = runTest {
    val dev = createFormattedMbrFat32Device(clusterBytes = 4096)
    val vol = Fat32Volume.open(dev)
    val initialFree = vol.getFreeSpaceBytes()

    val bootElf = ByteArray(150_000) { idx -> ((idx * 31 + 7) and 0xFF).toByte() }
    val wLaunchElf = ByteArray(48_123) { idx -> ((idx * 17 + 3) and 0xFF).toByte() }
    val oplElf = ByteArray(12_345) { idx -> ((idx * 13 + 9) and 0xFF).toByte() }
    val emptyCfg = ByteArray(0)

    vol.ensureDirectory("/BOOT")
    vol.writeBytes("/BOOT", "BOOT.ELF", bootElf)
    vol.writeBytes("/APPS", "wLaunchELF_v4.43a_2024.elf", wLaunchElf)
    vol.writeBytes("/APPS", "wLaunchELF_v4.43a_backup.elf", oplElf)
    vol.writeBytes("/APPS", "conf_apps.cfg", emptyCfg)

    // Re-open fresh Fat32Volume instance from disk to ensure everything was flushed to sectors
    val reopened = Fat32Volume.open(dev)
    val apps = reopened.listDirectory("/APPS")
    assertEquals(
      listOf("conf_apps.cfg", "wLaunchELF_v4.43a_2024.elf", "wLaunchELF_v4.43a_backup.elf"),
      apps.map { it.name },
    )
    // Short 8.3 aliases must be unique even when sharing the same first 6 characters
    val lfnShortNames = apps.filter { it.name.startsWith("wLaunchELF") }.map { it.shortName }
    assertEquals(2, lfnShortNames.distinct().size)
    assertNotEquals(lfnShortNames[0], lfnShortNames[1])

    assertArrayEquals(bootElf, reopened.readFileBytes("/BOOT", "BOOT.ELF"))
    assertArrayEquals(wLaunchElf, reopened.readFileBytes("/APPS", "wLaunchELF_v4.43a_2024.elf"))
    assertArrayEquals(oplElf, reopened.readFileBytes("/APPS", "wLaunchELF_v4.43a_backup.elf"))
    assertArrayEquals(emptyCfg, reopened.readFileBytes("/APPS", "conf_apps.cfg"))

    // Overwrite with smaller payload and verify bytes & cluster reclamation
    val smallerBoot = ByteArray(512) { 0x5A.toByte() }
    reopened.writeBytes("/BOOT", "BOOT.ELF", smallerBoot, overwrite = true)
    assertArrayEquals(smallerBoot, reopened.readFileBytes("/BOOT", "BOOT.ELF"))

    // Verify FAT1 and FAT2 mirror identically across all sectors
    val fat1All = dev.readSectors(reopened.fatStartLba, reopened.fatSizeSectors.toInt().coerceAtMost(256))
    val fat2All =
      dev.readSectors(
        reopened.fatStartLba + reopened.fatSizeSectors,
        reopened.fatSizeSectors.toInt().coerceAtMost(256),
      )
    assertArrayEquals(fat1All, fat2All)

    // Deleting non-empty folder must fail; deleting files first then folder must succeed
    try {
      reopened.deleteEntry("/BOOT")
      fail("Expected IOException when deleting non-empty directory")
    } catch (_: IOException) {
      // expected
    }

    assertTrue(reopened.deleteEntry("/BOOT/BOOT.ELF"))
    assertNull(reopened.readFileBytes("/BOOT", "BOOT.ELF"))
    assertTrue(reopened.deleteEntry("/BOOT"))
    assertTrue(reopened.deleteEntry("/APPS/wLaunchELF_v4.43a_2024.elf"))
    assertTrue(reopened.deleteEntry("/APPS/wLaunchELF_v4.43a_backup.elf"))
    assertTrue(reopened.deleteEntry("/APPS/conf_apps.cfg"))
    assertTrue(reopened.deleteEntry("/APPS"))
    assertFalse(reopened.deleteEntry("/DOES_NOT_EXIST"))

    val finalFree = Fat32Volume.open(dev).getFreeSpaceBytes()
    assertEquals(initialFree, finalFree)
  }

  @Test
  fun directoryGrowsAcrossMultipleClustersWhenAddingManyLongFileNameFiles() = runTest {
    val dev = createFormattedMbrFat32Device(clusterBytes = 4096)
    val vol = Fat32Volume.open(dev)
    vol.ensureDirectory("/APPS")

    // With 4 KiB clusters (128 slots/cluster), 60 files with 22-char LFN names take 60 * 3 = 180 slots (> 1 cluster)
    val fileCount = 60
    for (i in 1..fileCount) {
      val name = "FreeMcBoot_App_%02d_Test.elf".format(i)
      val payload = "APP-$i".toByteArray(Charsets.US_ASCII)
      vol.writeBytes("/APPS", name, payload)
    }

    val reopened = Fat32Volume.open(dev)
    val entries = reopened.listDirectory("/APPS")
    assertEquals(fileCount, entries.size)
    assertArrayEquals(
      "APP-60".toByteArray(Charsets.US_ASCII),
      reopened.readFileBytes("/APPS", "FreeMcBoot_App_60_Test.elf"),
    )
  }
}
