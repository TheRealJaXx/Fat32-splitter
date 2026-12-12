package com.example

import android.Manifest
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ads.AdMobInterstitialManager
import com.example.ads.TransferAdCoordinator
import com.example.model.AppTab
import com.example.model.ThemeMode
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.ui.graphics.Color
import com.example.ui.FormatViewModel
import com.example.ui.MainViewModel
import com.example.ui.Ps2ViewModel
import com.example.ui.components.PsControllerSymbolsRow
import com.example.ui.components.PsMemoryCardBackdrop
import com.example.ui.components.PsMemoryCardGlyph
import com.example.ui.screens.FormatScreen
import com.example.ui.screens.Ps2AssistScreen
import com.example.ui.screens.SpecsScreen
import android.provider.Settings
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material3.IconButton
import com.example.ui.screens.PsStartupSplashScreen
import com.example.ui.screens.PsTutorialDialog
import com.example.ui.screens.PsUserAgreementDialog
import com.example.ui.theme.Open2LoaderTheme
import com.example.ui.theme.PsTheme

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    setContent {
      Ps2AssistApp()
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Ps2AssistApp(
  viewModel: MainViewModel = viewModel(),
  formatViewModel: FormatViewModel = viewModel(),
  ps2ViewModel: Ps2ViewModel = viewModel(),
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val formatUiState by formatViewModel.uiState.collectAsStateWithLifecycle()
  val ps2UiState by ps2ViewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val snackbarHostState = remember { SnackbarHostState() }
  val adManager = remember { AdMobInterstitialManager() }
  val adStatus by adManager.status.collectAsStateWithLifecycle()

  val darkTheme =
    when (uiState.settings.themeMode) {
      ThemeMode.SYSTEM -> isSystemInDarkTheme()
      ThemeMode.DARK -> true
      ThemeMode.LIGHT -> false
    }

  LaunchedEffect(context) {
    adManager.initializeAndPreload(context)
  }

  LaunchedEffect(Unit) {
    formatViewModel.events.collect { msg ->
      snackbarHostState.showSnackbar(msg)
    }
  }

  LaunchedEffect(Unit) {
    ps2ViewModel.events.collect { msg ->
      snackbarHostState.showSnackbar(msg)
    }
  }

  // Register USB attach / detach / permission BroadcastReceiver cleanly
  DisposableEffect(context) {
    val receiver =
      object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
          when (intent?.action) {
            FormatViewModel.ACTION_USB_PERMISSION -> {
              val device =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                  intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
                } else {
                  @Suppress("DEPRECATION")
                  intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
                }
              val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
              formatViewModel.onUsbPermissionResult(device, granted)
            }
            UsbManager.ACTION_USB_DEVICE_ATTACHED,
            UsbManager.ACTION_USB_DEVICE_DETACHED -> {
              formatViewModel.refreshDevices()
            }
          }
        }
      }

    val filter =
      IntentFilter().apply {
        addAction(FormatViewModel.ACTION_USB_PERMISSION)
        addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
        addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
      }
    ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
    onDispose {
      runCatching { context.unregisterReceiver(receiver) }
    }
  }

  // Back button from secondary tabs returns to primary PS2 tab
  BackHandler(enabled = uiState.activeTab != AppTab.PS2) {
    viewModel.selectTab(AppTab.PS2)
  }

  val verifySafWriteLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
      uri?.let(formatViewModel::verifySafWriteAccess)
    }

  val ps2DriveLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
      uri?.let(ps2ViewModel::onTargetDrivePicked)
    }

  val ps2GameIsoLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      uri?.let(ps2ViewModel::onPs2IsoPicked)
    }

  val ps2CheckFilesLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
      ps2ViewModel.checkPs2Files(uris)
    }

  val directUsbCopyFilesLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
      formatViewModel.copyDocumentsToDirectUsb(uris)
    }

  var pendingAdAfterPermission by remember { mutableStateOf(false) }

  val notificationPermLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
      if (pendingAdAfterPermission) {
        pendingAdAfterPermission = false
        context.findActivity()?.let { activity ->
          adManager.showIfReady(activity)
        }
      }
    }

  fun requestNotificationsIfNeeded(): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      val granted =
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
          PackageManager.PERMISSION_GRANTED
      if (!granted) {
        notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        return true
      }
    }
    return false
  }

  Open2LoaderTheme(darkTheme = darkTheme) {
    val console = PsTheme.console
    PsMemoryCardBackdrop(modifier = Modifier.fillMaxSize()) {
      if (!uiState.splashDismissed) {
        PsStartupSplashScreen(onContinue = viewModel::dismissSplash)
      } else {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
          val useRail = maxWidth >= 700.dp

          Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
              Column {
                CenterAlignedTopAppBar(
                  title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                      PsMemoryCardGlyph(
                        tint = MaterialTheme.colorScheme.primary,
                        ledColor = console.memoryLed,
                      )
                      Spacer(modifier = Modifier.width(8.dp))
                      Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleLarge,
                      )
                      Spacer(modifier = Modifier.width(8.dp))
                      Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                        shape = MaterialTheme.shapes.extraSmall,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                      ) {
                        Text(
                          text =
                            when (uiState.activeTab) {
                              AppTab.PS2 -> "GAMES"
                              AppTab.FORMAT -> "DRIVE SETUP"
                              AppTab.SPECS -> "SETTINGS"
                            },
                          style = MaterialTheme.typography.labelSmall,
                          color = MaterialTheme.colorScheme.onPrimaryContainer,
                          modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                      }
                      Spacer(modifier = Modifier.width(8.dp))
                      PsControllerSymbolsRow(symbolSize = 10.dp, spacing = 4.dp)
                    }
                  },
                  actions = {
                    IconButton(
                      onClick = viewModel::openTutorial,
                      modifier = Modifier.testTag("topbar_tutorial_button"),
                    ) {
                      Icon(
                        imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                        contentDescription = stringResource(R.string.action_tutorial),
                      )
                    }
                  },
                  colors =
                    TopAppBarDefaults.centerAlignedTopAppBarColors(
                      containerColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.9f),
                      titleContentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                )
                HorizontalDivider(
                  thickness = 1.dp,
                  color = console.bevelHighlight.copy(alpha = if (console.isDark) 0.28f else 0.75f),
                )
              }
            },
            bottomBar = {
              if (!useRail) {
                Column {
                  HorizontalDivider(
                    thickness = 1.dp,
                    color = console.bevelHighlight.copy(alpha = if (console.isDark) 0.30f else 0.8f),
                  )
                  NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.95f),
                    tonalElevation = 0.dp,
                  ) {
                    val navColors =
                      NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.primary,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                        indicatorColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                    NavigationBarItem(
                      selected = uiState.activeTab == AppTab.PS2,
                      onClick = { viewModel.selectTab(AppTab.PS2) },
                      icon = {
                        Icon(Icons.Rounded.SportsEsports, contentDescription = "Open2Loader PS2 games")
                      },
                      label = { Text(stringResource(R.string.tab_ps2)) },
                      colors = navColors,
                      modifier = Modifier.testTag("nav_tab_ps2"),
                    )
                    NavigationBarItem(
                      selected = uiState.activeTab == AppTab.FORMAT,
                      onClick = { viewModel.selectTab(AppTab.FORMAT) },
                      icon = {
                        Icon(Icons.Rounded.Usb, contentDescription = "Format drive and OPL folders")
                      },
                      label = { Text(stringResource(R.string.tab_format)) },
                      colors = navColors,
                      modifier = Modifier.testTag("nav_tab_format"),
                    )
                    NavigationBarItem(
                      selected = uiState.activeTab == AppTab.SPECS,
                      onClick = { viewModel.selectTab(AppTab.SPECS) },
                      icon = {
                        Icon(Icons.Rounded.Settings, contentDescription = "Settings and guide")
                      },
                      label = { Text(stringResource(R.string.tab_tools)) },
                      colors = navColors,
                      modifier = Modifier.testTag("nav_tab_specs"),
                    )
                  }
                }
              }
            },
          ) { innerPadding ->
            Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
              if (useRail) {
                NavigationRail(
                  modifier = Modifier.fillMaxHeight(),
                  containerColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.94f),
                ) {
                  val railColors =
                    NavigationRailItemDefaults.colors(
                      selectedIconColor = MaterialTheme.colorScheme.primary,
                      selectedTextColor = MaterialTheme.colorScheme.primary,
                      indicatorColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                      unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                      unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  NavigationRailItem(
                    selected = uiState.activeTab == AppTab.PS2,
                    onClick = { viewModel.selectTab(AppTab.PS2) },
                    icon = {
                      Icon(Icons.Rounded.SportsEsports, contentDescription = "Open2Loader PS2 games")
                    },
                    label = { Text(stringResource(R.string.tab_ps2)) },
                    colors = railColors,
                    modifier = Modifier.testTag("rail_tab_ps2"),
                  )
                  NavigationRailItem(
                    selected = uiState.activeTab == AppTab.FORMAT,
                    onClick = { viewModel.selectTab(AppTab.FORMAT) },
                    icon = {
                      Icon(Icons.Rounded.Usb, contentDescription = "Format drive and OPL folders")
                    },
                    label = { Text(stringResource(R.string.tab_format)) },
                    colors = railColors,
                    modifier = Modifier.testTag("rail_tab_format"),
                  )
                  NavigationRailItem(
                    selected = uiState.activeTab == AppTab.SPECS,
                    onClick = { viewModel.selectTab(AppTab.SPECS) },
                    icon = {
                      Icon(Icons.Rounded.Settings, contentDescription = "Settings and guide")
                    },
                    label = { Text(stringResource(R.string.tab_tools)) },
                    colors = railColors,
                    modifier = Modifier.testTag("rail_tab_specs"),
                  )
                }
              }

              Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                when (uiState.activeTab) {
                  AppTab.PS2 ->
                    Ps2AssistScreen(
                      uiState = ps2UiState,
                      adStatus = adStatus,
                      onSelectConnectionSlot = ps2ViewModel::selectConnectionSlot,
                      onPickFat32Drive = { ps2DriveLauncher.launch(null) },
                      onOpenFormatTab = {
                        formatViewModel.presetGptFat32()
                        viewModel.selectTab(AppTab.FORMAT)
                      },
                      onSelectRootMode = ps2ViewModel::selectRootMode,
                      onRefreshDriveLibrary = { ps2ViewModel.refreshDriveLibrary(autoFetchArt = false) },
                      onToggleAutoDownloadArtwork = ps2ViewModel::toggleAutoDownloadArtwork,
                      onDownloadAllArtwork = ps2ViewModel::downloadMissingArtwork,
                      onDownloadSingleArtwork = ps2ViewModel::downloadArtworkForGame,
                      onInspectGame = ps2ViewModel::inspectGameDetails,
                      onDismissGameDetail = ps2ViewModel::dismissGameDetails,
                      onRequestDeleteGame = ps2ViewModel::requestDeleteGame,
                      onConfirmDeleteGame = ps2ViewModel::confirmDeleteGame,
                      onDismissDeleteDialog = ps2ViewModel::dismissDeleteDialog,
                      onPickPs2Iso = { ps2GameIsoLauncher.launch(arrayOf("*/*")) },
                      onClearPs2Iso = ps2ViewModel::clearSelectedIso,
                      onGameTitleChange = ps2ViewModel::updateGameTitle,
                      onGameIdChange = ps2ViewModel::updateGameId,
                      onSelectMediaType = ps2ViewModel::selectMediaType,
                      onSelectSplitMode = ps2ViewModel::setSplitAsUlCfg,
                      onStartPs2Game = {
                        val launchedPermissionPrompt = requestNotificationsIfNeeded()
                        TransferAdCoordinator.launchTransferWithAd(
                          startBackgroundTransfer = { ps2ViewModel.startPs2GameJob() },
                          tryShowPreloadedAd = {
                            if (launchedPermissionPrompt) {
                              pendingAdAfterPermission = true
                              false
                            } else {
                              context.findActivity()?.let { activity ->
                                adManager.showIfReady(activity)
                              } ?: false
                            }
                          },
                        )
                      },
                      onCancelPs2Game = ps2ViewModel::cancelPs2GameJob,
                      onDismissPs2TransferState = ps2ViewModel::dismissPs2TransferState,
                      onDismissStatus = ps2ViewModel::dismissStatus,
                      onOpenTutorial = viewModel::openTutorial,
                      onSafelyEjectDrive = ps2ViewModel::safelyEjectDrive,
                      onOpenStorageSettings = { openAndroidStorageSettings(context) },
                      onDismissEjectDialog = ps2ViewModel::dismissEjectDialog,
                      onFtpHostChange = ps2ViewModel::updateFtpHost,
                      onFtpPortChange = ps2ViewModel::updateFtpPort,
                      onFtpUsernameChange = ps2ViewModel::updateFtpUsername,
                      onFtpPasswordChange = ps2ViewModel::updateFtpPassword,
                      onFtpRemotePathChange = ps2ViewModel::updateFtpRemotePath,
                      onToggleFtpAnonymous = ps2ViewModel::toggleFtpAnonymous,
                      onToggleFtpEditor = ps2ViewModel::toggleFtpEditor,
                      onBrowseFtpFolders = ps2ViewModel::openFtpBrowser,
                      onNavigateFtpBrowser = ps2ViewModel::navigateFtpBrowser,
                      onNavigateFtpBrowserUp = ps2ViewModel::navigateFtpBrowserUp,
                      onConfirmFtpBrowserPath = ps2ViewModel::confirmFtpBrowserPath,
                      onDismissFtpBrowser = ps2ViewModel::dismissFtpBrowser,
                      onConnectFtpDrive = { ps2ViewModel.connectFtpDrive(autoFetchArt = true) },
                      onDisconnectFtpDrive = ps2ViewModel::disconnectFtpDrive,
                      onCreateOplFoldersOnFtp = ps2ViewModel::createOplFoldersOnFtp,
                    )

                  AppTab.FORMAT ->
                    FormatScreen(
                      uiState = formatUiState,
                      ps2UiState = ps2UiState,
                      onRefreshDevices = formatViewModel::refreshDevices,
                      onSelectDrive = formatViewModel::selectDrive,
                      onRequestPermission = formatViewModel::requestUsbPermission,
                      onProbeDrive = formatViewModel::probeDrive,
                      onFormatForOpl = formatViewModel::formatDriveForOpl,
                      onToggleAdvancedOptions = formatViewModel::toggleAdvancedOptions,
                      onSelectPartitionTable = formatViewModel::selectPartitionTable,
                      onSelectFilesystem = formatViewModel::selectFilesystem,
                      onVolumeLabelChange = formatViewModel::updateVolumeLabel,
                      onSelectClusterSize = formatViewModel::selectClusterSize,
                      onRequestFormat = formatViewModel::openConfirmDialog,
                      onUpdateConfirmTypedText = formatViewModel::updateConfirmTypedText,
                      onConfirmFormat = {
                        requestNotificationsIfNeeded()
                        formatViewModel.executeConfirmedFormat()
                      },
                      onDismissConfirmDialog = formatViewModel::dismissConfirmDialog,
                      onDismissJobState = formatViewModel::dismissJobState,
                      onTestSafWriteAccess = { verifySafWriteLauncher.launch(null) },
                      onDismissSafCheckResult = formatViewModel::dismissSafCheckResult,
                      onPickMountedDrive = { ps2DriveLauncher.launch(null) },
                      onSelectRootMode = ps2ViewModel::selectRootMode,
                      onToggleFolder = ps2ViewModel::toggleFolder,
                      onSelectDefaults = ps2ViewModel::selectDefaultFolders,
                      onSelectAll = ps2ViewModel::selectAllFolders,
                      onBuildFolders = ps2ViewModel::buildFolders,
                      onDismissBuildStatus = ps2ViewModel::dismissStatus,
                      onPickFilesToCheck = { ps2CheckFilesLauncher.launch(arrayOf("*/*")) },
                      onClearCheckedFiles = ps2ViewModel::clearCheckedFiles,
                      onSafelyEjectUsb = formatViewModel::safelyEjectSelectedDrive,
                      onOpenDirectUsb = { formatViewModel.openDirectUsb() },
                      onNavigateDirectFolder = formatViewModel::navigateDirectUsb,
                      onNavigateDirectUp = formatViewModel::navigateDirectUsbUp,
                      onPickDirectCopyFiles = { directUsbCopyFilesLauncher.launch(arrayOf("*/*")) },
                      onOpenNewDirectFolderDialog = formatViewModel::openNewDirectFolderDialog,
                      onUpdateNewDirectFolderName = formatViewModel::updateNewFolderName,
                      onConfirmNewDirectFolder = { formatViewModel.createDirectUsbFolder() },
                      onDismissNewDirectFolderDialog = formatViewModel::dismissNewDirectFolderDialog,
                      onCreateFmcbAndOplDirectFolders = formatViewModel::createFmcbAndOplFoldersOnDirectUsb,
                      onDeleteDirectEntry = formatViewModel::deleteDirectUsbEntry,
                      onDismissDirectUsbError = formatViewModel::dismissDirectUsbError,
                    )

                  AppTab.SPECS ->
                    SpecsScreen(
                      uiState = uiState,
                      onToggleOverwrite = viewModel::toggleOverwriteExisting,
                      onToggleVerifyChecksum = viewModel::toggleVerifyChecksums,
                      onToggleAutoDownloadArtwork = viewModel::toggleAutoDownloadArtwork,
                      onSelectThemeMode = viewModel::selectThemeMode,
                      onOpenTutorial = viewModel::openTutorial,
                      onOpenUserAgreement = viewModel::openAgreementViewer,
                    )
                }
              }
            }
          }
        }

        if (uiState.settingsLoaded && !uiState.settings.acceptedUserAgreement) {
          PsUserAgreementDialog(
            isFirstLaunchGate = true,
            onAccept = viewModel::acceptUserAgreement,
            onDeclineOrClose = { context.findActivity()?.finish() },
          )
        }
      }

      if (uiState.showTutorial) {
        PsTutorialDialog(
          onDismiss = viewModel::closeTutorial,
          onNavigateToTab = viewModel::selectTab,
        )
      }

      if (uiState.showAgreementViewer) {
        PsUserAgreementDialog(
          isFirstLaunchGate = false,
          onAccept = viewModel::closeAgreementViewer,
          onDeclineOrClose = viewModel::closeAgreementViewer,
        )
      }
    }
  }
}

private fun openAndroidStorageSettings(context: Context) {
  val openedInternal =
    runCatching {
      context.startActivity(
        Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      )
    }.isSuccess
  if (!openedInternal) {
    runCatching {
      context.startActivity(
        Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      )
    }
  }
}

private tailrec fun Context.findActivity(): Activity? =
  when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
  }
