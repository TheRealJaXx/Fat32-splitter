package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ftp.FtpPathUtils
import com.example.ftp.FtpRemoteEntry
import com.example.ui.Ps2UiState
import com.example.ui.components.PsBiosSectionHeader
import com.example.ui.components.psBevelFrame
import com.example.ui.theme.PsTheme

@Composable
fun Ps2FtpConnectionPanel(
  uiState: Ps2UiState,
  isBusy: Boolean,
  onHostChange: (String) -> Unit,
  onPortChange: (String) -> Unit,
  onUsernameChange: (String) -> Unit,
  onPasswordChange: (String) -> Unit,
  onRemotePathChange: (String) -> Unit,
  onToggleAnonymous: (Boolean) -> Unit,
  onToggleEditor: () -> Unit,
  onBrowseFolders: () -> Unit,
  onConnect: () -> Unit,
  onRefresh: () -> Unit,
  onDisconnect: () -> Unit,
  onCreateOplFolders: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var showPassword by rememberSaveable { mutableStateOf(false) }

  Column(
    modifier = modifier.fillMaxWidth().testTag("ps2_ftp_panel"),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    if (uiState.ftpConnected && uiState.ftpEffectiveBasePath != null) {
      Surface(
        modifier =
          Modifier
            .fillMaxWidth()
            .psBevelFrame(cornerRadius = 4.dp, highlighted = true)
            .testTag("ps2_ftp_connected_card"),
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.42f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.65f)),
      ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(
              modifier = Modifier.weight(1f),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.Router,
                contentDescription = null,
                tint = PsTheme.console.memoryLed,
                modifier = Modifier.size(20.dp),
              )
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = uiState.currentFtpConfig().displayEndpoint(uiState.ftpEffectiveBasePath),
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.Bold,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                val gameCount = uiState.driveLibrary?.games?.size ?: 0
                val folderCount = uiState.existingUpperFolderNames.size
                Text(
                  text = "$gameCount game(s) • $folderCount OPL folder(s) on router drive",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
            IconButton(
              onClick = onToggleEditor,
              modifier = Modifier.minimumInteractiveComponentSize().testTag("ps2_ftp_edit_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.Edit,
                contentDescription = "Edit FTP connection settings",
              )
            }
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            OutlinedButton(
              onClick = onRefresh,
              enabled = !isBusy && !uiState.ftpIsConnecting,
              shape = MaterialTheme.shapes.small,
              modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("ps2_ftp_refresh_button"),
            ) {
              Icon(imageVector = Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Scan")
            }
            OutlinedButton(
              onClick = onCreateOplFolders,
              enabled = !isBusy && !uiState.ftpIsConnecting,
              shape = MaterialTheme.shapes.small,
              modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("ps2_ftp_create_folders_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.CreateNewFolder,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text("OPL Dirs")
            }
            OutlinedButton(
              onClick = onDisconnect,
              enabled = !isBusy && !uiState.ftpIsConnecting,
              shape = MaterialTheme.shapes.small,
              modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("ps2_ftp_disconnect_button"),
            ) {
              Icon(imageVector = Icons.Rounded.LinkOff, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Disconnect")
            }
          }
        }
      }
    }

    if (!uiState.ftpConnected || uiState.showFtpEditor) {
      Surface(
        modifier = Modifier.fillMaxWidth().psBevelFrame(cornerRadius = 4.dp),
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.88f),
      ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(
            text = "Connect to the USB drive plugged into your router over Wi-Fi FTP.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            OutlinedTextField(
              value = uiState.ftpHost,
              onValueChange = onHostChange,
              enabled = !uiState.ftpIsConnecting,
              singleLine = true,
              label = { Text("Router IP / Host") },
              placeholder = { Text("192.168.1.1") },
              shape = MaterialTheme.shapes.small,
              modifier = Modifier.weight(1f).testTag("ps2_ftp_host_input"),
            )
            OutlinedTextField(
              value = uiState.ftpPortText,
              onValueChange = onPortChange,
              enabled = !uiState.ftpIsConnecting,
              singleLine = true,
              label = { Text("Port") },
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
              shape = MaterialTheme.shapes.small,
              modifier = Modifier.width(92.dp).testTag("ps2_ftp_port_input"),
            )
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            OutlinedTextField(
              value = uiState.ftpRemotePath,
              onValueChange = onRemotePathChange,
              enabled = !uiState.ftpIsConnecting,
              singleLine = true,
              label = { Text("USB Share Folder") },
              placeholder = { Text("/sda1/PS2SMB") },
              shape = MaterialTheme.shapes.small,
              modifier = Modifier.weight(1f).testTag("ps2_ftp_path_input"),
            )
            OutlinedButton(
              onClick = onBrowseFolders,
              enabled = !uiState.ftpIsConnecting && !uiState.ftpIsBrowsing,
              shape = MaterialTheme.shapes.small,
              modifier = Modifier.heightIn(min = 52.dp).testTag("ps2_ftp_browse_button"),
            ) {
              Icon(imageVector = Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Browse")
            }
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text("Guest / Anonymous FTP", style = MaterialTheme.typography.labelLarge)
              Text(
                text = "Turn off if your router requires a login",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Switch(
              checked = uiState.ftpAnonymous,
              onCheckedChange = onToggleAnonymous,
              enabled = !uiState.ftpIsConnecting,
              modifier = Modifier.testTag("ps2_ftp_anonymous_switch"),
            )
          }

          if (!uiState.ftpAnonymous) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              OutlinedTextField(
                value = uiState.ftpUsername,
                onValueChange = onUsernameChange,
                enabled = !uiState.ftpIsConnecting,
                singleLine = true,
                label = { Text("Username") },
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.weight(1f).testTag("ps2_ftp_username_input"),
              )
              OutlinedTextField(
                value = uiState.ftpPassword,
                onValueChange = onPasswordChange,
                enabled = !uiState.ftpIsConnecting,
                singleLine = true,
                label = { Text("Password") },
                visualTransformation =
                  if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                  IconButton(onClick = { showPassword = !showPassword }) {
                    Icon(
                      imageVector =
                        if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                      contentDescription = if (showPassword) "Hide password" else "Show password",
                    )
                  }
                },
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.weight(1f).testTag("ps2_ftp_password_input"),
              )
            }
          }

          uiState.ftpConnectionError?.let { ftpErr ->
            Surface(
              modifier = Modifier.fillMaxWidth().testTag("ps2_ftp_error_banner"),
              shape = MaterialTheme.shapes.small,
              color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth().padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Icon(
                  imageVector = Icons.Rounded.ErrorOutline,
                  contentDescription = "FTP error",
                  tint = MaterialTheme.colorScheme.error,
                )
                Text(
                  text = ftpErr,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onErrorContainer,
                  modifier = Modifier.weight(1f),
                )
              }
            }
          }

          Button(
            onClick = onConnect,
            enabled = !uiState.ftpIsConnecting && !isBusy,
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("ps2_ftp_connect_button"),
          ) {
            if (uiState.ftpIsConnecting) {
              CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onPrimary,
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text("Connecting to Router FTP...")
            } else {
              Icon(imageVector = Icons.Rounded.Router, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(8.dp))
              Text(if (uiState.ftpConnected) "Reconnect & Scan" else "Connect & Scan Drive")
            }
          }
        }
      }
    }
  }
}

