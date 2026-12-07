package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FilePresent
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.engine.Ps2BuildSummary
import com.example.engine.Ps2DriveLibrary
import com.example.engine.Ps2RootMode
import com.example.engine.Ps2SmbBuilder
import com.example.engine.Ps2SmbFolder
import com.example.engine.SplitNaming
import com.example.engine.UlCfgEntry
import com.example.ui.Ps2UiState

@Composable
fun Ps2AssistScreen(
  uiState: Ps2UiState,
  onPickFat32Drive: () -> Unit,
  onOpenFat32Formatter: () -> Unit,
  onSelectRootMode: (Ps2RootMode) -> Unit,
  onRefreshDriveLibrary: () -> Unit,
  onDeleteUlGame: (UlCfgEntry) -> Unit,
  onPickPs2Iso: () -> Unit,
  onClearPs2Iso: () -> Unit,
  onGameTitleChange: (String) -> Unit,
  onGameIdChange: (String) -> Unit,
  onSelectMediaType: (Int) -> Unit,
  onSelectSplitMode: (Boolean) -> Unit,
  onToggleVerifyChecksum: () -> Unit,
  onStartPs2Game: () -> Unit,
  onCancelPs2Game: () -> Unit,
  onDismissPs2TransferState: () -> Unit,
  onToggleFolder: (Ps2SmbFolder) -> Unit,
  onSelectDefaults: () -> Unit,
  onSelectAll: () -> Unit,
  onBuildFolders: () -> Unit,
  onPickFilesToCheck: () -> Unit,
  onClearCheckedFiles: () -> Unit,
  onDismissStatus: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val isBusy = uiState.isBuilding || uiState.isInspecting

  Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    Column(modifier = Modifier.fillMaxSize().widthIn(max = 840.dp)) {
      LazyColumn(
        modifier = Modifier.weight(1f).fillMaxWidth().testTag("ps2_options_list"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        item(key = "ps2_hero") {
          Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          ) {
            Column(modifier = Modifier.padding(18.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Surface(
                  color = MaterialTheme.colorScheme.tertiaryContainer,
                  shape = MaterialTheme.shapes.extraSmall,
                ) {
                  Text(
                    text = "FAT32 ONLY • OPL PS2SMB",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                  )
                }
                OutlinedButton(
                  onClick = onOpenFat32Formatter,
                  enabled = !isBusy,
                  modifier = Modifier.heightIn(min = 48.dp).testTag("ps2_format_fat32_button"),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.Usb,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                  )
                  Spacer(modifier = Modifier.width(6.dp))
                  Text("Format FAT32")
                }
              }
              Spacer(modifier = Modifier.height(10.dp))
              Text(
                text = "PS2 Assist (PS2SMB Builder)",
                style = MaterialTheme.typography.headlineSmall,
              )
              Spacer(modifier = Modifier.height(4.dp))
              Text(
                text =
                  "Builds standard Open PS2 Loader (OPL) PS2SMB folders cleanly on a FAT32 drive (max 4 GiB - 1 B per file).",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }

        uiState.lastBuildSummary?.let { summary ->
          item(key = "ps2_build_summary") {
            Ps2BuildResultCard(summary = summary, onDismiss = onDismissStatus)
          }
        }

        uiState.buildError?.let { errorMsg ->
          item(key = "ps2_build_error") {
            Card(
              modifier = Modifier.fillMaxWidth().testTag("ps2_error_card"),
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
                  contentDescription = "PS2 build error",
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
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
              Text(
                text = "1. TARGET FAT32 DRIVE OR FOLDER",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = uiState.effectiveTargetLabel ?: "No FAT32 drive selected",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  Text(
                    text =
                      if (uiState.targetDisplayName != null) {
                        "${uiState.existingUpperFolderNames.size} OPL folder(s) already detected at target"
                      } else {
                        "Pick your mounted MBR + FAT32 USB drive root"
                      },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                Spacer(modifier = Modifier.width(8.dp))
                OutlinedButton(
                  onClick = onPickFat32Drive,
                  enabled = !isBusy,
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
                  OutlinedCard(
                    onClick = { if (!isBusy) onSelectRootMode(mode) },
                    enabled = !isBusy,
                    modifier = Modifier.weight(1f).testTag("ps2_root_mode_${mode.id}"),
                    shape = MaterialTheme.shapes.small,
                    colors =
                      CardDefaults.outlinedCardColors(
                        containerColor =
                          if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                          else MaterialTheme.colorScheme.surfaceContainerLow
                      ),
                    border =
                      BorderStroke(
                        width = if (selected) 1.5.dp else 1.dp,
                        color =
                          if (selected) MaterialTheme.colorScheme.primary
                          else MaterialTheme.colorScheme.outlineVariant,
                      ),
                  ) {
                    Column(
                      modifier = Modifier.padding(10.dp),
                      verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                      Text(mode.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                      Text(
                        text =
                          if (mode == Ps2RootMode.PS2SMB_SUBFOLDER) "<Drive>/PS2SMB/*"
                          else "<Drive>/* (Direct USB)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                    }
                  }
                }
              }

              Text(
                text = uiState.rootMode.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }

        item(key = "ps2_game_splitter") {
          Ps2GameSplitterCard(
            uiState = uiState,
            isBusy = isBusy,
            onPickPs2Iso = onPickPs2Iso,
            onClearPs2Iso = onClearPs2Iso,
            onGameTitleChange = onGameTitleChange,
            onGameIdChange = onGameIdChange,
            onSelectMediaType = onSelectMediaType,
            onSelectSplitMode = onSelectSplitMode,
            onToggleVerifyChecksum = onToggleVerifyChecksum,
            onStartPs2Game = onStartPs2Game,
            onCancelPs2Game = onCancelPs2Game,
            onDismissTransferState = onDismissPs2TransferState,
          )
        }

        uiState.driveLibrary?.let { library ->
          item(key = "ps2_drive_library") {
            Ps2DriveLibraryCard(
              library = library,
              isBusy = isBusy,
              onRefresh = onRefreshDriveLibrary,
              onDeleteUlGame = onDeleteUlGame,
            )
          }
        }

        item(key = "ps2_folders_header") {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = "3. PS2SMB FOLDERS (${uiState.selectedFolders.size}/${Ps2SmbFolder.entries.size})",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
              TextButton(
                onClick = onSelectDefaults,
                enabled = !isBusy,
                modifier = Modifier.heightIn(min = 48.dp).testTag("ps2_defaults_button"),
              ) {
                Text("Defaults")
              }
              TextButton(
                onClick = onSelectAll,
                enabled = !isBusy,
                modifier = Modifier.heightIn(min = 48.dp).testTag("ps2_select_all_button"),
              ) {
                Text("All")
              }
            }
          }
        }

        items(items = Ps2SmbFolder.entries, key = { it.folderName }) { folder ->
          val checked = folder in uiState.selectedFolders
          val alreadyExists = folder.folderName.uppercase() in uiState.existingUpperFolderNames
          OutlinedCard(
            onClick = { if (!isBusy) onToggleFolder(folder) },
            enabled = !isBusy,
            modifier = Modifier.fillMaxWidth().testTag("ps2_folder_${folder.folderName}"),
            shape = MaterialTheme.shapes.medium,
            colors =
              CardDefaults.outlinedCardColors(
                containerColor =
                  if (checked) MaterialTheme.colorScheme.surfaceContainerHigh
                  else MaterialTheme.colorScheme.surfaceContainerLow
              ),
            border =
              BorderStroke(
                width = if (checked) 1.5.dp else 1.dp,
                color =
                  if (checked) MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
                  else MaterialTheme.colorScheme.outlineVariant,
              ),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Checkbox(
                checked = checked,
                onCheckedChange = { if (!isBusy) onToggleFolder(folder) },
                enabled = !isBusy,
              )
              Spacer(modifier = Modifier.width(6.dp))
              Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text(
                    text = "${folder.folderName}/",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                  )
                  Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (uiState.targetTreeUri != null) {
                      Surface(
                        color =
                          if (alreadyExists) MaterialTheme.colorScheme.tertiaryContainer
                          else MaterialTheme.colorScheme.surfaceContainerHighest,
                        shape = MaterialTheme.shapes.extraSmall,
                      ) {
                        Text(
                          text = if (alreadyExists) "Exists" else "Missing",
                          style = MaterialTheme.typography.labelSmall,
                          color =
                            if (alreadyExists) MaterialTheme.colorScheme.onTertiaryContainer
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                          modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                      }
                    }
                    Surface(
                      color = MaterialTheme.colorScheme.secondaryContainer,
                      shape = MaterialTheme.shapes.extraSmall,
                    ) {
                      Text(
                        text = folder.roleBadge,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                      )
                    }
                  }
                }
                Text(
                  text = folder.description,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }

        item(key = "ps2_fat32_file_checker") {
          Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = "FAT32 ISO & File Placement Check",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                  )
                  Text(
                    text = "Verify if PS2 ISOs fit FAT32 (4 GiB - 1 B max) and see whether they belong in CD/ or DVD/.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                Spacer(modifier = Modifier.width(8.dp))
                OutlinedButton(
                  onClick = onPickFilesToCheck,
                  enabled = !isBusy,
                  modifier = Modifier.heightIn(min = 48.dp).testTag("ps2_check_files_button"),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.SportsEsports,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                  )
                  Spacer(modifier = Modifier.width(6.dp))
                  Text("Check Files")
                }
              }

              if (uiState.checkedFiles.isNotEmpty()) {
                uiState.checkedFiles.forEach { item ->
                  Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.small,
                    color =
                      if (item.fitsFat32SingleFile) MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f)
                      else MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f),
                  ) {
                    Row(
                      modifier = Modifier.fillMaxWidth().padding(10.dp),
                      verticalAlignment = Alignment.CenterVertically,
                    ) {
                      Icon(
                        imageVector =
                          if (item.fitsFat32SingleFile) Icons.Rounded.FilePresent
                          else Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint =
                          if (item.fitsFat32SingleFile) MaterialTheme.colorScheme.tertiary
                          else MaterialTheme.colorScheme.error,
                      )
                      Spacer(modifier = Modifier.width(10.dp))
                      Column(modifier = Modifier.weight(1f)) {
                        Text(
                          text = "${item.fileName} (${SplitNaming.formatBytesHuman(item.sizeBytes)})",
                          style = MaterialTheme.typography.labelLarge,
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                          text = item.note,
                          style = MaterialTheme.typography.bodySmall,
                          color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                      }
                    }
                  }
                }
                TextButton(
                  onClick = onClearCheckedFiles,
                  modifier = Modifier.align(Alignment.End).heightIn(min = 48.dp),
                ) {
                  Text("Clear List")
                }
              }
            }
          }
        }
      }

      // Docked Action Bar
      Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 4.dp,
        shadowElevation = 6.dp,
      ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
          Button(
            onClick = onBuildFolders,
            enabled = !isBusy && uiState.targetTreeUri != null && uiState.selectedFolders.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("ps2_build_folders_button"),
            shape = MaterialTheme.shapes.medium,
          ) {
            if (uiState.isBuilding) {
              CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onPrimary,
              )
            } else {
              Icon(imageVector = Icons.Rounded.CreateNewFolder, contentDescription = null)
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text =
                when {
                  uiState.isBuilding -> "Creating PS2SMB Folders..."
                  uiState.targetTreeUri == null -> "Choose FAT32 Drive First"
                  uiState.selectedFolders.isEmpty() -> "Select Folders to Create"
                  else -> "Build ${uiState.selectedFolders.size} PS2SMB Folder(s)"
                },
              style = MaterialTheme.typography.labelLarge,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun Ps2BuildResultCard(
  summary: Ps2BuildSummary,
  onDismiss: () -> Unit,
) {
  Card(
    modifier = Modifier.fillMaxWidth().testTag("ps2_build_success_card"),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f)),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary),
    shape = MaterialTheme.shapes.medium,
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(14.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        imageVector = Icons.Rounded.CheckCircle,
        contentDescription = "PS2SMB ready",
        tint = MaterialTheme.colorScheme.tertiary,
        modifier = Modifier.size(28.dp),
      )
      Spacer(modifier = Modifier.width(12.dp))
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = "PS2SMB Structure Ready",
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
        )
        Text(
          text =
            buildString {
              append("Target: ${summary.targetPathLabel}")
              if (summary.createdFolders.isNotEmpty()) {
                append("\nCreated: ${summary.createdFolders.joinToString(", ")}")
              }
              if (summary.existingFolders.isNotEmpty()) {
                append("\nAlready present: ${summary.existingFolders.joinToString(", ")}")
              }
            },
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

@Composable
private fun Ps2DriveLibraryCard(
  library: Ps2DriveLibrary,
  isBusy: Boolean,
  onRefresh: () -> Unit,
  onDeleteUlGame: (UlCfgEntry) -> Unit,
) {
  Card(
    modifier = Modifier.fillMaxWidth().testTag("ps2_drive_library_card"),
    shape = MaterialTheme.shapes.medium,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "DRIVE GAMES (AUTO-SYNCED ul.cfg)",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Text(
            text =
              "${library.ulEntries.size} split (ul.cfg) • ${library.dvdIsos.size} DVD ISO • ${library.cdIsos.size} CD ISO",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
          )
        }
        IconButton(
          onClick = onRefresh,
          enabled = !isBusy,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("ps2_sync_library_button"),
        ) {
          Icon(imageVector = Icons.Rounded.Refresh, contentDescription = "Sync ul.cfg with drive")
        }
      }

      if (library.ulEntries.isEmpty() && library.dvdIsos.isEmpty() && library.cdIsos.isEmpty()) {
        Text(
          text = "No PS2 games detected at this target yet.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      } else {
        library.ulEntries.forEach { entry ->
          Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = entry.gameTitle,
                  style = MaterialTheme.typography.labelLarge,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  text =
                    "${entry.gameId} • ${if (entry.mediaTypeByte == Ps2SmbBuilder.PS2_MEDIA_CD) "CD" else "DVD"} • ${entry.partCount} part(s) in ul.cfg",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              IconButton(
                onClick = { onDeleteUlGame(entry) },
                enabled = !isBusy,
                modifier = Modifier.minimumInteractiveComponentSize(),
              ) {
                Icon(
                  imageVector = Icons.Rounded.DeleteOutline,
                  contentDescription = "Remove ${entry.gameTitle} and update ul.cfg",
                  tint = MaterialTheme.colorScheme.error,
                )
              }
            }
          }
        }
        if (library.dvdIsos.isNotEmpty() || library.cdIsos.isNotEmpty()) {
          val directCount = library.dvdIsos.size + library.cdIsos.size
          val previewNames = (library.dvdIsos.map { "DVD/$it" } + library.cdIsos.map { "CD/$it" }).take(3)
          Text(
            text = "Direct ISOs ($directCount): ${previewNames.joinToString(", ")}${if (directCount > 3) "…" else ""}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
  }
}
