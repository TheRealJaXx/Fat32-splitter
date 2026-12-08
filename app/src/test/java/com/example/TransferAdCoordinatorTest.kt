package com.example

import com.example.ads.TransferAdCoordinator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TransferAdCoordinatorTest {

  @Test
  fun launchTransferWithAdStartsCopyBeforeShowingReadyAd() {
    val events = mutableListOf<String>()

    val adShown =
      TransferAdCoordinator.launchTransferWithAd(
        startBackgroundTransfer = { events.add("copy_started") },
        tryShowPreloadedAd = {
          events.add("ad_shown")
          true
        },
      )

    assertTrue(adShown)
    assertEquals(listOf("copy_started", "ad_shown"), events)
  }

  @Test
  fun launchTransferWithAdStillStartsCopyWhenAdNotReady() {
    val events = mutableListOf<String>()

    val adShown =
      TransferAdCoordinator.launchTransferWithAd(
        startBackgroundTransfer = { events.add("copy_started") },
        tryShowPreloadedAd = {
          events.add("ad_skipped")
          false
        },
      )

    assertFalse(adShown)
    assertEquals(listOf("copy_started", "ad_skipped"), events)
  }
}
