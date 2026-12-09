package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.rounded.AddCircle
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ads.InterstitialAdStatus
import com.example.engine.Ps2SmbBuilder
import com.example.engine.SplitNaming
import com.example.model.TransferProgressState
import com.example.ui.Ps2UiState
import com.example.ui.components.PsBiosSectionHeader
import com.example.ui.components.psBevelFrame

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
  onStartPs2Game: () -> Unit,
  onCancelPs2Game: () -> Unit,
  onDismissTransferState: () -> Unit,
  adStatus: InterstitialAdStatus = InterstitialAdStatus.IDLE,
) {
  val isRunning = uiState.ps2TransferState is TransferProgressState.Running
  var showMoreGameOptions by rememberSaveable { mutableStateOf(false) }

  Card(
    modifier =
      Modifier
        .fillMaxWidth()
        .psBevelFrame(cornerRadius = 6.dp)
        .testTag("ps2_game_splitter_card"),
    shape = MaterialTheme.shapes.medium,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.88f)),
    border = null,
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      PsBiosSectionHeader(
        title = "2. ADD A PS2 GAME",
        trailingBadge =
          when {
            uiState.selectedIsoUri == null -> "DISC TRAY"
            uiState.exceedsFat32SingleFile -> "AUTO SPLIT"
            else -> "ISO READY"
          },
        ledActive = uiState.selectedIsoUri != null,
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "Pick a PS2 game (.iso). Games over 4 GB split automatically.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.weight(1f),
        )
        Spacer(modifier = Modifier.width(8.dp))
        OutlinedButton(
          onClick = onPickPs2Iso,
          enabled = !isBusy && !isRunning,
          shape = MaterialTheme.shapes.small,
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
          Text(if (uiState.selectedIsoUri == null) "Pick Game" else "Change")
        }
      }

      if (uiState.selectedIsoName != null) {
        Surface(
          modifier = Modifier.fillMaxWidth().psBevelFrame(cornerRadius = 4.dp),
          shape = MaterialTheme.shapes.small,
          color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.88f),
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
                  if (uiState.exceedsFat32SingleFile) {
                    "${SplitNaming.formatBytesHuman(uiState.selectedIsoSizeBytes)} • Over 4 GB (auto-splits for OPL)"
                  } else {
                    "${SplitNaming.formatBytesHuman(uiState.selectedIsoSizeBytes)} • Ready to copy"
                  },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            if (!isRunning) {
              IconButton(
                onClick = onClearPs2Iso,
                modifier = Modifier.minimumInteractiveComponentSize(),
              ) {
                Icon(imageVector = Icons.Rounded.Close, contentDescription = "Clear selected PS2 game")
              }
            }
          }
        }

        OutlinedTextField(
          value = uiState.gameTitle,
          onValueChange = onGameTitleChange,
          enabled = !isRunning,
          singleLine = true,
          shape = MaterialTheme.shapes.small,
          label = { Text("Game Name") },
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
            shape = MaterialTheme.shapes.small,
            label = { Text("Game ID (e.g. SLUS_203.12)") },
            modifier = Modifier.weight(1f).testTag("ps2_game_id_input"),
          )

          Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(Ps2SmbBuilder.PS2_MEDIA_DVD to "DVD", Ps2SmbBuilder.PS2_MEDIA_CD to "CD").forEach { (byteVal, label) ->
              val selected = uiState.mediaTypeByte == byteVal
              Card(
                onClick = { if (!isRunning) onSelectMediaType(byteVal) },
                enabled = !isRunning,
                modifier =
                  Modifier
                    .heightIn(min = 48.dp)
                    .psBevelFrame(cornerRadius = 4.dp, highlighted = selected)
                    .testTag("ps2_media_${label.lowercase()}"),
                shape = MaterialTheme.shapes.small,
                colors =
                  CardDefaults.cardColors(
                    containerColor =
                      if (selected) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f)
                      else MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.85f)
                  ),
                border = null,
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

        if (!uiState.exceedsFat32SingleFile) {
          TextButton(
            onClick = { showMoreGameOptions = !showMoreGameOptions },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("ps2_toggle_game_options"),
          ) {
            Text(
              text =
                if (uiState.effectiveSplitAsUlCfg) "Copy Style: Split Parts (ul.cfg)"
                else "Copy Style: Standard Single ISO",
            )
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
              imageVector = if (showMoreGameOptions) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
              contentDescription = null,
            )
          }

          AnimatedVisibility(visible = showMoreGameOptions) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              val copySelected = !uiState.effectiveSplitAsUlCfg
              Card(
                onClick = { if (!isRunning) onSelectSplitMode(false) },
                enabled = !isRunning,
                modifier =
                  Modifier
                    .weight(1f)
                    .psBevelFrame(cornerRadius = 4.dp, highlighted = copySelected)
                    .testTag("ps2_mode_direct_copy"),
                shape = MaterialTheme.shapes.small,
                colors =
                  CardDefaults.cardColors(
                    containerColor =
                      if (copySelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                      else MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.85f)
                  ),
                border = null,
              ) {
                Column(modifier = Modifier.padding(10.dp)) {
                  Text("Standard ISO", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                  Text(
                    text = "Saves single .iso file",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }

              val splitSelected = uiState.effectiveSplitAsUlCfg
              Card(
                onClick = { if (!isRunning) onSelectSplitMode(true) },
                enabled = !isRunning,
                modifier =
                  Modifier
                    .weight(1f)
                    .psBevelFrame(cornerRadius = 4.dp, highlighted = splitSelected)
                    .testTag("ps2_mode_ul_split"),
                shape = MaterialTheme.shapes.small,
                colors =
                  CardDefaults.cardColors(
                    containerColor =
                      if (splitSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                      else MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.85f)
                  ),
                border = null,
              ) {
                Column(modifier = Modifier.padding(10.dp)) {
                  Text("Split (1 GB)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                  Text(
                    text = "Uses ul.cfg parts",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            }
          }
        }
      }

      when (val progress = uiState.ps2TransferState) {
        is TransferProgressState.Running -> {
          Surface(
            modifier =
              Modifier
                .fillMaxWidth()
                .psBevelFrame(cornerRadius = 4.dp, highlighted = true)
                .testTag("ps2_transfer_running_card"),
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.50f),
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
              Surface(
                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f),
                shape = MaterialTheme.shapes.extraSmall,
              ) {
                Text(
                  text = stringResource(R.string.ps2_copy_bg_badge),
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onTertiaryContainer,
                  modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
              }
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
            modifier =
              Modifier
                .fillMaxWidth()
                .psBevelFrame(cornerRadius = 4.dp)
                .testTag("ps2_transfer_done_card"),
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(10.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
              Spacer(modifier = Modifier.width(8.dp))
              Text(
                text = "Added to drive (${SplitNaming.formatBytesHuman(progress.totalBytesProcessed)})",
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
            modifier = Modifier.fillMaxWidth().psBevelFrame(cornerRadius = 4.dp),
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.9f),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(10.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text("Cancelled adding game.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
              IconButton(onClick = onDismissTransferState, modifier = Modifier.minimumInteractiveComponentSize()) {
                Icon(Icons.Rounded.Close, contentDescription = "Dismiss")
              }
            }
          }
        }
        is TransferProgressState.Failed -> {
          Surface(
            modifier = Modifier.fillMaxWidth().psBevelFrame(cornerRadius = 4.dp),
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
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

      if (adStatus != InterstitialAdStatus.FAILED) {
        Text(
          text = stringResource(R.string.ps2_copy_ad_hint),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.testTag("ps2_copy_ad_hint"),
        )
      }

      Button(
        onClick = onStartPs2Game,
        enabled = !isBusy && !isRunning && uiState.hasActiveTarget && uiState.selectedIsoUri != null,
        modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("ps2_split_game_button"),
        shape = MaterialTheme.shapes.small,
      ) {
        Icon(imageVector = Icons.Rounded.AddCircle, contentDescription = null)
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text =
            when {
              isRunning ->
                if (uiState.isFtpSlot) "Uploading Game via FTP..." else "Adding Game to Drive..."
              !uiState.hasActiveTarget ->
                if (uiState.isFtpSlot) "Connect FTP Drive First" else "Choose USB Drive First"
              uiState.selectedIsoUri == null -> "Pick a PS2 Game Above"
              uiState.isFtpSlot -> "Upload Game (FTP)"
              else -> "Add Game to Drive"
            },
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}
