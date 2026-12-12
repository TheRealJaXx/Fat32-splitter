package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.engine.SplitNaming
import com.example.format.Fat32FileEntry
import com.example.format.UsbDriveInfo
import com.example.ui.DirectUsbBrowserState
import com.example.ui.components.PsBiosSectionHeader
import com.example.ui.components.psBevelFrame

@Composable
fun DirectUsbManagerCard(
  selectedDrive: UsbDriveInfo?,
  directUsb: DirectUsbBrowserState,
  isFormatBusy: Boolean,
  onOpenDirectUsb: () -> Unit,
  onNavigateFolder: (String) -> Unit,
  onNavigateUp: () -> Unit,
  onPickFilesToCopy: () -> Unit,
  onOpenNewFolderDialog: () -> Unit,
  onNewFolderNameChange: (String) -> Unit,
  onConfirmNewFolder: () -> Unit,
  onDismissNewFolderDialog: () -> Unit,
  onCreateFmcbAndOplFolders: () -> Unit,
  onDeleteEntry: (Fat32FileEntry) -> Unit,
  onDismissError: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val enabled = !isFormatBusy && !directUsb.busy && selectedDrive != null

  Card(
    modifier =
      modifier
        .fillMaxWidth()
        .psBevelFrame(cornerRadius = 6.dp, highlighted = directUsb.connected)
        .testTag("direct_usb_card"),
    shape = MaterialTheme.shapes.medium,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.88f)),
    border = null,
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      PsBiosSectionHeader(
        title = "2. DIRECT MBR / FAT32 USB COPIER",
        trailingBadge =
          if (directUsb.connected) "${directUsb.partitionScheme.label} • READY"
          else "BYPASSES ANDROID",
        ledActive = directUsb.connected,
      )

      Text(
        text =
          "Android often blocks writing to MBR drives. Open your MBR + FAT32 stick directly over USB here to create FreeMcBoot folders and copy .elf apps or files.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      if (!directUsb.connected) {
        Button(
          onClick = onOpenDirectUsb,
          enabled = !isFormatBusy && !directUsb.busy && selectedDrive != null,
          shape = MaterialTheme.shapes.small,
          modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("direct_usb_open_button"),
        ) {
          if (directUsb.busy) {
            CircularProgressIndicator(
              modifier = Modifier.size(18.dp),
              strokeWidth = 2.dp,
              color = MaterialTheme.colorScheme.onPrimary,
            )
          } else {
            Icon(imageVector = Icons.Rounded.FolderOpen, contentDescription = null)
          }
          Spacer(modifier = Modifier.width(8.dp))
          Text(
            text =
              when {
                selectedDrive == null -> "Plug In USB Drive Above First"
                directUsb.busy -> "Opening USB Files..."
                !selectedDrive.hasPermission -> "Grant USB Access to Browse"
                else -> "Open USB Files (Direct)"
              }
          )
        }
      } else {
        // Connected header bar with volume label, space & refresh
        Surface(
          modifier = Modifier.fillMaxWidth().psBevelFrame(cornerRadius = 4.dp),
          shape = MaterialTheme.shapes.small,
          color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.88f),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "${directUsb.volumeLabel} (${directUsb.partitionScheme.label} FAT32)",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text =
                  "Free ${SplitNaming.formatBytesHuman(directUsb.freeBytes)} of ${SplitNaming.formatBytesHuman(directUsb.totalBytes)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            IconButton(
              onClick = onOpenDirectUsb,
              enabled = enabled,
              modifier = Modifier.minimumInteractiveComponentSize().testTag("direct_usb_refresh_button"),
            ) {
              Icon(imageVector = Icons.Rounded.Refresh, contentDescription = "Refresh direct USB files")
            }
          }
        }

        // Current path bar with Up navigation
        Surface(
          modifier = Modifier.fillMaxWidth(),
          shape = MaterialTheme.shapes.small,
          color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            IconButton(
              onClick = onNavigateUp,
              enabled = enabled && directUsb.currentPath != "/",
              modifier = Modifier.minimumInteractiveComponentSize().testTag("direct_usb_up_button"),
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "Parent folder",
              )
            }
            Text(
              text = "USB:${directUsb.currentPath}",
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.SemiBold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f),
            )
          }
        }

        // Primary direct copy & folder actions
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Button(
            onClick = onPickFilesToCopy,
            enabled = enabled,
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("direct_usb_copy_files_button"),
          ) {
            Icon(imageVector = Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Copy Files Here", maxLines = 1, overflow = TextOverflow.Ellipsis)
          }

          OutlinedButton(
            onClick = onOpenNewFolderDialog,
            enabled = enabled,
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.heightIn(min = 48.dp).testTag("direct_usb_new_folder_button"),
          ) {
            Icon(imageVector = Icons.Rounded.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("New Folder")
          }
        }

        OutlinedButton(
          onClick = onCreateFmcbAndOplFolders,
          enabled = enabled,
          shape = MaterialTheme.shapes.small,
          modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("direct_usb_fmcb_folders_button"),
        ) {
          Icon(imageVector = Icons.Rounded.Apps, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("Create FreeMcBoot (APPS, BOOT) & OPL Folders")
        }

        if (directUsb.busy || directUsb.copyProgress != null) {
          Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
          ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Text(
                text = directUsb.copyProgress ?: "Working on USB drive...",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
              )
              LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
              )
            }
          }
        }

        if (directUsb.entries.isEmpty()) {
          Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.7f),
          ) {
            Text(
              text = "Empty folder. Tap Copy Files Here to add .elf apps, FreeMcBoot packages, or configs.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(12.dp),
            )
          }
        } else {
          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            directUsb.entries.forEach { entry ->
              DirectUsbEntryRow(
                entry = entry,
                enabled = enabled,
                onOpenFolder = { onNavigateFolder(entry.name) },
                onDelete = { onDeleteEntry(entry) },
              )
            }
          }
        }
      }

      directUsb.error?.let { err ->
        Surface(
          modifier = Modifier.fillMaxWidth().testTag("direct_usb_error_card"),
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
            Text(text = err, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            IconButton(onClick = onDismissError, modifier = Modifier.minimumInteractiveComponentSize()) {
              Icon(imageVector = Icons.Rounded.Close, contentDescription = "Dismiss error")
            }
          }
        }
      }
    }
  }

  if (directUsb.showNewFolderDialog) {
    AlertDialog(
      onDismissRequest = onDismissNewFolderDialog,
      shape = MaterialTheme.shapes.medium,
      containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
      modifier = Modifier.psBevelFrame(cornerRadius = 6.dp),
      title = { Text("New Folder on USB", style = MaterialTheme.typography.titleMedium) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = "Create inside ${directUsb.currentPath} (for example: APPS, BOOT, OPL)",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          OutlinedTextField(
            value = directUsb.newFolderName,
            onValueChange = onNewFolderNameChange,
            singleLine = true,
            label = { Text("Folder Name") },
            placeholder = { Text("APPS") },
            modifier = Modifier.fillMaxWidth().testTag("direct_usb_new_folder_input"),
          )
        }
      },
      confirmButton = {
        Button(
          onClick = onConfirmNewFolder,
          enabled = directUsb.newFolderName.trim().isNotEmpty(),
          modifier = Modifier.heightIn(min = 48.dp).testTag("direct_usb_new_folder_confirm"),
        ) {
          Text("Create")
        }
      },
      dismissButton = {
        TextButton(onClick = onDismissNewFolderDialog, modifier = Modifier.heightIn(min = 48.dp)) {
          Text("Cancel")
        }
      },
    )
  }
}

