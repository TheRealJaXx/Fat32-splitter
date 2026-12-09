package com.example

import com.example.engine.Ps2ArtworkManager
import com.example.engine.Ps2ArtworkType
import com.example.engine.Ps2SmbBuilder
import com.example.engine.Ps2SmbFolder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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

  @Test
  fun oplIsoFileNameFormatsStandardAndSanitizesIllegalChars() {
    assertEquals(
      "SCUS_974.81.God of War II.iso",
      Ps2SmbBuilder.oplIsoFileName("scus-97481", "God of War II"),
    )
    assertEquals(
      "SLUS_203.12.GTA San Andreas.iso",
      Ps2SmbBuilder.oplIsoFileName("SLUS_203.12", "SLUS_203.12.GTA: San Andreas?"),
    )
    assertEquals(
      "SCUS_971.13.ICO.iso",
      Ps2SmbBuilder.oplIsoFileName("SCUS_971.13", "ICO...", "ISO"),
    )
  }

  @Test
  fun reconcileUlCfgPreservesExistingGamesPrunesDeletedAndFixesPartCounts() {
    val gow2 = Ps2SmbBuilder.buildUlCfgRecord("God of War II", "SCUS_974.81", partCount = 2, mediaTypeByte = Ps2SmbBuilder.PS2_MEDIA_DVD)
    val gt4 = Ps2SmbBuilder.buildUlCfgRecord("Gran Turismo 4", "SCUS_973.28", partCount = 2, mediaTypeByte = Ps2SmbBuilder.PS2_MEDIA_DVD)
    val deletedGame = Ps2SmbBuilder.buildUlCfgRecord("Removed Game", "SLUS_200.01", partCount = 1, mediaTypeByte = Ps2SmbBuilder.PS2_MEDIA_CD)
    val initialCfg = gow2 + gt4 + deletedGame

    val parsed = Ps2SmbBuilder.parseUlCfgBytes(initialCfg)
    assertEquals(3, parsed.size)

    // Disk now has GoW2 (3 parts instead of 2!), GT4 (2 parts), and NO files for Removed Game
    val diskFiles =
      listOf(
        "ul.cfg",
        Ps2SmbBuilder.ulPartFileName("God of War II", "SCUS_974.81", 0),
        Ps2SmbBuilder.ulPartFileName("God of War II", "SCUS_974.81", 1),
        Ps2SmbBuilder.ulPartFileName("God of War II", "SCUS_974.81", 2),
        Ps2SmbBuilder.ulPartFileName("Gran Turismo 4", "SCUS_973.28", 0),
        Ps2SmbBuilder.ulPartFileName("Gran Turismo 4", "SCUS_973.28", 1),
      )

    val sync = Ps2SmbBuilder.reconcileUlCfgEntries(parsed, diskFiles)
    assertTrue(sync.updatedUlCfg)
    assertEquals(1, sync.removedStaleCount)
    assertEquals(1, sync.updatedPartCountCount)
    assertEquals(2, sync.entries.size)
    assertEquals("God of War II", sync.entries[0].gameTitle)
    assertEquals(3, sync.entries[0].partCount)
    assertEquals("Gran Turismo 4", sync.entries[1].gameTitle)
    assertEquals(2, sync.entries[1].partCount)

    val reencoded = Ps2SmbBuilder.encodeUlCfgEntries(sync.entries)
    assertEquals(128, reencoded.size)
    assertEquals(3.toByte(), reencoded[0x2F])
  }

  @Test
  fun artworkManagerBuildsOplArtPackNamesUrlsAndValidatesImageHeaders() {
    assertTrue(Ps2ArtworkManager.isDownloadableGameId("SLUS_203.12"))
    assertFalse(Ps2ArtworkManager.isDownloadableGameId("SLUS_000.00"))
    assertFalse(Ps2ArtworkManager.isDownloadableGameId("INVALID"))

    assertEquals("SLUS-20312", Ps2ArtworkManager.toCoverRepoSerial("slus_203.12"))
    assertEquals("SCUS-97481", Ps2ArtworkManager.toCoverRepoSerial("SCUS-97481"))
    assertNull(Ps2ArtworkManager.toCoverRepoSerial("SLUS_000.00"))

    assertEquals("SLUS_203.12_COV.jpg", Ps2ArtworkManager.oplCoverFileName("slus-20312", "jpg"))
    assertEquals("SCUS_974.81_COV.png", Ps2ArtworkManager.oplCoverFileName("SCUS_974.81", ".PNG"))
    assertEquals(
      "SCUS_974.81_COV2.jpg",
      Ps2ArtworkManager.oplArtFileName("SCUS_974.81", Ps2ArtworkType.FULL_COVER),
    )
    assertEquals(
      "SCUS_974.81_ICO.png",
      Ps2ArtworkManager.oplArtFileName("SCUS_974.81", Ps2ArtworkType.DISC_ART),
    )
    assertEquals(
      "SCUS_974.81_SCR.jpg",
      Ps2ArtworkManager.oplArtFileName("SCUS_974.81", Ps2ArtworkType.SCREENSHOT_1),
    )
    assertEquals(
      "SCUS_974.81_SCR2.jpg",
      Ps2ArtworkManager.oplArtFileName("SCUS_974.81", Ps2ArtworkType.SCREENSHOT_2),
    )

    val frontUrls = Ps2ArtworkManager.coverUrlCandidates("SLUS_203.12")
    assertTrue(
      frontUrls.contains("https://raw.githubusercontent.com/xlenore/ps2-covers/main/covers/default/SLUS-20312.jpg")
    )
    assertTrue(
      frontUrls.contains("https://raw.githubusercontent.com/Luden02/psx-ps2-opl-art-database/main/PS2/SLUS_203.12_COV.jpg")
    )

    val fullCoverUrls = Ps2ArtworkManager.artUrlCandidates("SLUS_203.12", Ps2ArtworkType.FULL_COVER)
    assertTrue(
      fullCoverUrls.contains("https://raw.githubusercontent.com/Luden02/psx-ps2-opl-art-database/main/PS2/SLUS_203.12_COV2.jpg")
    )
    assertTrue(
      fullCoverUrls.contains("https://raw.githubusercontent.com/xlenore/ps2-covers/main/covers/3d/SLUS-20312.png")
    )

    val discUrls = Ps2ArtworkManager.artUrlCandidates("SLUS_203.12", Ps2ArtworkType.DISC_ART)
    assertTrue(
      discUrls.contains("https://raw.githubusercontent.com/Luden02/psx-ps2-opl-art-database/main/PS2/SLUS_203.12_ICO.png")
    )

    val scr1Urls = Ps2ArtworkManager.artUrlCandidates("SLUS_203.12", Ps2ArtworkType.SCREENSHOT_1, "Final Fantasy X")
    assertTrue(
      scr1Urls.contains("https://raw.githubusercontent.com/Luden02/psx-ps2-opl-art-database/main/PS2/SLUS_203.12_SCR.jpg")
    )
    assertTrue(scr1Urls.any { it.contains("Final%20Fantasy%20X%20(USA).png") })

    val scr2Urls = Ps2ArtworkManager.artUrlCandidates("SLUS_203.12", Ps2ArtworkType.SCREENSHOT_2, "Final Fantasy X")
    assertTrue(
      scr2Urls.contains("https://raw.githubusercontent.com/Luden02/psx-ps2-opl-art-database/main/PS2/SLUS_203.12_SCR2.jpg")
    )

    assertEquals("SLUS_203.12" to Ps2ArtworkType.FRONT_COVER, Ps2ArtworkManager.parseArtFileName("slus_203.12_cov.JPG"))
    assertEquals("SLUS_203.12" to Ps2ArtworkType.FULL_COVER, Ps2ArtworkManager.parseArtFileName("slus_203.12_cov2.jpg"))
    assertEquals("SLUS_203.12" to Ps2ArtworkType.DISC_ART, Ps2ArtworkManager.parseArtFileName("SLUS_203.12_ICO.png"))
    assertEquals("SLUS_203.12" to Ps2ArtworkType.SCREENSHOT_1, Ps2ArtworkManager.parseArtFileName("SLUS_203.12_SCR.jpg"))
    assertEquals("SLUS_203.12" to Ps2ArtworkType.SCREENSHOT_2, Ps2ArtworkManager.parseArtFileName("SLUS_203.12_SCR2.png"))
    assertEquals("SLUS_203.12", Ps2ArtworkManager.parseGameIdFromArtFileName("slus_203.12_cov.JPG"))
    assertNull(Ps2ArtworkManager.parseGameIdFromArtFileName("SLUS_203.12_BG.jpg"))

    val jpegHeader = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())
    val pngHeader = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    val htmlError = "<html>404</html>".encodeToByteArray()

    assertEquals("jpg", Ps2ArtworkManager.detectImageExtension(jpegHeader))
    assertEquals("png", Ps2ArtworkManager.detectImageExtension(pngHeader))
    assertNull(Ps2ArtworkManager.detectImageExtension(htmlError))
  }
}
