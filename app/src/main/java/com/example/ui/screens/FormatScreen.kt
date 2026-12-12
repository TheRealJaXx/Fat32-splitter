package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Eject
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.engine.Ps2RootMode
import com.example.engine.Ps2SmbFolder
import com.example.engine.SplitNaming
import com.example.format.Fat32FileEntry
import com.example.format.FormatJobState
import com.example.format.PartitionScheme
import com.example.format.PartitionTableType
import com.example.format.TargetFilesystem
import com.example.format.UsbDriveInfo
import com.example.ui.FormatUiState
import com.example.ui.Ps2UiState
import com.example.ui.components.PsControllerSymbolsRow
import com.example.ui.components.PsMemoryCardGlyph
import com.example.ui.components.psBevelFrame
import com.example.ui.theme.PsTheme

@Composable
fun FormatScreen(
  uiState: FormatUiState,
  ps2UiState: Ps2UiState,
  onRefreshDevices: () -> Unit,
  onSelectDrive: (Int) -> Unit,
  onRequestPermission: (Int) -> Unit,
  onProbeDrive: (Int) -> Unit,
  onFormatForOpl: () -> Unit,
  onToggleAdvancedOptions: () -> Unit,
  onSelectPartitionTable: (PartitionTableType) -> Unit = {},
  onSelectFilesystem: (TargetFilesystem) -> Unit,
  onVolumeLabelChange: (String) -> Unit,
  onSelectClusterSize: (Int) -> Unit,
  onRequestFormat: () -> Unit,
  onUpdateConfirmTypedText: (String) -> Unit,
  onConfirmFormat: () -> Unit,
  onDismissConfirmDialog: () -> Unit,
  onDismissJobState: () -> Unit,
  onTestSafWriteAccess: () -> Unit,
  onDismissSafCheckResult: () -> Unit,
  onPickMountedDrive: () -> Unit,
  onSelectRootMode: (Ps2RootMode) -> Unit,
  onToggleFolder: (Ps2SmbFolder) -> Unit,
  onSelectDefaults: () -> Unit,
  onSelectAll: () -> Unit,
  onBuildFolders: () -> Unit,
  onDismissBuildStatus: () -> Unit,
  onPickFilesToCheck: () -> Unit,
  onClearCheckedFiles: () -> Unit,
  onSafelyEjectUsb: () -> Unit = {},
  onOpenDirectUsb: () -> Unit = {},
  onNavigateDirectFolder: (String) -> Unit = {},
  onNavigateDirectUp: () -> Unit = {},
  onPickDirectCopyFiles: () -> Unit = {},
  onOpenNewDirectFolderDialog: () -> Unit = {},
  onUpdateNewDirectFolderName: (String) -> Unit = {},
  onConfirmNewDirectFolder: () -> Unit = {},
  onDismissNewDirectFolderDialog: () -> Unit = {},
  onCreateFmcbAndOplDirectFolders: () -> Unit = {},
  onDeleteDirectEntry: (Fat32FileEntry) -> Unit = {},
  onDismissDirectUsbError: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val isBusy = uiState.isFormatting
  val selectedDrive = uiState.selectedDrive
  var showFolderCustomization by rememberSaveable { mutableStateOf(false) }
  var showDriveChecks by rememberSaveable { mutableStateOf(false) }

  Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
      modifier = Modifier.fillMaxSize().widthIn(max = 840.dp).testTag("format_options_list"),
      contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      item(key = "format_hero") {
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
                  color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f),
                  shape = MaterialTheme.shapes.extraSmall,
                  border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.55f)),
                ) {
                  Text(
                    text = "USB SETUP & OPL FOLDERS",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                  )
                }
                PsControllerSymbolsRow(symbolSize = 11.dp, spacing = 4.dp)
              }
              OutlinedButton(
                onClick = onRefreshDevices,
                enabled = !isBusy,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.heightIn(min = 48.dp).testTag("refresh_usb_button"),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Refresh,
                  contentDescription = "Scan for USB drives",
                  modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Scan USB")
              }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
              text = "Prepare Your USB Drive",
              style = MaterialTheme.typography.headlineSmall,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
              text = "Format a USB drive for PS2 OPL, then create your OPL game folders here.",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }

      if (uiState.jobState !is FormatJobState.Idle) {
        item(key = "format_job_status") {
          FormatJobStatusCard(
            jobState = uiState.jobState,
            onDismiss = onDismissJobState,
          )
        }
      }

      item(key = "format_usb_section") {
        Card(
          modifier = Modifier.fillMaxWidth().psBevelFrame(cornerRadius = 6.dp),
          shape = MaterialTheme.shapes.medium,
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.88f)),
          border = null,
        ) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                PsMemoryCardGlyph(
                  tint = MaterialTheme.colorScheme.primary,
                  ledColor =
                    if (selectedDrive != null) PsTheme.console.memoryLed
                    else MaterialTheme.colorScheme.outline,
                )
                Text(
                  text = "1. FORMAT USB DRIVE",
                  style = MaterialTheme.typography.labelMedium,
                  color = MaterialTheme.colorScheme.primary,
                )
              }
              Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.8f),
                shape = MaterialTheme.shapes.extraSmall,
                modifier = Modifier.testTag("format_combo_badge"),
              ) {
                Text(
                  text = uiState.formatComboTitle,
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onPrimaryContainer,
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                )
              }
            }

            if (uiState.drives.isEmpty()) {
              Surface(
                modifier = Modifier.fillMaxWidth().psBevelFrame(cornerRadius = 4.dp).testTag("usb_empty_state"),
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.85f),
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth().padding(14.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.Usb,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(30.dp),
                  )
                  Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("No USB drive plugged in", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(
                      text = "Plug in your USB drive with a USB-C adapter and tap Scan USB.",
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                }
              }
            } else {
              uiState.drives.forEach { drive ->
                UsbDriveCard(
                  drive = drive,
                  selected = selectedDrive?.deviceId == drive.deviceId,
                  enabled = !isBusy,
                  onSelect = { onSelectDrive(drive.deviceId) },
                  onGrantPermission = { onRequestPermission(drive.deviceId) },
                  onProbe = { onProbeDrive(drive.deviceId) },
                )
              }
            }

            // Primary Simple Option: Format Drive for OPL
            Surface(
              modifier = Modifier.fillMaxWidth().psBevelFrame(cornerRadius = 5.dp, highlighted = true),
              shape = MaterialTheme.shapes.small,
              color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f),
            ) {
              Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.AutoFixHigh,
                    contentDescription = null,
                    tint = PsTheme.console.memoryLed,
                  )
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = "Format Drive for OPL (Recommended)",
                      style = MaterialTheme.typography.titleSmall,
                      fontWeight = FontWeight.Bold,
                    )
                    Text(
                      text = "Formats to MBR + FAT32 named PS2USB — works for FreeMcBoot apps, uLaunchELF, OPL & Android.",
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                }

                Button(
                  onClick = onFormatForOpl,
                  enabled = !isBusy && selectedDrive != null,
                  modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("format_for_opl_button"),
                  shape = MaterialTheme.shapes.small,
                ) {
                  Icon(imageVector = Icons.Rounded.DeleteForever, contentDescription = null)
                  Spacer(modifier = Modifier.width(8.dp))
                  Text(
                    text =
                      when {
                        isBusy -> "Formatting USB Drive..."
                        selectedDrive == null -> "Plug In USB Drive to Format"
                        !selectedDrive.hasPermission -> "Grant USB Access"
                        !selectedDrive.probed -> "Inspect Drive"
                        else -> "Format Drive for OPL"
                      },
                    style = MaterialTheme.typography.labelLarge,
                  )
                }
              }
            }

            if (selectedDrive != null) {
              OutlinedButton(
                onClick = onSafelyEjectUsb,
                enabled = !isBusy,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("format_eject_usb_button"),
              ) {
                Icon(imageVector = Icons.Rounded.Eject, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Safely Eject USB")
              }
            }
          }
        }
      }

      item(key = "toggle_advanced_format_row") {
        TextButton(
          onClick = onToggleAdvancedOptions,
          modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("toggle_advanced_format_button"),
        ) {
          Text(if (uiState.showAdvancedOptions) "Hide Advanced Format Options" else "Advanced Format Options (FAT32 / exFAT / NTFS)")
          Spacer(modifier = Modifier.width(4.dp))
          Icon(
            imageVector = if (uiState.showAdvancedOptions) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
            contentDescription = null,
          )
        }
      }

      if (uiState.showAdvancedOptions) {
        item(key = "adv_partition_table_header") {
          Text(
            text = "PARTITION TABLE",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }

        items(items = PartitionTableType.entries, key = { "pt_${it.id}" }) { pt ->
          val selected = uiState.partitionTable == pt
          Card(
            onClick = { if (!isBusy) onSelectPartitionTable(pt) },
            enabled = !isBusy,
            modifier =
              Modifier
                .fillMaxWidth()
                .psBevelFrame(cornerRadius = 4.dp, highlighted = selected)
                .testTag("partition_table_${pt.id}"),
            shape = MaterialTheme.shapes.small,
            colors =
              CardDefaults.cardColors(
                containerColor =
                  if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                  else MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.88f)
              ),
            border = null,
          ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(pt.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Surface(
                  color =
                    if (pt == PartitionTableType.MBR) MaterialTheme.colorScheme.tertiaryContainer
                    else MaterialTheme.colorScheme.secondaryContainer,
                  shape = MaterialTheme.shapes.extraSmall,
                ) {
                  Text(
                    text = if (pt == PartitionTableType.MBR) "FreeMcBoot & OPL" else ">2 TB / Modern",
                    style = MaterialTheme.typography.labelSmall,
                    color =
                      if (pt == PartitionTableType.MBR) MaterialTheme.colorScheme.onTertiaryContainer
                      else MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                  )
                }
              }
              Text(
                text = pt.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }

        if (uiState.partitionTable == PartitionTableType.GPT) {
          item(key = "adv_gpt_fmcb_warning") {
            Surface(
              modifier = Modifier.fillMaxWidth(),
              shape = MaterialTheme.shapes.small,
              color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.6f)),
            ) {
              Row(
                modifier = Modifier.padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Icon(
                  imageVector = Icons.Rounded.WarningAmber,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.secondary,
                )
                Text(
                  text = "FreeMcBoot (FMCB) and uLaunchELF cannot read GPT drives. Switch to MBR + FAT32 if loading PS2 apps or ELF homebrew.",
                  style = MaterialTheme.typography.bodySmall,
                )
              }
            }
          }
        }

        item(key = "adv_fs_header") {
          Text(
            text = "FILESYSTEM (${uiState.partitionTable.shortLabel} PARTITION TABLE)",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }

        items(items = TargetFilesystem.entries, key = { "fs_${it.id}" }) { fs ->
          val selected = uiState.filesystem == fs
          Card(
            onClick = { if (!isBusy) onSelectFilesystem(fs) },
            enabled = !isBusy,
            modifier =
              Modifier
                .fillMaxWidth()
                .psBevelFrame(cornerRadius = 4.dp, highlighted = selected)
                .testTag("fs_option_${fs.id}"),
            shape = MaterialTheme.shapes.small,
            colors =
              CardDefaults.cardColors(
                containerColor =
                  if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                  else MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.88f)
              ),
            border = null,
          ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(fs.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Surface(
                  color =
                    if (fs.androidRwSupported) MaterialTheme.colorScheme.tertiaryContainer
                    else MaterialTheme.colorScheme.secondaryContainer,
                  shape = MaterialTheme.shapes.extraSmall,
                ) {
                  Text(
                    text = fs.badge,
                    style = MaterialTheme.typography.labelSmall,
                    color =
                      if (fs.androidRwSupported) MaterialTheme.colorScheme.onTertiaryContainer
                      else MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                  )
                }
              }
              Text(
                text = fs.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }

        item(key = "adv_volume_cluster_card") {
          Card(
            modifier = Modifier.fillMaxWidth().psBevelFrame(cornerRadius = 6.dp),
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.88f)),
            border = null,
          ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
              OutlinedTextField(
                value = uiState.volumeLabel,
                onValueChange = onVolumeLabelChange,
                enabled = !isBusy,
                singleLine = true,
                shape = MaterialTheme.shapes.small,
                label = { Text("Drive Name (Volume Label)") },
                modifier = Modifier.fillMaxWidth().testTag("volume_label_input"),
              )

              Text(
                text = "CLUSTER SIZE",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )

              Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                uiState.filesystem.clusterOptionsBytes.forEach { clusterBytes ->
                  FilterChip(
                    selected = uiState.clusterSizeBytes == clusterBytes,
                    onClick = { if (!isBusy) onSelectClusterSize(clusterBytes) },
                    enabled = !isBusy,
                    label = {
                      Text("${clusterBytes / 1024}K", style = MaterialTheme.typography.labelMedium)
                    },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("cluster_${clusterBytes / 1024}k"),
                  )
                }
              }

              if (uiState.filesystem == TargetFilesystem.NTFS) {
                Surface(
                  modifier = Modifier.fillMaxWidth(),
                  shape = MaterialTheme.shapes.small,
                  color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.25f),
                  border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.55f)),
                ) {
                  Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                  ) {
                    Icon(imageVector = Icons.Rounded.WarningAmber, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    Text(
                      text = "Most Android phones mount NTFS read-only. Pick FAT32 for PS2 OPL and copying files on Android.",
                      style = MaterialTheme.typography.bodySmall,
                    )
                  }
                }
              }

              OutlinedButton(
                onClick = onRequestFormat,
                enabled = !isBusy && selectedDrive != null,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("format_drive_button"),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
              ) {
                Icon(imageVector = Icons.Rounded.DeleteForever, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Format to ${uiState.formatComboTitle}")
              }
            }
          }
        }
      }

      item(key = "direct_usb_manager_card") {
        DirectUsbManagerCard(
          selectedDrive = selectedDrive,
          directUsb = uiState.directUsb,
          isFormatBusy = isBusy,
          onOpenDirectUsb = onOpenDirectUsb,
          onNavigateFolder = onNavigateDirectFolder,
          onNavigateUp = onNavigateDirectUp,
          onPickFilesToCopy = onPickDirectCopyFiles,
          onOpenNewFolderDialog = onOpenNewDirectFolderDialog,
          onNewFolderNameChange = onUpdateNewDirectFolderName,
          onConfirmNewFolder = onConfirmNewDirectFolder,
          onDismissNewFolderDialog = onDismissNewDirectFolderDialog,
          onCreateFmcbAndOplFolders = onCreateFmcbAndOplDirectFolders,
          onDeleteEntry = onDeleteDirectEntry,
          onDismissError = onDismissDirectUsbError,
        )
      }

      oplFoldersSection(
        ps2UiState = ps2UiState,
        safCheckResult = uiState.safCheckResult,
        isBusy = isBusy,
        showFolderCustomization = showFolderCustomization,
        showDriveChecks = showDriveChecks,
        onToggleFolderCustomization = { showFolderCustomization = !showFolderCustomization },
        onToggleDriveChecks = { showDriveChecks = !showDriveChecks },
        onPickTargetDrive = onPickMountedDrive,
        onSelectRootMode = onSelectRootMode,
        onToggleFolder = onToggleFolder,
        onSelectDefaults = onSelectDefaults,
        onSelectAll = onSelectAll,
        onBuildFolders = onBuildFolders,
        onDismissBuildStatus = onDismissBuildStatus,
        onTestSafWriteAccess = onTestSafWriteAccess,
        onDismissSafCheckResult = onDismissSafCheckResult,
        onPickFilesToCheck = onPickFilesToCheck,
        onClearCheckedFiles = onClearCheckedFiles,
      )
    }

    if (uiState.showConfirmDialog && selectedDrive != null) {
      FormatTypedConfirmDialog(
        drive = selectedDrive,
        formatComboTitle = uiState.formatComboTitle,
        volumeLabel = uiState.volumeLabel,
        typedText = uiState.confirmTypedText,
        canExecute = uiState.isConfirmPhraseMatched,
        onTypedTextChange = onUpdateConfirmTypedText,
        onConfirm = onConfirmFormat,
        onDismiss = onDismissConfirmDialog,
      )
    }
  }
}

