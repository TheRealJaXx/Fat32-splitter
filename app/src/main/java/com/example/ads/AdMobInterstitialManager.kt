package com.example.ads

import android.app.Activity
import android.content.Context
import android.os.Build
import android.util.Log
import com.example.R
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class InterstitialAdStatus {
  IDLE,
  LOADING,
  READY,
  SHOWING,
  FAILED,
}

/**
 * Policy-safe helper for coordinating user-triggered foreground transfers with an AdMob Interstitial
 * so file copying starts immediately and never waits on ad network readiness.
 */
object TransferAdCoordinator {
  fun launchTransferWithAd(
    startBackgroundTransfer: () -> Unit,
    tryShowPreloadedAd: () -> Boolean,
  ): Boolean {
    startBackgroundTransfer()
    return tryShowPreloadedAd()
  }
}

/**
 * Manages asynchronous AdMob SDK initialization, background preloading, and display of full-screen
 * interstitial ads when the user starts copying PS2 games onto their USB drive.
 */
class AdMobInterstitialManager {

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private val sdkInitStarted = AtomicBoolean(false)
  private val loadInFlight = AtomicBoolean(false)

  private var interstitialAd: InterstitialAd? = null
  private var onAdClosedCallback: (() -> Unit)? = null

  private val _status = MutableStateFlow(InterstitialAdStatus.IDLE)
  val status: StateFlow<InterstitialAdStatus> = _status.asStateFlow()

  fun initializeAndPreload(context: Context) {
    val appContext = context.applicationContext
    if (shouldSkipAdSdkInitialization()) {
      return
    }
    if (!sdkInitStarted.compareAndSet(false, true)) {
      if (interstitialAd == null && !loadInFlight.get()) {
        scope.launch { preloadAdOnMain(appContext) }
      }
      return
    }

    scope.launch {
      try {
        withContext(Dispatchers.IO) {
          MobileAds.initialize(appContext) {}
        }
        preloadAdOnMain(appContext)
      } catch (t: Throwable) {
        Log.w(TAG, "AdMob SDK initialization skipped/failed", t)
        _status.value = InterstitialAdStatus.FAILED
      }
    }
  }

  fun preloadIfNeeded(context: Context) {
    if (shouldSkipAdSdkInitialization()) return
    val appContext = context.applicationContext
    if (!sdkInitStarted.get()) {
      initializeAndPreload(appContext)
      return
    }
    scope.launch { preloadAdOnMain(appContext) }
  }

  private fun preloadAdOnMain(appContext: Context) {
    if (interstitialAd != null || !loadInFlight.compareAndSet(false, true)) {
      return
    }

    _status.value = InterstitialAdStatus.LOADING
    try {
      val adUnitId = appContext.getString(R.string.admob_interstitial_unit_id)
      val adRequest = AdRequest.Builder().build()

      InterstitialAd.load(
        appContext,
        adUnitId,
        adRequest,
        object : InterstitialAdLoadCallback() {
          override fun onAdLoaded(ad: InterstitialAd) {
            loadInFlight.set(false)
            interstitialAd = ad
            _status.value = InterstitialAdStatus.READY
            attachCallbacks(ad, appContext)
          }

          override fun onAdFailedToLoad(loadAdError: LoadAdError) {
            loadInFlight.set(false)
            interstitialAd = null
            _status.value = InterstitialAdStatus.FAILED
            Log.d(TAG, "Interstitial ad failed to load: ${loadAdError.message}")
          }
        },
      )
    } catch (t: Throwable) {
      loadInFlight.set(false)
      interstitialAd = null
      _status.value = InterstitialAdStatus.FAILED
      Log.w(TAG, "Interstitial ad load threw", t)
    }
  }