@Composable
private fun DirectUsbEntryRow(
  entry: Fat32FileEntry,
  enabled: Boolean,
  onOpenFolder: () -> Unit,
  onDelete: () -> Unit,
) {
  Card(
    onClick = { if (entry.isDirectory && enabled) onOpenFolder() },
    enabled = entry.isDirectory && enabled,
    modifier =
      Modifier
        .fillMaxWidth()
        .psBevelFrame(cornerRadius = 4.dp)
        .testTag("direct_usb_entry_${entry.name}"),
    shape = MaterialTheme.shapes.small,
    colors =
      CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.88f)
      ),
    border = null,
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        imageVector = if (entry.isDirectory) Icons.Rounded.Folder else Icons.Rounded.InsertDriveFile,
        contentDescription = if (entry.isDirectory) "Folder" else "File",
        tint =
          if (entry.isDirectory) MaterialTheme.colorScheme.primary
          else MaterialTheme.colorScheme.secondary,
        modifier = Modifier.size(20.dp),
      )
      Spacer(modifier = Modifier.width(10.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = if (entry.isDirectory) "${entry.name}/" else entry.name,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = if (entry.isDirectory) FontWeight.Bold else FontWeight.Medium,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text =
            if (entry.isDirectory) "Folder • Tap to open"
            else "${SplitNaming.formatBytesHuman(entry.sizeBytes)} • ${entry.shortName}",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      IconButton(
        onClick = onDelete,
        enabled = enabled,
        modifier = Modifier.minimumInteractiveComponentSize().testTag("direct_usb_delete_${entry.name}"),
      ) {
        Icon(
          imageVector = Icons.Rounded.DeleteOutline,
          contentDescription = "Delete ${entry.name}",
          tint = MaterialTheme.colorScheme.error,
        )
      }
    }
  }
}
