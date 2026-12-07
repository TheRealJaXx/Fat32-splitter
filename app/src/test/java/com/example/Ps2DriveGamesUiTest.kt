package com.example

import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.engine.Ps2DriveGame
import com.example.engine.Ps2DriveLibrary
import com.example.engine.Ps2GameSource
import com.example.engine.Ps2SmbBuilder
import com.example.engine.UlCfgEntry
import com.example.ui.screens.Ps2DeleteGameDialog
import com.example.ui.screens.Ps2DriveGamesCard
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Ps2DriveGamesUiTest {

  @get:Rule val composeTestRule = createComposeRule()

  @Test
  fun driveGamesCardHidesSplitOrCopyMethodAndShowsDeleteConfirmDialogWithGameName() {
    val gow2 =
      Ps2DriveGame(
        id = "ul:SCUS_974.81",
        displayTitle = "God of War II",
        gameId = "SCUS_974.81",
        artUri = null,
        source =
          Ps2GameSource.UlSplit(
            UlCfgEntry(
              gameTitle = "God of War II",
              gameId = "SCUS_974.81",
              crc32Hex = Ps2SmbBuilder.computeUsbaCrc32("God of War II"),
              partCount = 8,
              mediaTypeByte = Ps2SmbBuilder.PS2_MEDIA_DVD,
            )
          ),
      )
    val ico =
      Ps2DriveGame(
        id = "iso:DVD:SCUS_971.13.ICO.iso",
        displayTitle = "ICO",
        gameId = "SCUS_971.13",
        artUri = Uri.parse("content://example/ART/SCUS_971.13_COV.jpg"),
        source =
          Ps2GameSource.DirectIso(
            folderName = "DVD",
            fileUri = Uri.parse("content://example/DVD/SCUS_971.13.ICO.iso"),
            fileName = "SCUS_971.13.ICO.iso",
          ),
      )
    val library =
      Ps2DriveLibrary(
        games = listOf(gow2, ico),
        autoSyncedUlCfg = false,
        removedStaleCount = 0,
        updatedPartCountCount = 0,
      )

    var pendingDelete by mutableStateOf<Ps2DriveGame?>(null)
    var confirmedDeletedGame: Ps2DriveGame? = null

    composeTestRule.setContent {
      MaterialTheme {
        Ps2DriveGamesCard(
          library = library,
          autoDownloadArtwork = true,
          downloadingArtGameIds = emptySet(),
          isDownloadingAllArt = false,
          isBusy = false,
          onRefresh = {},
          onToggleAutoDownloadArtwork = {},
          onDownloadAllArtwork = {},
          onDownloadSingleArtwork = {},
          onRequestDeleteGame = { pendingDelete = it },
        )
        pendingDelete?.let { target ->
          Ps2DeleteGameDialog(
            game = target,
            onConfirm = {
              confirmedDeletedGame = target
              pendingDelete = null
            },
            onDismiss = { pendingDelete = null },
          )
        }
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("God of War II").assertIsDisplayed()
    composeTestRule.onNodeWithText("ICO").assertIsDisplayed()
    composeTestRule.onNodeWithText("Split ul.*").assertDoesNotExist()
    composeTestRule.onNodeWithText("Direct copy").assertDoesNotExist()
    composeTestRule.onNodeWithTag("ps2_download_art_SCUS_974.81").assertIsDisplayed()
    composeTestRule.onNodeWithTag("ps2_download_art_SCUS_971.13").assertDoesNotExist()

    composeTestRule.onNodeWithTag("ps2_delete_game_SCUS_974.81").performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("ps2_delete_confirm_dialog").assertIsDisplayed()
    composeTestRule.onNodeWithText("Are you sure you want to delete God of War II?").assertIsDisplayed()

    composeTestRule.onNodeWithTag("ps2_confirm_delete_button").performClick()
    composeTestRule.waitForIdle()
    assertTrue(confirmedDeletedGame?.gameId == "SCUS_974.81")
  }
}
