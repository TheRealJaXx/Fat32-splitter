package com.example

import android.content.Context
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.engine.SafFileHelper
import com.example.engine.ScannedDocument
import com.example.model.SplitNamingFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @get:Rule val composeTestRule = createAndroidComposeRule<MainActivity>()

  @Test
  fun appNameMatchesPs3Assist() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("PS3 Assist", appName)
  }

  @Test
  fun navigationTabsSwitchBetweenSplitMergeFormatAndSpecs() {
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("pick_files_button").assertIsDisplayed()

    composeTestRule.onNodeWithTag("nav_tab_join").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Merge .666xx & .001 Parts").assertIsDisplayed()

    composeTestRule.onNodeWithTag("nav_tab_ps2").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("PS2 Assist (PS2SMB Builder)").assertIsDisplayed()
    val ps2List = composeTestRule.onNodeWithTag("ps2_options_list")
    ps2List.performScrollToNode(hasTestTag("ps2_root_mode_ps2smb"))
    composeTestRule.onNodeWithTag("ps2_root_mode_root").performClick()
    ps2List.performScrollToNode(hasTestTag("ps2_game_splitter_card"))
    composeTestRule.onNodeWithTag("ps2_pick_iso_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("ps2_split_game_button").assertIsDisplayed()
    ps2List.performScrollToNode(hasTestTag("ps2_folder_DVD"))
    composeTestRule.onNodeWithTag("ps2_folder_DVD").assertIsDisplayed()
    ps2List.performScrollToNode(hasTestTag("ps2_format_fat32_button"))
    composeTestRule.onNodeWithTag("ps2_format_fat32_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("USB Drive Formatter").assertIsDisplayed()
    val formatList = composeTestRule.onNodeWithTag("format_options_list")
    formatList.performScrollToNode(hasTestTag("partition_table_mbr"))
    composeTestRule.onNodeWithText("MBR + FAT32").assertIsDisplayed()

    composeTestRule.onNodeWithTag("nav_tab_format").performClick()
    composeTestRule.waitForIdle()
    formatList.performScrollToNode(hasText("USB Drive Formatter"))
    composeTestRule.onNodeWithText("USB Drive Formatter").assertIsDisplayed()
    formatList.performScrollToNode(hasTestTag("usb_empty_state"))
    composeTestRule.onNodeWithTag("usb_empty_state").assertIsDisplayed()

    formatList.performScrollToNode(hasTestTag("partition_table_mbr"))
    composeTestRule.onNodeWithTag("partition_table_mbr").assertIsDisplayed()
    formatList.performScrollToNode(hasTestTag("partition_table_gpt"))
    composeTestRule.onNodeWithTag("partition_table_gpt").performClick()
    formatList.performScrollToNode(hasTestTag("fs_option_exfat"))
    composeTestRule.onNodeWithTag("fs_option_exfat").assertIsDisplayed()
    formatList.performScrollToNode(hasTestTag("fs_option_fat32"))
    composeTestRule.onNodeWithTag("fs_option_fat32").performClick()
    formatList.performScrollToNode(hasTestTag("fs_option_ntfs"))
    composeTestRule.onNodeWithTag("fs_option_ntfs").assertIsDisplayed()

    composeTestRule.onNodeWithTag("nav_tab_specs").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("FAT32 Chunk Calculator").assertIsDisplayed()

    composeTestRule.onNodeWithTag("nav_tab_split").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("scan_folder_button").assertIsDisplayed()
  }

  @Test
  fun joinGroupingDetectsContiguousAndMissingParts() {
    val docs =
      listOf(
        ScannedDocument(Uri.parse("content://test/1"), "game.iso.66600", "PS3/game.iso.66600", 1000L),
        ScannedDocument(Uri.parse("content://test/2"), "game.iso.66601", "PS3/game.iso.66601", 1000L),
        ScannedDocument(Uri.parse("content://test/3"), "game.iso.66602", "PS3/game.iso.66602", 420L),
        ScannedDocument(Uri.parse("content://test/4"), "movie.mkv.001", "movie.mkv.001", 500L),
        ScannedDocument(Uri.parse("content://test/5"), "movie.mkv.003", "movie.mkv.003", 500L),
      )

    val groups = SafFileHelper.buildJoinGroups(docs)
    assertEquals(2, groups.size)

    val ps3Group = groups.first { it.baseFileName == "game.iso" }
    assertEquals(SplitNamingFormat.PS3_666, ps3Group.format)
    assertTrue(ps3Group.isContiguous)
    assertEquals(2420L, ps3Group.totalBytes)

    val movieGroup = groups.first { it.baseFileName == "movie.mkv" }
    assertEquals(SplitNamingFormat.SEQUENTIAL_001, movieGroup.format)
    assertFalse(movieGroup.isContiguous)
    assertEquals(listOf(2), movieGroup.missingIndices)
  }
}