  private fun attachCallbacks(ad: InterstitialAd, appContext: Context) {
    ad.fullScreenContentCallback =
      object : FullScreenContentCallback() {
        override fun onAdShowedFullScreenContent() {
          interstitialAd = null
          _status.value = InterstitialAdStatus.SHOWING
        }

        override fun onAdDismissedFullScreenContent() {
          interstitialAd = null
          _status.value = InterstitialAdStatus.IDLE
          onAdClosedCallback?.invoke()
          onAdClosedCallback = null
          preloadAdOnMain(appContext)
        }

        override fun onAdFailedToShowFullScreenContent(adError: AdError) {
          interstitialAd = null
          _status.value = InterstitialAdStatus.FAILED
          Log.d(TAG, "Interstitial failed to show: ${adError.message}")
          onAdClosedCallback?.invoke()
          onAdClosedCallback = null
          preloadAdOnMain(appContext)
        }
      }
  }

  /**
   * Shows the preloaded interstitial immediately if available and the hosting [Activity] is alive.
   * Always safe to call even while offline or when an ad hasn't loaded yet.
   */
  fun showIfReady(activity: Activity, onAdClosedOrSkipped: () -> Unit = {}): Boolean {
    if (shouldSkipAdSdkInitialization() || activity.isFinishing || activity.isDestroyed) {
      onAdClosedOrSkipped()
      return false
    }

    val readyAd = interstitialAd
    if (readyAd == null) {
      preloadIfNeeded(activity.applicationContext)
      onAdClosedOrSkipped()
      return false
    }

    return try {
      interstitialAd = null
      onAdClosedCallback = onAdClosedOrSkipped
      _status.value = InterstitialAdStatus.SHOWING
      readyAd.show(activity)
      true
    } catch (t: Throwable) {
      Log.w(TAG, "Failed to display interstitial ad", t)
      interstitialAd = null
      onAdClosedCallback = null
      _status.value = InterstitialAdStatus.FAILED
      onAdClosedOrSkipped()
      false
    }
  }

  private fun shouldSkipAdSdkInitialization(): Boolean =
    isRobolectricRuntime() || isEmulatorRuntime()

  private fun isRobolectricRuntime(): Boolean =
    Build.FINGERPRINT.equals("robolectric", ignoreCase = true)

  private fun isEmulatorRuntime(): Boolean =
    Build.FINGERPRINT.startsWith("generic") ||
      Build.FINGERPRINT.startsWith("unknown") ||
      Build.FINGERPRINT.contains("emulator", ignoreCase = true) ||
      Build.FINGERPRINT.contains("cuttlefish", ignoreCase = true) ||
      Build.HARDWARE.contains("goldfish", ignoreCase = true) ||
      Build.HARDWARE.contains("ranchu", ignoreCase = true) ||
      Build.HARDWARE.contains("cutf", ignoreCase = true) ||
      Build.HARDWARE.contains("cuttlefish", ignoreCase = true) ||
      Build.HARDWARE.contains("qemu", ignoreCase = true) ||
      Build.HARDWARE.contains("vbox", ignoreCase = true) ||
      Build.BOARD.contains("cutf", ignoreCase = true) ||
      Build.DEVICE.startsWith("generic", ignoreCase = true) ||
      Build.DEVICE.contains("vsoc", ignoreCase = true) ||
      Build.DEVICE.contains("emu64", ignoreCase = true) ||
      Build.MODEL.contains("Emulator", ignoreCase = true) ||
      Build.MODEL.contains("Cuttlefish", ignoreCase = true) ||
      Build.MODEL.contains("Android SDK built for", ignoreCase = true) ||
      Build.MANUFACTURER.contains("Genymotion", ignoreCase = true) ||
      Build.PRODUCT.contains("sdk_gphone", ignoreCase = true) ||
      Build.PRODUCT.contains("google_sdk", ignoreCase = true) ||
      Build.PRODUCT.contains("cf_", ignoreCase = true) ||
      Build.PRODUCT.contains("cuttlefish", ignoreCase = true) ||
      Build.PRODUCT.contains("emulator", ignoreCase = true) ||
      Build.PRODUCT.contains("simulator", ignoreCase = true) ||
      Build.PRODUCT.contains("vbox", ignoreCase = true) ||
      Build.PRODUCT.equals("sdk", ignoreCase = true)

  companion object {
    private const val TAG = "AdMobInterstitial"
  }
}
