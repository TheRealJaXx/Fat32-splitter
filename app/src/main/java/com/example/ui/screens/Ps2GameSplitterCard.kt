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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FileCopy
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.engine.Ps2RootMode
import com.example.engine.Ps2SmbBuilder
import com.example.engine.SplitNaming
import com.example.model.TransferProgressState
import com.example.ui.Ps2UiState

@Composable
fun Ps2GameSplitterCard(
  uiState: Ps2UiState,
  isBusy: Boolean,
  onPickPs2Iso: () -> Unit,
  onClearPs2Iso: () -> Unit,
  onGameTitleChange: (String) -> Unit,
  onGameIdChange: (String) -> Unit,
  onSelectMediaType: (Int) -> Unit,
  onSelectSplitMode: (Boolean) -> Unit,
  onToggleVerifyChecksum: () -> Unit,
  onStartPs2Game: () -> Unit,
  onCancelPs2Game: () -> Unit,
  onDismissTransferState: () -> Unit,
) {
  val isRunning = uiState.ps2TransferState is TransferProgressState.Running

  Card(
    modifier = Modifier.fillMaxWidth().testTag("ps2_game_splitter_card"),
    shape = MaterialTheme.shapes.medium,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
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
            text = "2. PS2 GAME SPLITTER (OPL ul.cfg • FAT32)",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Text(
            text = "Split >4 GiB DVD9 ISOs into 1 GiB ul.* parts + ul.cfg, or copy <=4 GiB ISOs to CD/DVD.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Spacer(modifier = Modifier.width(8.dp))
        OutlinedButton(
          onClick = onPickPs2Iso,
          enabled = !isBusy && !isRunning,
          modifier = Modifier.heightIn(min = 48.dp).testTag("ps2_pick_iso_button"),
        ) {
          if (uiState.isParsingIso) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
          } else {
            Icon(
              imageVector = Icons.Rounded.Album,
              contentDescription = null,
              modifier = Modifier.size(16.dp),
            )
          }
          Spacer(modifier = Modifier.width(6.dp))
          Text(if (uiState.selectedIsoUri == null) "Pick PS2 ISO" else "Change ISO")
        }
      }

      if (uiState.selectedIsoName != null) {
        Surface(
          modifier = Modifier.fillMaxWidth(),
          shape = MaterialTheme.shapes.small,
          color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = Icons.Rounded.Album,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(modifier = Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = uiState.selectedIsoName,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text =
                  buildString {
                    append(SplitNaming.formatBytesHuman(uiState.selectedIsoSizeBytes))
                    append(
                      if (uiState.exceedsFat32SingleFile) {
                        " • Over 4 GiB FAT32 limit (ul.cfg split required)"
                      } else {
                        " • Fits FAT32 single file"
                      }
                    )
                    if (uiState.detectedFromSystemCnf) {
                      append(" • SYSTEM.CNF verified")
                    }
                  },
                style = MaterialTheme.typography.bodySmall,
                color =
                  if (uiState.exceedsFat32SingleFile) MaterialTheme.colorScheme.tertiary
                  else MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            if (!isRunning) {
              IconButton(
                onClick = onClearPs2Iso,
                modifier = Modifier.minimumInteractiveComponentSize(),
              ) {
                Icon(imageVector = Icons.Rounded.Close, contentDescription = "Clear selected PS2 ISO")
              }
            }
          }
        }

        // Transfer Mode Selection: OPL ul.cfg split vs Direct CD/DVD copy
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          val splitSelected = uiState.effectiveSplitAsUlCfg
          OutlinedCard(
            onClick = { if (!isRunning) onSelectSplitMode(true) },
            enabled = !isRunning,
            modifier = Modifier.weight(1f).testTag("ps2_mode_ul_split"),
            shape = MaterialTheme.shapes.small,
            colors =
              CardDefaults.outlinedCardColors(
                containerColor =
                  if (splitSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                  else MaterialTheme.colorScheme.surfaceContainerLow
              ),
            border =
              BorderStroke(
                width = if (splitSelected) 1.5.dp else 1.dp,
                color =
                  if (splitSelected) MaterialTheme.colorScheme.primary
                  else MaterialTheme.colorScheme.outlineVariant,
              ),
          ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
              Text("OPL ul.cfg Split", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
              Text(
                text = "${uiState.expectedUlPartCount} x 1 GiB ul.* + ul.cfg",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }

          val copySelected = !uiState.effectiveSplitAsUlCfg
          val copyAllowed = !uiState.exceedsFat32SingleFile && !isRunning
          OutlinedCard(
            onClick = { if (copyAllowed) onSelectSplitMode(false) },
            enabled = copyAllowed,
            modifier = Modifier.weight(1f).testTag("ps2_mode_direct_copy"),
            shape = MaterialTheme.shapes.small,
            colors =
              CardDefaults.outlinedCardColors(
                containerColor =
                  if (copySelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                  else MaterialTheme.colorScheme.surfaceContainerLow
              ),
            border =
              BorderStroke(
                width = if (copySelected) 1.5.dp else 1.dp,
                color =
                  if (copySelected) MaterialTheme.colorScheme.primary
                  else MaterialTheme.colorScheme.outlineVariant,
              ),
          ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
              Text("Direct ISO Copy", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
              Text(
                text =
                  if (uiState.exceedsFat32SingleFile) "Disabled (>4 GiB)"
                  else if (uiState.mediaTypeByte == Ps2SmbBuilder.PS2_MEDIA_CD) "Save intact to CD/"
                  else "Save intact to DVD/",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }

        // Game Title & ID fields for ul.cfg + media type selector
        OutlinedTextField(
          value = uiState.gameTitle,
          onValueChange = onGameTitleChange,
          enabled = !isRunning,
          singleLine = true,
          label = { Text("OPL Display Title (max 31 ASCII chars)") },
          modifier = Modifier.fillMaxWidth().testTag("ps2_game_title_input"),
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          OutlinedTextField(
            value = uiState.gameId,
            onValueChange = onGameIdChange,
            enabled = !isRunning,
            singleLine = true,
            label = { Text("Game ID (SLUS_203.12)") },
            modifier = Modifier.weight(1f).testTag("ps2_game_id_input"),
          )

          Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(Ps2SmbBuilder.PS2_MEDIA_DVD to "DVD", Ps2SmbBuilder.PS2_MEDIA_CD to "CD").forEach { (byteVal, label) ->
              val selected = uiState.mediaTypeByte == byteVal
              OutlinedCard(
                onClick = { if (!isRunning) onSelectMediaType(byteVal) },
                enabled = !isRunning,
                modifier = Modifier.heightIn(min = 48.dp).testTag("ps2_media_${label.lowercase()}"),
                shape = MaterialTheme.shapes.small,
                colors =
                  CardDefaults.outlinedCardColors(
                    containerColor =
                      if (selected) MaterialTheme.colorScheme.secondaryContainer
                      else MaterialTheme.colorScheme.surfaceContainerLow
                  ),
                border =
                  BorderStroke(
                    width = if (selected) 1.5.dp else 1.dp,
                    color =
                      if (selected) MaterialTheme.colorScheme.secondary
                      else MaterialTheme.colorScheme.outlineVariant,
                  ),
              ) {
                Text(
                  text = label,
                  style = MaterialTheme.typography.labelLarge,
                  fontWeight = FontWeight.Bold,
                  modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                )
              }
            }
          }
        }

        Surface(
          modifier = Modifier.fillMaxWidth().testTag("ps2_output_preview"),
          shape = MaterialTheme.shapes.small,
          color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.6f),
        ) {
          Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (uiState.effectiveSplitAsUlCfg) {
              Text(
                text =
                  if (uiState.expectedUlPartCount > 1) {
                    "Output: ${uiState.previewFirstPartName} .. .${String.format("%02d", uiState.expectedUlPartCount - 1)} + ul.cfg"
                  } else {
                    "Output: ${uiState.previewFirstPartName} + ul.cfg"
                  },
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
              )
              if (uiState.rootMode == Ps2RootMode.PS2SMB_SUBFOLDER) {
                Text(
                  text = "Tip: OPL reads ul.cfg from USB Drive Root (/) in BDM mode; switch to Drive Root (/) above for PS2 USB sticks.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            } else {
              Text(
                text = "Output: ${uiState.previewDirectIsoPath}",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
              )
              Text(
                text = "Standard OPL naming (<GAME_ID>.<Title>.iso) for FAT32 drives (under 4 GiB limit).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }

        if (uiState.effectiveSplitAsUlCfg) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Checkbox(
              checked = uiState.verifyChecksums,
              onCheckedChange = { if (!isRunning) onToggleVerifyChecksum() },
              enabled = !isRunning,
            )
            Text(
              text = "Verify CRC32 integrity during 1 GiB split",
              style = MaterialTheme.typography.bodySmall,
            )
          }
        }
      }

      // Live Progress / Completion / Error Status for PS2 Game Transfer
      when (val progress = uiState.ps2TransferState) {
        is TransferProgressState.Running -> {
          Surface(
            modifier = Modifier.fillMaxWidth().testTag("ps2_transfer_running_card"),
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
          ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = progress.currentFileName,
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.Bold,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.weight(1f),
                )
                TextButton(
                  onClick = onCancelPs2Game,
                  modifier = Modifier.heightIn(min = 48.dp).testTag("ps2_cancel_game_button"),
                ) {
                  Text("Cancel")
                }
              }
              Text(
                text = progress.currentPartLabel,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              LinearProgressIndicator(
                progress = { progress.overallProgress },
                modifier = Modifier.fillMaxWidth(),
              )
              Text(
                text =
                  "${SplitNaming.formatBytesHuman(progress.bytesProcessed)} / ${SplitNaming.formatBytesHuman(progress.totalBytes)} • ${SplitNaming.formatSpeed(progress.speedBytesPerSec)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
        is TransferProgressState.Completed -> {
          Surface(
            modifier = Modifier.fillMaxWidth().testTag("ps2_transfer_done_card"),
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(10.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
              Spacer(modifier = Modifier.width(8.dp))
              Text(
                text =
                  if (uiState.effectiveSplitAsUlCfg) {
                    "Saved ${progress.partsCreated} ul.* part(s) + ul.cfg (${SplitNaming.formatBytesHuman(progress.totalBytesProcessed)})"
                  } else {
                    "Saved ${uiState.previewDirectIsoPath} (${SplitNaming.formatBytesHuman(progress.totalBytesProcessed)})"
                  },
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f),
              )
              IconButton(onClick = onDismissTransferState, modifier = Modifier.minimumInteractiveComponentSize()) {
                Icon(Icons.Rounded.Close, contentDescription = "Dismiss")
              }
            }
          }
        }
        is TransferProgressState.Cancelled -> {
          Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(10.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text("PS2 transfer cancelled.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
              IconButton(onClick = onDismissTransferState, modifier = Modifier.minimumInteractiveComponentSize()) {
                Icon(Icons.Rounded.Close, contentDescription = "Dismiss")
              }
            }
          }
        }
        is TransferProgressState.Failed -> {
          Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(10.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
              Spacer(modifier = Modifier.width(8.dp))
              Text(progress.message, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
              IconButton(onClick = onDismissTransferState, modifier = Modifier.minimumInteractiveComponentSize()) {
                Icon(Icons.Rounded.Close, contentDescription = "Dismiss")
              }
            }
          }
        }
        TransferProgressState.Idle -> Unit
      }

      Button(
        onClick = onStartPs2Game,
        enabled = !isBusy && !isRunning && uiState.targetTreeUri != null && uiState.selectedIsoUri != null,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("ps2_split_game_button"),
        shape = MaterialTheme.shapes.medium,
      ) {
        Icon(
          imageVector =
            if (uiState.effectiveSplitAsUlCfg) Icons.AutoMirrored.Rounded.CallSplit
            else Icons.Rounded.FileCopy,
          contentDescription = null,
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text =
            when {
              isRunning -> "Writing PS2 Game to FAT32..."
              uiState.targetTreeUri == null -> "Choose FAT32 Drive First"
              uiState.selectedIsoUri == null -> "Pick a PS2 ISO Above"
              uiState.effectiveSplitAsUlCfg -> "Split PS2 Game to ul.cfg (${uiState.expectedUlPartCount} Part${if (uiState.expectedUlPartCount == 1) "" else "s"})"
              else -> "Copy to ${uiState.previewDirectIsoPath}"
            },
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}
