package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DriveFolderUpload
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FilePresent
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.SportsEsports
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
import com.example.engine.Ps2RootMode
import com.example.engine.Ps2SmbFolder
import com.example.engine.SplitNaming
import com.example.ui.Ps2UiState
import com.example.ui.components.PsBiosSectionHeader
import com.example.ui.components.psBevelFrame
import com.example.ui.theme.PsTheme

fun LazyListScope.oplFoldersSection(
  ps2UiState: Ps2UiState,
  safCheckResult: Pair<Boolean, String>?,
  isBusy: Boolean,
  showFolderCustomization: Boolean,
  showDriveChecks: Boolean,
  onToggleFolderCustomization: () -> Unit,
  onToggleDriveChecks: () -> Unit,
  onPickTargetDrive: () -> Unit,
  onSelectRootMode: (Ps2RootMode) -> Unit,
  onToggleFolder: (Ps2SmbFolder) -> Unit,
  onSelectDefaults: () -> Unit,
  onSelectAll: () -> Unit,
  onBuildFolders: () -> Unit,
  onDismissBuildStatus: () -> Unit,
  onTestSafWriteAccess: () -> Unit,
  onDismissSafCheckResult: () -> Unit,
  onPickFilesToCheck: () -> Unit,
  onClearCheckedFiles: () -> Unit,
) {
  item(key = "opl_folders_card") {
    Card(
      modifier =
        Modifier
          .fillMaxWidth()
          .psBevelFrame(cornerRadius = 6.dp)
          .testTag("opl_folders_card"),
      shape = MaterialTheme.shapes.medium,
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.88f)),
      border = null,
    ) {
      Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PsBiosSectionHeader(
          title = "3. OPL FOLDERS (IF MOUNTED)",
          trailingBadge = "${ps2UiState.selectedFolders.size} SELECTED",
          ledActive = ps2UiState.targetTreeUri != null,
        )
        Text(
          text = "Create the DVD, CD, and ART folders on your formatted USB drive.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        // Mounted drive chooser (shared with PS2 tab)
        Surface(
          modifier = Modifier.fillMaxWidth().psBevelFrame(cornerRadius = 4.dp),
          shape = MaterialTheme.shapes.small,
          color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.88f),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = ps2UiState.usbTargetLabel ?: "No mounted drive chosen",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text =
                  if (ps2UiState.targetDisplayName != null) {
                    "${ps2UiState.existingUpperFolderNames.size} OPL folder(s) present"
                  } else {
                    "After formatting, replug USB and pick it here"
                  },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Spacer(modifier = Modifier.width(8.dp))
            OutlinedButton(
              onClick = onPickTargetDrive,
              enabled = !isBusy && !ps2UiState.isBuilding,
              modifier = Modifier.heightIn(min = 48.dp).testTag("format_pick_mounted_drive_button"),
            ) {
              if (ps2UiState.isInspecting) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
              } else {
                Icon(imageVector = Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
              }
              Spacer(modifier = Modifier.width(6.dp))
              Text(if (ps2UiState.targetTreeUri == null) "Choose Drive" else "Change")
            }
          }
        }

        // Root mode selector
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Ps2RootMode.entries.forEach { mode ->
            val selected = ps2UiState.rootMode == mode
            Card(
              onClick = { if (!isBusy && !ps2UiState.isBuilding) onSelectRootMode(mode) },
              enabled = !isBusy && !ps2UiState.isBuilding,
              modifier =
                Modifier
                  .weight(1f)
                  .psBevelFrame(cornerRadius = 4.dp, highlighted = selected)
                  .testTag("ps2_root_mode_${mode.id}"),
              shape = MaterialTheme.shapes.small,
              colors =
                CardDefaults.cardColors(
                  containerColor =
                    if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                    else MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.85f)
                ),
              border = null,
            ) {
              Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                  text = if (mode == Ps2RootMode.DRIVE_ROOT) "USB Root (/)" else "PS2SMB Folder",
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.Bold,
                )
                Text(
                  text = if (mode == Ps2RootMode.DRIVE_ROOT) "Direct PS2 USB" else "Router / PS2SMB Share",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }

        ps2UiState.lastBuildSummary?.let { summary ->
          OplFolderResultBanner(summary = summary, onDismiss = onDismissBuildStatus)
        }

        ps2UiState.buildError?.let { errorMsg ->
          Surface(
            modifier = Modifier.fillMaxWidth().testTag("ps2_error_card"),
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(10.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(imageVector = Icons.Rounded.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
              Spacer(modifier = Modifier.width(8.dp))
              Text(text = errorMsg, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
              IconButton(onClick = onDismissBuildStatus, modifier = Modifier.minimumInteractiveComponentSize()) {
                Icon(imageVector = Icons.Rounded.Close, contentDescription = "Dismiss")
              }
            }
          }
        }

        Button(
          onClick = onBuildFolders,
          enabled = !isBusy && !ps2UiState.isBuilding && ps2UiState.targetTreeUri != null && ps2UiState.selectedFolders.isNotEmpty(),
          modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("ps2_build_folders_button"),
          shape = MaterialTheme.shapes.small,
        ) {
          if (ps2UiState.isBuilding) {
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
                ps2UiState.isBuilding -> "Creating OPL Folders..."
                ps2UiState.targetTreeUri == null -> "Choose Drive Above First"
                else -> "Create OPL Folders (${ps2UiState.selectedFolders.size})"
              },
            style = MaterialTheme.typography.labelLarge,
          )
        }
      }
    }
  }

  item(key = "toggle_customize_folders_row") {
    TextButton(
      onClick = onToggleFolderCustomization,
      modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("toggle_customize_folders_button"),
    ) {
      Text(
        text =
          if (showFolderCustomization) "Hide Folder List"
          else "Customize Folders (${ps2UiState.selectedFolders.size}/${Ps2SmbFolder.entries.size})",
      )
      Spacer(modifier = Modifier.width(4.dp))
      Icon(
        imageVector = if (showFolderCustomization) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
        contentDescription = null,
      )
    }
  }

  if (showFolderCustomization) {
    item(key = "opl_folders_quick_select") {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
      ) {
        TextButton(
          onClick = onSelectDefaults,
          enabled = !isBusy && !ps2UiState.isBuilding,
          modifier = Modifier.heightIn(min = 48.dp).testTag("ps2_defaults_button"),
        ) {
          Text("Defaults")
        }
        TextButton(
          onClick = onSelectAll,
          enabled = !isBusy && !ps2UiState.isBuilding,
          modifier = Modifier.heightIn(min = 48.dp).testTag("ps2_select_all_button"),
        ) {
          Text("All")
        }
      }
    }

    items(items = Ps2SmbFolder.entries, key = { "opl_folder_${it.folderName}" }) { folder ->
      val checked = folder in ps2UiState.selectedFolders
      val alreadyExists = folder.folderName.uppercase() in ps2UiState.existingUpperFolderNames
      Card(
        onClick = { if (!isBusy && !ps2UiState.isBuilding) onToggleFolder(folder) },
        enabled = !isBusy && !ps2UiState.isBuilding,
        modifier =
          Modifier
            .fillMaxWidth()
            .psBevelFrame(cornerRadius = 4.dp, highlighted = checked)
            .testTag("ps2_folder_${folder.folderName}"),
        shape = MaterialTheme.shapes.small,
        colors =
          CardDefaults.cardColors(
            containerColor =
              if (checked) MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f)
              else MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.85f)
          ),
        border = null,
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Checkbox(
            checked = checked,
            onCheckedChange = { if (!isBusy && !ps2UiState.isBuilding) onToggleFolder(folder) },
          )
          Column(modifier = Modifier.weight(1f)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text("${folder.folderName}/", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
              if (ps2UiState.targetTreeUri != null) {
                Text(
                  text = if (alreadyExists) "Exists" else "Missing",
                  style = MaterialTheme.typography.labelSmall,
                  color =
                    if (alreadyExists) MaterialTheme.colorScheme.tertiary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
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
  }

  item(key = "toggle_drive_checks_row") {
    TextButton(
      onClick = onToggleDriveChecks,
      modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("toggle_drive_checks_button"),
    ) {
      Text(if (showDriveChecks) "Hide Drive Checks" else "Test Drive Write Access & Files")
      Spacer(modifier = Modifier.width(4.dp))
      Icon(
        imageVector = if (showDriveChecks) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
        contentDescription = null,
      )
    }
  }

  if (showDriveChecks) {
    item(key = "opl_drive_checks_card") {
      Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
      ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            OutlinedButton(
              onClick = onTestSafWriteAccess,
              enabled = !isBusy,
              modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("verify_saf_write_button"),
            ) {
              Icon(imageVector = Icons.Rounded.DriveFolderUpload, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Test Write")
            }
            OutlinedButton(
              onClick = onPickFilesToCheck,
              enabled = !isBusy,
              modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("ps2_check_files_button"),
            ) {
              Icon(imageVector = Icons.Rounded.SportsEsports, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Check ISOs")
            }
          }

          safCheckResult?.let { (writable, message) ->
            Surface(
              modifier = Modifier.fillMaxWidth(),
              shape = MaterialTheme.shapes.small,
              color =
                if (writable) MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f)
                else MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth().padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Icon(
                  imageVector = if (writable) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                  contentDescription = null,
                  tint = if (writable) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(text = message, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                IconButton(onClick = onDismissSafCheckResult, modifier = Modifier.minimumInteractiveComponentSize()) {
                  Icon(imageVector = Icons.Rounded.Close, contentDescription = "Dismiss check")
                }
              }
            }
          }

          if (ps2UiState.checkedFiles.isNotEmpty()) {
            ps2UiState.checkedFiles.forEach { item ->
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
                  Spacer(modifier = Modifier.width(8.dp))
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
              Text("Clear Checked Files")
            }
          }
        }
      }
    }
  }
}

@Composable
private fun OplFolderResultBanner(
  summary: Ps2BuildSummary,
  onDismiss: () -> Unit,
) {
  Surface(
    modifier = Modifier.fillMaxWidth().testTag("ps2_build_success_card"),
    shape = MaterialTheme.shapes.small,
    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        imageVector = Icons.Rounded.CheckCircle,
        contentDescription = "OPL folders ready",
        tint = MaterialTheme.colorScheme.tertiary,
      )
      Spacer(modifier = Modifier.width(8.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text("OPL Folders Ready", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Text(
          text =
            buildString {
              append("Drive: ${summary.targetPathLabel}")
              if (summary.createdFolders.isNotEmpty()) {
                append("\nCreated: ${summary.createdFolders.joinToString(", ")}")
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
