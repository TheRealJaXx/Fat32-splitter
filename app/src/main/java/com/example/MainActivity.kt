package com.example

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.model.AppTab
import com.example.model.ThemeMode
import com.example.ui.FormatViewModel
import com.example.ui.MainViewModel
import com.example.ui.Ps2ViewModel
import com.example.ui.screens.FormatScreen
import com.example.ui.screens.Ps2AssistScreen
import com.example.ui.screens.SpecsScreen
import com.example.ui.theme.Split666Theme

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

  val darkTheme =
    when (uiState.settings.themeMode) {
      ThemeMode.SYSTEM -> isSystemInDarkTheme()
      ThemeMode.DARK -> true
      ThemeMode.LIGHT -> false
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

  val notificationPermLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
      // Foreground service runs regardless, notification shown if granted
    }

  fun requestNotificationsIfNeeded() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      val granted =
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
          PackageManager.PERMISSION_GRANTED
      if (!granted) {
        notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
      }
    }
  }

  Split666Theme(darkTheme = darkTheme) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
      val useRail = maxWidth >= 700.dp

      Scaffold(
        modifier = Modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
          CenterAlignedTopAppBar(
            title = {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                  text = stringResource(R.string.app_name),
                  style = MaterialTheme.typography.titleLarge,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                  color = MaterialTheme.colorScheme.primaryContainer,
                  shape = MaterialTheme.shapes.extraSmall,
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
              }
            },
            colors =
              TopAppBarDefaults.centerAlignedTopAppBarColors(
                containerColor = MaterialTheme.colorScheme.background,
                titleContentColor = MaterialTheme.colorScheme.onBackground,
              ),
          )
        },
        bottomBar = {
          if (!useRail) {
            NavigationBar(
              containerColor = MaterialTheme.colorScheme.surface,
              tonalElevation = 3.dp,
            ) {
              NavigationBarItem(
                selected = uiState.activeTab == AppTab.PS2,
                onClick = { viewModel.selectTab(AppTab.PS2) },
                icon = {
                  Icon(Icons.Rounded.SportsEsports, contentDescription = "Open2Loader PS2 games")
                },
                label = { Text(stringResource(R.string.tab_ps2)) },
                modifier = Modifier.testTag("nav_tab_ps2"),
              )
              NavigationBarItem(
                selected = uiState.activeTab == AppTab.FORMAT,
                onClick = { viewModel.selectTab(AppTab.FORMAT) },
                icon = {
                  Icon(Icons.Rounded.Usb, contentDescription = "Format drive and OPL folders")
                },
                label = { Text(stringResource(R.string.tab_format)) },
                modifier = Modifier.testTag("nav_tab_format"),
              )
              NavigationBarItem(
                selected = uiState.activeTab == AppTab.SPECS,
                onClick = { viewModel.selectTab(AppTab.SPECS) },
                icon = {
                  Icon(Icons.Rounded.Settings, contentDescription = "Settings and guide")
                },
                label = { Text(stringResource(R.string.tab_tools)) },
                modifier = Modifier.testTag("nav_tab_specs"),
              )
            }
          }
        },
      ) { innerPadding ->
        Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
          if (useRail) {
            NavigationRail(
              modifier = Modifier.fillMaxHeight(),
              containerColor = MaterialTheme.colorScheme.surface,
            ) {
              NavigationRailItem(
                selected = uiState.activeTab == AppTab.PS2,
                onClick = { viewModel.selectTab(AppTab.PS2) },
                icon = {
                  Icon(Icons.Rounded.SportsEsports, contentDescription = "Open2Loader PS2 games")
                },
                label = { Text(stringResource(R.string.tab_ps2)) },
                modifier = Modifier.testTag("rail_tab_ps2"),
              )
              NavigationRailItem(
                selected = uiState.activeTab == AppTab.FORMAT,
                onClick = { viewModel.selectTab(AppTab.FORMAT) },
                icon = {
                  Icon(Icons.Rounded.Usb, contentDescription = "Format drive and OPL folders")
                },
                label = { Text(stringResource(R.string.tab_format)) },
                modifier = Modifier.testTag("rail_tab_format"),
              )
              NavigationRailItem(
                selected = uiState.activeTab == AppTab.SPECS,
                onClick = { viewModel.selectTab(AppTab.SPECS) },
                icon = {
                  Icon(Icons.Rounded.Settings, contentDescription = "Settings and guide")
                },
                label = { Text(stringResource(R.string.tab_tools)) },
                modifier = Modifier.testTag("rail_tab_specs"),
              )
            }
          }

          Box(modifier = Modifier.weight(1f).fillMaxSize()) {
            when (uiState.activeTab) {
              AppTab.PS2 ->
                Ps2AssistScreen(
                  uiState = ps2UiState,
                  onPickFat32Drive = { ps2DriveLauncher.launch(null) },
                  onOpenFormatTab = {
                    formatViewModel.presetGptFat32()
                    viewModel.selectTab(AppTab.FORMAT)
                  },
                  onSelectRootMode = ps2ViewModel::selectRootMode,
                  onRefreshDriveLibrary = ps2ViewModel::refreshDriveLibrary,
                  onToggleAutoDownloadArtwork = ps2ViewModel::toggleAutoDownloadArtwork,
                  onDownloadAllArtwork = ps2ViewModel::downloadMissingArtwork,
                  onDownloadSingleArtwork = ps2ViewModel::downloadArtworkForGame,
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
                    requestNotificationsIfNeeded()
                    ps2ViewModel.startPs2GameJob()
                  },
                  onCancelPs2Game = ps2ViewModel::cancelPs2GameJob,
                  onDismissPs2TransferState = ps2ViewModel::dismissPs2TransferState,
                  onDismissStatus = ps2ViewModel::dismissStatus,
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
                )

              AppTab.SPECS ->
                SpecsScreen(
                  uiState = uiState,
                  onToggleOverwrite = viewModel::toggleOverwriteExisting,
                  onToggleVerifyChecksum = viewModel::toggleVerifyChecksums,
                  onToggleAutoDownloadArtwork = viewModel::toggleAutoDownloadArtwork,
                  onSelectThemeMode = viewModel::selectThemeMode,
                )
            }
          }
        }
      }
    }
  }
}