@Composable
fun Ps2FtpBrowseDialog(
  currentPath: String,
  entries: List<FtpRemoteEntry>,
  isLoading: Boolean,
  errorMessage: String?,
  onNavigateUp: () -> Unit,
  onEnterFolder: (String) -> Unit,
  onConfirmFolder: () -> Unit,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    shape = RoundedCornerShape(6.dp),
    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    modifier = Modifier.psBevelFrame(cornerRadius = 6.dp, highlighted = true).testTag("ps2_ftp_browse_dialog"),
    title = {
      Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        PsBiosSectionHeader(
          title = "BROWSE ROUTER FTP",
          trailingBadge = "FOLDERS",
          ledActive = !isLoading,
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          IconButton(
            onClick = onNavigateUp,
            enabled = !isLoading && currentPath != "/",
            modifier = Modifier.minimumInteractiveComponentSize().testTag("ps2_ftp_browse_up_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
              contentDescription = "Parent folder",
            )
          }
          Text(
            text = currentPath,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
          )
        }
      }
    },
    text = {
      Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        errorMessage?.let { err ->
          Text(
            text = err,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
          )
        }
        when {
          isLoading -> {
            Row(
              modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
              horizontalArrangement = Arrangement.Center,
            ) {
              CircularProgressIndicator(modifier = Modifier.size(26.dp), strokeWidth = 2.5.dp)
            }
          }
          entries.isEmpty() -> {
            Text(
              text = "No subfolders inside $currentPath. Tap Use This Folder if your OPL files live here.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(vertical = 12.dp),
            )
          }
          else -> {
            LazyColumn(
              modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              items(items = entries, key = { it.name }) { entry ->
                Surface(
                  modifier =
                    Modifier
                      .fillMaxWidth()
                      .clickable { onEnterFolder(FtpPathUtils.joinPath(currentPath, entry.name)) }
                      .testTag("ps2_ftp_browse_entry_${entry.name}"),
                  shape = MaterialTheme.shapes.small,
                  color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.85f),
                ) {
                  Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                  ) {
                    Icon(
                      imageVector = Icons.Rounded.Folder,
                      contentDescription = null,
                      tint = MaterialTheme.colorScheme.primary,
                      modifier = Modifier.size(20.dp),
                    )
                    Text(
                      text = entry.name,
                      style = MaterialTheme.typography.bodyMedium,
                      fontWeight = FontWeight.Medium,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                      modifier = Modifier.weight(1f),
                    )
                  }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
              }
            }
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = onConfirmFolder,
        enabled = !isLoading,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.heightIn(min = 48.dp).testTag("ps2_ftp_browse_select_button"),
      ) {
        Text("Use This Folder")
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.heightIn(min = 48.dp).testTag("ps2_ftp_browse_cancel_button"),
      ) {
        Text("Cancel")
      }
    },
  )
}
