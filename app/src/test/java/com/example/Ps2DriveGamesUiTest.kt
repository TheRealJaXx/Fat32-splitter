package com.example

import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.engine.Ps2DriveGame
import com.example.engine.Ps2DriveLibrary
import com.example.engine.Ps2GameSource
import com.example.engine.Ps2SmbBuilder
import com.example.engine.UlCfgEntry
import com.example.ui.screens.Ps2DeleteGameDialog
import com.example.ui.screens.Ps2DriveGamesCard
import com.example.ui.screens.PsSafeEjectDialog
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
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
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
        }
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
    composeTestRule.onNodeWithText("God of War II").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithText("ICO").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithText("Split ul.*").assertDoesNotExist()
    composeTestRule.onNodeWithText("Direct copy").assertDoesNotExist()
    composeTestRule.onNodeWithTag("ps2_download_art_SCUS_974.81").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("ps2_download_art_SCUS_971.13").assertDoesNotExist()

    composeTestRule.onNodeWithTag("ps2_delete_game_SCUS_974.81").performScrollTo().performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("ps2_delete_confirm_dialog").assertIsDisplayed()
    composeTestRule.onNodeWithText("Are you sure you want to delete God of War II?").assertIsDisplayed()

    composeTestRule.onNodeWithTag("ps2_confirm_delete_button").performClick()
    composeTestRule.waitForIdle()
    assertTrue(confirmedDeletedGame?.gameId == "SCUS_974.81")
  }

  @Test
  fun safeEjectDialogDisplaysDriveLabelAndTriggersStorageAndDoneCallbacks() {
    var openedStorage = false
    var dismissed = false

    composeTestRule.setContent {
      MaterialTheme {
        PsSafeEjectDialog(
          driveLabel = "PS2USB (USB Root)",
          onOpenStorageSettings = { openedStorage = true },
          onDismiss = { dismissed = true },
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("ps2_eject_dialog").assertIsDisplayed()
    composeTestRule.onNodeWithText("Safe to Eject Drive").assertIsDisplayed()
    composeTestRule.onNodeWithText("PS2USB (USB Root)").assertIsDisplayed()

    composeTestRule.onNodeWithTag("ps2_open_storage_settings_button").performClick()
    composeTestRule.onNodeWithTag("ps2_eject_done_button").performClick()
    composeTestRule.waitForIdle()

    assertTrue(openedStorage)
    assertTrue(dismissed)
  }
}
