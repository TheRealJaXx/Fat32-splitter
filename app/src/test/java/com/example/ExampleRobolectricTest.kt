package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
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
  fun appNameMatchesOpen2Loader() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("Open2Loader", appName)
  }

  @Test
  fun navigationSeparatesGamesUnderPs2AndFoldersWithOplFormatUnderFormat() {
    composeTestRule.waitForIdle()
    // Primary PS2 tab focuses purely on games
    composeTestRule.onNodeWithText("Open2Loader Games").assertIsDisplayed()
    val ps2List = composeTestRule.onNodeWithTag("ps2_options_list")
    ps2List.performScrollToNode(hasTestTag("ps2_game_splitter_card"))
    composeTestRule.onNodeWithTag("ps2_pick_iso_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("ps2_split_game_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("opl_folders_card").assertDoesNotExist()

    // Switch to Format tab via Setup Drive button
    ps2List.performScrollToNode(hasTestTag("ps2_format_fat32_button"))
    composeTestRule.onNodeWithTag("ps2_format_fat32_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Prepare Your USB Drive").assertIsDisplayed()

    val formatList = composeTestRule.onNodeWithTag("format_options_list")
    formatList.performScrollToNode(hasTestTag("format_for_opl_button"))
    composeTestRule.onNodeWithText("Format Drive for OPL (Recommended)").assertIsDisplayed()
    composeTestRule.onNodeWithTag("partition_table_mbr").assertDoesNotExist()

    // Expand advanced format options to verify GPT + FAT32 / exFAT / NTFS
    formatList.performScrollToNode(hasTestTag("toggle_advanced_format_button"))
    composeTestRule.onNodeWithTag("toggle_advanced_format_button").performClick()
    composeTestRule.waitForIdle()
    formatList.performScrollToNode(hasTestTag("fs_option_exfat"))
    composeTestRule.onNodeWithTag("fs_option_exfat").assertIsDisplayed()
    formatList.performScrollToNode(hasTestTag("fs_option_fat32"))
    composeTestRule.onNodeWithTag("fs_option_fat32").assertIsDisplayed()
    formatList.performScrollToNode(hasTestTag("fs_option_ntfs"))
    composeTestRule.onNodeWithTag("fs_option_ntfs").assertIsDisplayed()

    // Verify OPL Folders & Drive Prep live under Format
    formatList.performScrollToNode(hasTestTag("opl_folders_card"))
    formatList.performScrollToNode(hasTestTag("ps2_build_folders_button"))
    composeTestRule.onNodeWithTag("ps2_build_folders_button").assertIsDisplayed()
    formatList.performScrollToNode(hasTestTag("toggle_customize_folders_button"))
    composeTestRule.onNodeWithTag("toggle_customize_folders_button").performClick()
    composeTestRule.waitForIdle()
    formatList.performScrollToNode(hasTestTag("ps2_folder_DVD"))
    composeTestRule.onNodeWithTag("ps2_folder_DVD").assertIsDisplayed()

    // Switch to Settings tab
    composeTestRule.onNodeWithTag("nav_tab_specs").performClick()
    composeTestRule.waitForIdle()
    val specsList = composeTestRule.onNodeWithTag("specs_options_list")
    composeTestRule.onNodeWithText("How to Set Up Your PS2 Drive").assertIsDisplayed()
    specsList.performScrollToNode(hasTestTag("auto_art_switch"))
    composeTestRule.onNodeWithTag("auto_art_switch").assertIsDisplayed()

    // Back to PS2 tab
    composeTestRule.onNodeWithTag("nav_tab_ps2").performClick()
    composeTestRule.waitForIdle()
    ps2List.performScrollToNode(hasTestTag("ps2_pick_drive_button"))
    composeTestRule.onNodeWithTag("ps2_pick_drive_button").assertIsDisplayed()
  }
}
