package com.example

import com.example.engine.Ps2SmbBuilder
import com.example.engine.Ps2SmbFolder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Ps2AssistTest {

  @Test
  fun classifyPs2IsoRoutesCdDvdAndFlagsOverFat32Limit() {
    val cdGame = Ps2SmbBuilder.classifyForFat32Ps2("ICO_CD.iso", 600_000_000L)
    assertTrue(cdGame.fitsFat32SingleFile)
    assertEquals(Ps2SmbFolder.CD, cdGame.targetFolder)

    val dvdGame = Ps2SmbBuilder.classifyForFat32Ps2("SLUS_203.12.GTA_SA.iso", 3_900_000_000L)
    assertTrue(dvdGame.fitsFat32SingleFile)
    assertEquals(Ps2SmbFolder.DVD, dvdGame.targetFolder)

    val dvd9Game = Ps2SmbBuilder.classifyForFat32Ps2("God_of_War_II_DVD9.iso", 8_200_000_000L)
    assertFalse(dvd9Game.fitsFat32SingleFile)
    assertEquals(Ps2SmbFolder.DVD, dvd9Game.targetFolder)
  }

  @Test
  fun classifyAuxPs2FilesRoutesToStandardOplFolders() {
    assertEquals(Ps2SmbFolder.APPS, Ps2SmbBuilder.classifyForFat32Ps2("OPNPS2LD.ELF", 1_500_000L).targetFolder)
    assertEquals(Ps2SmbFolder.CHT, Ps2SmbBuilder.classifyForFat32Ps2("SLUS_200.62.cht", 4_096L).targetFolder)
    assertEquals(Ps2SmbFolder.CFG, Ps2SmbBuilder.classifyForFat32Ps2("conf_apps.cfg", 1_024L).targetFolder)
    assertEquals(Ps2SmbFolder.ART, Ps2SmbBuilder.classifyForFat32Ps2("SLUS_200.62_COV.png", 120_000L).targetFolder)
    assertEquals(Ps2SmbFolder.VMC, Ps2SmbBuilder.classifyForFat32Ps2("SLUS_200.62_0.bin", 8_388_608L).targetFolder)
    assertEquals(Ps2SmbFolder.POPS, Ps2SmbBuilder.classifyForFat32Ps2("CrashBandicoot.VCD", 450_000_000L).targetFolder)
  }

  @Test
  fun parseSystemCnfExtractsNormalizedGameId() {
    val sampleCnf =
      """
      BOOT2 = cdrom0:\SCUS_974.81;1
      VER = 1.00
      VMODE = NTSC
      """.trimIndent()
    assertEquals("SCUS_974.81", Ps2SmbBuilder.parseSystemCnfGameId(sampleCnf))
    assertEquals("SLUS_203.12", Ps2SmbBuilder.deriveGameIdFromFileName("SLUS-20312_GTA_San_Andreas.iso"))
    assertEquals("GTA San Andreas", Ps2SmbBuilder.deriveTitleFromFileName("SLUS_203.12.GTA_San_Andreas.iso"))
  }

  @Test
  fun usbaCrcAndUlPartNamingMatchOpenPs2LoaderSpec() {
    val crc = Ps2SmbBuilder.computeUsbaCrc32("God of War II")
    assertEquals(8, crc.length)
    assertEquals(crc, Ps2SmbBuilder.computeUsbaCrc32("God of War II"))
    val part0 = Ps2SmbBuilder.ulPartFileName("God of War II", "SCUS-97481", 0)
    val part7 = Ps2SmbBuilder.ulPartFileName("God of War II", "SCUS-97481", 7)
    assertEquals("ul.$crc.SCUS_974.81.00", part0)
    assertEquals("ul.$crc.SCUS_974.81.07", part7)
  }

  @Test
  fun buildAndUpsertUlCfgProducesExact64ByteRecords() {
    val gow2 = Ps2SmbBuilder.buildUlCfgRecord("God of War II", "SCUS_974.81", partCount = 8, mediaTypeByte = Ps2SmbBuilder.PS2_MEDIA_DVD)
    assertEquals(64, gow2.size)
    assertEquals("God of War II", String(gow2, 0, 13, Charsets.US_ASCII))
    assertEquals(0.toByte(), gow2[13])
    assertEquals("ul.SCUS_974.81", String(gow2, 0x20, 14, Charsets.US_ASCII))
    assertEquals(0.toByte(), gow2[0x20 + 14])
    assertEquals(8.toByte(), gow2[0x2F])
    assertEquals(0x14.toByte(), gow2[0x30])

    val icoCd = Ps2SmbBuilder.buildUlCfgRecord("ICO", "SCUS_971.13", partCount = 1, mediaTypeByte = Ps2SmbBuilder.PS2_MEDIA_CD)
    val twoGames = Ps2SmbBuilder.upsertUlCfgBytes(gow2, icoCd)
    assertEquals(128, twoGames.size)
    assertEquals(0x12.toByte(), twoGames[64 + 0x30])

    // Re-installing same Game ID replaces existing record in-place rather than duplicating
    val updatedGow2 = Ps2SmbBuilder.buildUlCfgRecord("God of War 2", "SCUS_974.81", partCount = 9, mediaTypeByte = Ps2SmbBuilder.PS2_MEDIA_DVD)
    val replaced = Ps2SmbBuilder.upsertUlCfgBytes(twoGames, updatedGow2)
    assertEquals(128, replaced.size)
    assertEquals(9.toByte(), replaced[0x2F])
    assertEquals("God of War 2", String(replaced, 0, 12, Charsets.US_ASCII))
  }
}