@Composable
private fun UsbDriveCard(
  drive: UsbDriveInfo,
  selected: Boolean,
  enabled: Boolean,
  onSelect: () -> Unit,
  onGrantPermission: () -> Unit,
  onProbe: () -> Unit,
) {
  Card(
    onClick = onSelect,
    enabled = enabled,
    modifier =
      Modifier
        .fillMaxWidth()
        .psBevelFrame(cornerRadius = 4.dp, highlighted = selected)
        .testTag("usb_drive_card_${drive.deviceId}"),
    shape = MaterialTheme.shapes.small,
    colors =
      CardDefaults.cardColors(
        containerColor =
          if (selected) MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f)
          else MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.86f)
      ),
    border = null,
  ) {
    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(
          imageVector = Icons.Rounded.Storage,
          contentDescription = null,
          tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.size(22.dp),
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = drive.displayTitle,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          if (drive.probed) {
            Text(
              text = "${SplitNaming.formatBytesHuman(drive.capacityBytes)} • ${drive.detectedScheme.label}",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }

      if (!drive.probed) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text =
              drive.probeError
                ?: if (drive.hasPermission) "Tap Inspect to read drive size"
                else "Permission needed to access USB drive",
            style = MaterialTheme.typography.bodySmall,
            color = if (drive.probeError != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary,
            modifier = Modifier.weight(1f),
          )
          Spacer(modifier = Modifier.width(8.dp))
          OutlinedButton(
            onClick = if (drive.hasPermission) onProbe else onGrantPermission,
            enabled = enabled,
            modifier = Modifier.heightIn(min = 48.dp).testTag("usb_grant_probe_button"),
          ) {
            Icon(imageVector = Icons.Rounded.LockOpen, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(if (drive.hasPermission) "Inspect" else "Allow USB")
          }
        }
      }
    }
  }
}

