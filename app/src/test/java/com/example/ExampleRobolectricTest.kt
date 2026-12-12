package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
  fun startupSplashUserAgreementTutorialAndSimplifiedPs2FormatNavigationWorkEndToEnd() {
    composeTestRule.waitForIdle()

    // 1. Not-for-sale & trusted-stores startup splash notice
    composeTestRule.onNodeWithTag("startup_splash_screen").assertIsDisplayed()
    composeTestRule.onNodeWithText("NOT FOR SALE — FREE RELEASE").assertIsDisplayed()
    composeTestRule.onNodeWithTag("splash_continue_button").performClick()

    // 2. First-launch User Agreement with risk & no-liability terms
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodesWithTag("accept_user_agreement_button").fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithTag("user_agreement_dialog").assertIsDisplayed()
    composeTestRule
      .onNodeWithText(
        "The use of this app is at your own risk. The developer takes no liability for any damage or loss of data in any form, manner, or way."
      )
      .assertIsDisplayed()
    composeTestRule.onNodeWithTag("accept_user_agreement_button").performClick()
    composeTestRule.waitForIdle()

    // 3. Interactive tutorial dialog accessible from TopAppBar
    composeTestRule.onNodeWithTag("topbar_tutorial_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("ps2_tutorial_dialog").assertIsDisplayed()
    composeTestRule.onNodeWithText("1. Format USB Drive for OPL").assertIsDisplayed()
    composeTestRule.onNodeWithTag("tutorial_next_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("2. Replug & Create OPL Folders").assertIsDisplayed()
    composeTestRule.onNodeWithTag("tutorial_back_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("tutorial_close_button").performClick()
    composeTestRule.waitForIdle()

    // 4. Primary PS2 tab focuses purely on games
    composeTestRule.onNodeWithText("Open2Loader Games").assertIsDisplayed()
    val ps2List = composeTestRule.onNodeWithTag("ps2_options_list")
    ps2List.performScrollToNode(hasTestTag("ps2_game_splitter_card"))
    composeTestRule.onNodeWithTag("ps2_pick_iso_button").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("ps2_split_game_button").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("opl_folders_card").assertDoesNotExist()

    // 5. Switch to Format tab via Setup Drive button
    ps2List.performScrollToNode(hasTestTag("ps2_format_fat32_button"))
    composeTestRule.onNodeWithTag("ps2_format_fat32_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Prepare Your USB Drive").assertIsDisplayed()

    val formatList = composeTestRule.onNodeWithTag("format_options_list")
    formatList.performScrollToNode(hasTestTag("format_for_opl_button"))
    composeTestRule.onNodeWithText("Format Drive for OPL (Recommended)").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("format_combo_badge").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("partition_table_mbr").assertDoesNotExist()

    // Expand advanced format options to verify MBR / GPT and FAT32 / exFAT / NTFS
    formatList.performScrollToNode(hasTestTag("toggle_advanced_format_button"))
    composeTestRule.onNodeWithTag("toggle_advanced_format_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    formatList.performScrollToNode(hasTestTag("partition_table_mbr"))
    composeTestRule.onNodeWithTag("partition_table_mbr").performScrollTo().assertIsDisplayed()
    formatList.performScrollToNode(hasTestTag("partition_table_gpt"))
    composeTestRule.onNodeWithTag("partition_table_gpt").performScrollTo().assertIsDisplayed()
    formatList.performScrollToNode(hasTestTag("fs_option_exfat"))
    composeTestRule.onNodeWithTag("fs_option_exfat").performScrollTo().assertIsDisplayed()
    formatList.performScrollToNode(hasTestTag("fs_option_fat32"))
    composeTestRule.onNodeWithTag("fs_option_fat32").performScrollTo().assertIsDisplayed()
    formatList.performScrollToNode(hasTestTag("fs_option_ntfs"))
    composeTestRule.onNodeWithTag("fs_option_ntfs").performScrollTo().assertIsDisplayed()

    // Verify Direct MBR/FAT32 USB Copier and OPL Folders live under Format
    formatList.performScrollToNode(hasTestTag("direct_usb_card"))
    composeTestRule.onNodeWithTag("direct_usb_open_button").performScrollTo().assertIsDisplayed()

    formatList.performScrollToNode(hasTestTag("opl_folders_card"))
    composeTestRule.onNodeWithTag("ps2_build_folders_button").performScrollTo().assertIsDisplayed()
    formatList.performScrollToNode(hasTestTag("toggle_customize_folders_button"))
    composeTestRule.onNodeWithTag("toggle_customize_folders_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    formatList.performScrollToNode(hasTestTag("ps2_folder_DVD"))
    composeTestRule.onNodeWithTag("ps2_folder_DVD").performScrollTo().assertIsDisplayed()

    // 6. Switch to Settings tab and verify User Agreement & Tutorial card are present
    composeTestRule.onNodeWithTag("nav_tab_specs").performClick()
    composeTestRule.waitForIdle()
    val specsList = composeTestRule.onNodeWithTag("specs_options_list")
    composeTestRule.onNodeWithText("How to Set Up Your PS2 Drive").assertIsDisplayed()
    specsList.performScrollToNode(hasTestTag("specs_view_agreement_button"))
    composeTestRule.onNodeWithTag("specs_view_agreement_button").performScrollTo().assertIsDisplayed()
    specsList.performScrollToNode(hasTestTag("auto_art_switch"))
    composeTestRule.onNodeWithTag("auto_art_switch").performScrollTo().assertIsDisplayed()

    // 7. Back to PS2 tab
    composeTestRule.onNodeWithTag("nav_tab_ps2").performClick()
    composeTestRule.waitForIdle()
    ps2List.performScrollToNode(hasTestTag("ps2_pick_drive_button"))
    composeTestRule.onNodeWithTag("ps2_pick_drive_button").performScrollTo().assertIsDisplayed()
  }
}
