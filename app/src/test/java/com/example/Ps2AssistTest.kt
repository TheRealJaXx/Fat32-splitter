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
}