@Composable
private fun FormatJobStatusCard(
  jobState: FormatJobState,
  onDismiss: () -> Unit,
) {
  when (jobState) {
    is FormatJobState.Probing -> {
      Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        shape = MaterialTheme.shapes.medium,
      ) {
        Row(
          modifier = Modifier.padding(16.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.5.dp)
          Text("Reading ${jobState.deviceTitle}...", style = MaterialTheme.typography.bodyMedium)
        }
      }
    }

    is FormatJobState.Formatting -> {
      Card(
        modifier = Modifier.fillMaxWidth().testTag("format_running_card"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
        shape = MaterialTheme.shapes.medium,
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = "FORMATTING TO ${jobState.partitionTable.shortLabel} + ${jobState.filesystem.title}",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
          )
          Text(jobState.deviceTitle, style = MaterialTheme.typography.titleSmall)
          Text(
            text = jobState.stageLabel,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          LinearProgressIndicator(
            progress = { jobState.progress.coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
            strokeCap = StrokeCap.Round,
          )
        }
      }
    }

    is FormatJobState.Completed -> {
      Card(
        modifier = Modifier.fillMaxWidth().testTag("format_completed_card"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f)),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary),
        shape = MaterialTheme.shapes.medium,
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(14.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            imageVector = Icons.Rounded.CheckCircle,
            contentDescription = "Format complete",
            tint = MaterialTheme.colorScheme.tertiary,
            modifier = Modifier.size(28.dp),
          )
          Spacer(modifier = Modifier.width(12.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "Drive Ready (${jobState.formatComboLabel})",
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.Bold,
            )
            Text(
              text =
                "Open USB Files (Direct) below to copy FreeMcBoot .elf apps and folders immediately — even if Android blocks writes to MBR sticks.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          IconButton(onClick = onDismiss, modifier = Modifier.minimumInteractiveComponentSize()) {
            Icon(imageVector = Icons.Rounded.Close, contentDescription = "Dismiss")
          }
        }
      }
    }

    is FormatJobState.Failed -> {
      Card(
        modifier = Modifier.fillMaxWidth().testTag("format_failed_card"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
        shape = MaterialTheme.shapes.medium,
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(14.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            imageVector = Icons.Rounded.ErrorOutline,
            contentDescription = "Format failed",
            tint = MaterialTheme.colorScheme.error,
          )
          Spacer(modifier = Modifier.width(12.dp))
          Text(
            text = jobState.message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.weight(1f),
          )
          IconButton(onClick = onDismiss, modifier = Modifier.minimumInteractiveComponentSize()) {
            Icon(imageVector = Icons.Rounded.Close, contentDescription = "Dismiss")
          }
        }
      }
    }

    FormatJobState.Idle -> Unit
  }
}

