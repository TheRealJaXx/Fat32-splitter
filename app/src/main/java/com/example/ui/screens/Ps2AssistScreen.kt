package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Eject
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ads.InterstitialAdStatus
import com.example.engine.Ps2DriveGame
import com.example.engine.Ps2RootMode
import com.example.ui.Ps2ConnectionSlot
import com.example.ui.Ps2UiState
import com.example.ui.components.PsBiosSectionHeader
import com.example.ui.components.PsControllerSymbolsRow
import com.example.ui.components.psBevelFrame
import com.example.ui.theme.PsTheme

@Composable
fun Ps2AssistScreen(
  uiState: Ps2UiState,
  adStatus: InterstitialAdStatus = InterstitialAdStatus.IDLE,
  onSelectConnectionSlot: (Ps2ConnectionSlot) -> Unit = {},
  onPickFat32Drive: () -> Unit,
  onOpenFormatTab: () -> Unit,
  onSelectRootMode: (Ps2RootMode) -> Unit,
  onRefreshDriveLibrary: () -> Unit,
  onToggleAutoDownloadArtwork: (Boolean) -> Unit,
  onDownloadAllArtwork: () -> Unit,
  onDownloadSingleArtwork: (Ps2DriveGame) -> Unit,
  onInspectGame: (Ps2DriveGame) -> Unit = {},
  onDismissGameDetail: () -> Unit = {},
  onRequestDeleteGame: (Ps2DriveGame) -> Unit,
  onConfirmDeleteGame: () -> Unit,
  onDismissDeleteDialog: () -> Unit,
  onPickPs2Iso: () -> Unit,
  onClearPs2Iso: () -> Unit,
  onGameTitleChange: (String) -> Unit,
  onGameIdChange: (String) -> Unit,
  onSelectMediaType: (Int) -> Unit,
  onSelectSplitMode: (Boolean) -> Unit,
  onStartPs2Game: () -> Unit,
  onCancelPs2Game: () -> Unit,
  onDismissPs2TransferState: () -> Unit,
  onDismissStatus: () -> Unit,
  onOpenTutorial: () -> Unit = {},
  onSafelyEjectDrive: () -> Unit = {},
  onOpenStorageSettings: () -> Unit = {},
  onDismissEjectDialog: () -> Unit = {},
  // Slot 2 FTP callbacks
  onFtpHostChange: (String) -> Unit = {},
  onFtpPortChange: (String) -> Unit = {},
  onFtpUsernameChange: (String) -> Unit = {},
  onFtpPasswordChange: (String) -> Unit = {},
  onFtpRemotePathChange: (String) -> Unit = {},
  onToggleFtpAnonymous: (Boolean) -> Unit = {},
  onToggleFtpEditor: () -> Unit = {},
  onBrowseFtpFolders: () -> Unit = {},
  onNavigateFtpBrowser: (String) -> Unit = {},
  onNavigateFtpBrowserUp: () -> Unit = {},
  onConfirmFtpBrowserPath: () -> Unit = {},
  onDismissFtpBrowser: () -> Unit = {},
  onConnectFtpDrive: () -> Unit = {},
  onDisconnectFtpDrive: () -> Unit = {},
  onCreateOplFoldersOnFtp: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val isBusy = uiState.isBuilding || uiState.isInspecting || uiState.ftpIsConnecting
  val console = PsTheme.console

  Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
      modifier = Modifier.fillMaxSize().widthIn(max = 840.dp).testTag("ps2_options_list"),
      contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      item(key = "ps2_hero") {
        Card(
          modifier = Modifier.fillMaxWidth().psBevelFrame(cornerRadius = 8.dp, highlighted = true),
          shape = MaterialTheme.shapes.large,
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.90f)),
          border = null,
        ) {
          Column(modifier = Modifier.padding(18.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Surface(
                  color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.85f),
                  shape = MaterialTheme.shapes.extraSmall,
                  border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.55f)),
                ) {
                  Text(
                    text = "PS2 GAME MANAGER",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                  )
                }
                PsControllerSymbolsRow(symbolSize = 11.dp, spacing = 4.dp)
              }
              OutlinedButton(
                onClick = onOpenFormatTab,
                enabled = !isBusy,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.heightIn(min = 48.dp).testTag("ps2_format_fat32_button"),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Usb,
                  contentDescription = null,
                  modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Setup Drive")
              }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
              text = "Open2Loader Games",
              style = MaterialTheme.typography.headlineSmall,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
              text = "Manage PS2 ISOs & box art on a USB drive plugged into your phone or your router over FTP.",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedButton(
              onClick = onOpenTutorial,
              enabled = !isBusy,
              shape = MaterialTheme.shapes.small,
              modifier = Modifier.heightIn(min = 48.dp).testTag("ps2_tutorial_button"),
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text("How to Use (Tutorial)")
            }
          }
        }
      }

      uiState.buildError?.let { errorMsg ->
        item(key = "ps2_error") {
          Card(
            modifier = Modifier.fillMaxWidth().psBevelFrame(cornerRadius = 6.dp).testTag("ps2_error_card"),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f)),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
            shape = MaterialTheme.shapes.medium,
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(14.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = "Error",
                tint = MaterialTheme.colorScheme.error,
              )
              Spacer(modifier = Modifier.width(10.dp))
              Text(
                text = errorMsg,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f),
              )
              IconButton(onClick = onDismissStatus, modifier = Modifier.minimumInteractiveComponentSize()) {
                Icon(imageVector = Icons.Rounded.Close, contentDescription = "Dismiss")
              }
            }
          }
        }
      }

      item(key = "ps2_drive_target") {
        Card(
          modifier = Modifier.fillMaxWidth().psBevelFrame(cornerRadius = 6.dp),
          shape = MaterialTheme.shapes.medium,
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.88f)),
          border = null,
        ) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val badgeText =
              when {
                uiState.isFtpSlot -> if (uiState.ftpConnected) "FTP ONLINE" else "FTP OFFLINE"
                uiState.targetTreeUri != null -> "INSERTED"
                else -> "EMPTY SLOT"
              }
            PsBiosSectionHeader(
              title = "1. YOUR PS2 DRIVE",
              trailingBadge = badgeText,
              ledActive = uiState.hasActiveTarget,
            )

            // Memory Card Slot 1 (USB OTG) vs Slot 2 (Router FTP)
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              val slot1Selected = uiState.activeSlot == Ps2ConnectionSlot.SLOT_1_USB
              Card(
                onClick = { if (!isBusy) onSelectConnectionSlot(Ps2ConnectionSlot.SLOT_1_USB) },
                enabled = !isBusy,
                modifier =
                  Modifier
                    .weight(1f)
                    .psBevelFrame(cornerRadius = 4.dp, highlighted = slot1Selected)
                    .testTag("ps2_slot_1_usb"),
                shape = MaterialTheme.shapes.small,
                colors =
                  CardDefaults.cardColors(
                    containerColor =
                      if (slot1Selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                      else MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.85f)
                  ),
                border = null,
              ) {
                Column(
                  modifier = Modifier.padding(10.dp),
                  verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Text(
                      text = "SLOT 1",
                      style = MaterialTheme.typography.labelSmall,
                      color =
                        if (slot1Selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Canvas(modifier = Modifier.size(7.dp)) {
                      drawCircle(
                        color =
                          if (uiState.targetTreeUri != null) console.memoryLed
                          else console.bevelShadow.copy(alpha = 0.6f)
                      )
                    }
                  }
                  Text(
                    text = "USB Drive",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                  )
                  Text(
                    text = "Phone USB OTG",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }

              val slot2Selected = uiState.activeSlot == Ps2ConnectionSlot.SLOT_2_FTP
              Card(
                onClick = { if (!isBusy) onSelectConnectionSlot(Ps2ConnectionSlot.SLOT_2_FTP) },
                enabled = !isBusy,
                modifier =
                  Modifier
                    .weight(1f)
                    .psBevelFrame(cornerRadius = 4.dp, highlighted = slot2Selected)
                    .testTag("ps2_slot_2_ftp"),
                shape = MaterialTheme.shapes.small,
                colors =
                  CardDefaults.cardColors(
                    containerColor =
                      if (slot2Selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                      else MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.85f)
                  ),
                border = null,
              ) {
                Column(
                  modifier = Modifier.padding(10.dp),
                  verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Text(
                      text = "SLOT 2",
                      style = MaterialTheme.typography.labelSmall,
                      color =
                        if (slot2Selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Canvas(modifier = Modifier.size(7.dp)) {
                      drawCircle(
                        color =
                          if (uiState.ftpConnected) console.memoryLed
                          else console.bevelShadow.copy(alpha = 0.6f)
                      )
                    }
                  }
                  Text(
                    text = "FTP Drive",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                  )
                  Text(
                    text = "Router USB / Wi-Fi",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            }

            if (uiState.activeSlot == Ps2ConnectionSlot.SLOT_1_USB) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = uiState.usbTargetLabel ?: "No USB drive chosen",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  Text(
                    text =
                      if (uiState.targetDisplayName != null) {
                        "${uiState.driveLibrary?.games?.size ?: 0} game(s) found on drive"
                      } else {
                        "Select your FAT32 USB drive to add or view games"
                      },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                Spacer(modifier = Modifier.width(8.dp))
                OutlinedButton(
                  onClick = onPickFat32Drive,
                  enabled = !isBusy,
                  shape = MaterialTheme.shapes.small,
                  modifier = Modifier.heightIn(min = 48.dp).testTag("ps2_pick_drive_button"),
                ) {
                  if (uiState.isInspecting) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                  } else {
                    Icon(
                      imageVector = Icons.Rounded.FolderOpen,
                      contentDescription = null,
                      modifier = Modifier.size(16.dp),
                    )
                  }
                  Spacer(modifier = Modifier.width(6.dp))
                  Text(if (uiState.targetTreeUri == null) "Choose Drive" else "Change")
                }
              }

              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Ps2RootMode.entries.forEach { mode ->
                  val selected = uiState.rootMode == mode
                  FilterChip(
                    selected = selected,
                    onClick = { if (!isBusy) onSelectRootMode(mode) },
                    enabled = !isBusy,
                    label = {
                      Text(
                        if (mode == Ps2RootMode.DRIVE_ROOT) "USB Root (/)" else "PS2SMB Subfolder"
                      )
                    },
                    modifier = Modifier.weight(1f).testTag("ps2_game_root_${mode.id}"),
                  )
                }
              }

              if (uiState.targetTreeUri != null) {
                OutlinedButton(
                  onClick = onSafelyEjectDrive,
                  enabled = !isBusy && !uiState.isDownloadingAllArt,
                  shape = MaterialTheme.shapes.small,
                  modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("ps2_eject_drive_button"),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.Eject,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                  )
                  Spacer(modifier = Modifier.width(6.dp))
                  Text("Safely Eject Drive")
                }
              }
            } else {
              Ps2FtpConnectionPanel(
                uiState = uiState,
                isBusy = isBusy,
                onHostChange = onFtpHostChange,
                onPortChange = onFtpPortChange,
                onUsernameChange = onFtpUsernameChange,
                onPasswordChange = onFtpPasswordChange,
                onRemotePathChange = onFtpRemotePathChange,
                onToggleAnonymous = onToggleFtpAnonymous,
                onToggleEditor = onToggleFtpEditor,
                onBrowseFolders = onBrowseFtpFolders,
                onConnect = onConnectFtpDrive,
                onRefresh = onRefreshDriveLibrary,
                onDisconnect = onDisconnectFtpDrive,
                onCreateOplFolders = onCreateOplFoldersOnFtp,
              )
            }
          }
        }
      }

      item(key = "ps2_game_splitter") {
        Ps2GameSplitterCard(
          uiState = uiState,
          adStatus = adStatus,
          isBusy = isBusy,
          onPickPs2Iso = onPickPs2Iso,
          onClearPs2Iso = onClearPs2Iso,
          onGameTitleChange = onGameTitleChange,
          onGameIdChange = onGameIdChange,
          onSelectMediaType = onSelectMediaType,
          onSelectSplitMode = onSelectSplitMode,
          onStartPs2Game = onStartPs2Game,
          onCancelPs2Game = onCancelPs2Game,
          onDismissTransferState = onDismissPs2TransferState,
        )
      }

      uiState.driveLibrary?.let { library ->
        item(key = "ps2_drive_library") {
          Ps2DriveGamesCard(
            library = library,
            isFtpSlot = uiState.isFtpSlot,
            autoDownloadArtwork = uiState.autoDownloadArtwork,
            downloadingArtGameIds = uiState.downloadingArtGameIds,
            isDownloadingAllArt = uiState.isDownloadingAllArt,
            isBusy = isBusy,
            onRefresh = onRefreshDriveLibrary,
            onToggleAutoDownloadArtwork = onToggleAutoDownloadArtwork,
            onDownloadAllArtwork = onDownloadAllArtwork,
            onDownloadSingleArtwork = onDownloadSingleArtwork,
            onSelectGame = onInspectGame,
            onRequestDeleteGame = onRequestDeleteGame,
          )
        }
      }
    }

    if (uiState.showFtpBrowser) {
      Ps2FtpBrowseDialog(
        currentPath = uiState.ftpBrowsePath,
        entries = uiState.ftpBrowseEntries,
        isLoading = uiState.ftpIsBrowsing,
        errorMessage = uiState.ftpConnectionError,
        onNavigateUp = onNavigateFtpBrowserUp,
        onEnterFolder = onNavigateFtpBrowser,
        onConfirmFolder = onConfirmFtpBrowserPath,
        onDismiss = onDismissFtpBrowser,
      )
    }

    uiState.selectedGameForDetail?.let { detailGame ->
      Ps2GameDetailDialog(
        game = detailGame,
        isDownloadingArt = detailGame.id in uiState.downloadingArtGameIds,
        isBusy = isBusy,
        onDownloadAllArt = { onDownloadSingleArtwork(detailGame) },
        onRequestDelete = { onRequestDeleteGame(detailGame) },
        onDismiss = onDismissGameDetail,
      )
    }

    uiState.pendingDeleteGame?.let { gameToDelete ->
      Ps2DeleteGameDialog(
        game = gameToDelete,
        onConfirm = onConfirmDeleteGame,
        onDismiss = onDismissDeleteDialog,
      )
    }

    uiState.ejectedDriveLabel?.let { driveLabel ->
      PsSafeEjectDialog(
        driveLabel = driveLabel,
        onOpenStorageSettings = onOpenStorageSettings,
        onDismiss = onDismissEjectDialog,
      )
    }
  }
}