@Composable
private fun FormatTypedConfirmDialog(
  drive: UsbDriveInfo,
  formatComboTitle: String,
  volumeLabel: String,
  typedText: String,
  canExecute: Boolean,
  onTypedTextChange: (String) -> Unit,
  onConfirm: () -> Unit,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    shape = MaterialTheme.shapes.medium,
    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    modifier = Modifier.psBevelFrame(cornerRadius = 6.dp),
    icon = {
      Icon(
        imageVector = Icons.Rounded.DeleteForever,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.error,
      )
    },
    title = {
      Text("Erase & Format Drive?", style = MaterialTheme.typography.titleLarge)
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(
          color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f),
          shape = MaterialTheme.shapes.small,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
        ) {
          Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(drive.displayTitle, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(
              text =
                "${SplitNaming.formatBytesHuman(drive.capacityBytes)} • $formatComboTitle • ${volumeLabel.ifBlank { "PS2USB" }}",
              style = MaterialTheme.typography.labelMedium,
            )
            Text(
              text = "ALL FILES ON THIS USB DRIVE WILL BE ERASED.",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.error,
            )
          }
        }

        Text(
          text = "Type ${FormatUiState.REQUIRED_CONFIRM_PHRASE} to erase and prepare this drive:",
          style = MaterialTheme.typography.bodyMedium,
        )

        OutlinedTextField(
          value = typedText,
          onValueChange = onTypedTextChange,
          singleLine = true,
          placeholder = { Text(FormatUiState.REQUIRED_CONFIRM_PHRASE) },
          isError = typedText.isNotEmpty() && !canExecute,
          modifier = Modifier.fillMaxWidth().testTag("confirm_format_text_input"),
        )
      }
    },
    confirmButton = {
      Button(
        onClick = onConfirm,
        enabled = canExecute,
        colors =
          ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.error,
            contentColor = MaterialTheme.colorScheme.onError,
          ),
        modifier = Modifier.heightIn(min = 48.dp).testTag("confirm_format_execute_button"),
      ) {
        Text("Erase & Format")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
        Text("Cancel")
      }
    },
  )
}
