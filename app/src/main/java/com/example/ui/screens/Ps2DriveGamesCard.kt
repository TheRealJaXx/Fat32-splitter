package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.engine.Ps2DriveGame
import com.example.engine.Ps2DriveLibrary
import com.example.ui.components.PsBiosSectionHeader
import com.example.ui.components.PsMemorySlotBadge
import com.example.ui.components.psBevelFrame
import com.example.ui.theme.PsTheme

@Composable
fun Ps2DriveGamesCard(
  library: Ps2DriveLibrary,
  isFtpSlot: Boolean = false,
  autoDownloadArtwork: Boolean,
  downloadingArtGameIds: Set<String>,
  isDownloadingAllArt: Boolean,
  isBusy: Boolean,
  onRefresh: () -> Unit,
  onToggleAutoDownloadArtwork: (Boolean) -> Unit,
  onDownloadAllArtwork: () -> Unit,
  onDownloadSingleArtwork: (Ps2DriveGame) -> Unit,
  onSelectGame: (Ps2DriveGame) -> Unit = {},
  onRequestDeleteGame: (Ps2DriveGame) -> Unit,
  modifier: Modifier = Modifier,
) {
  Card(
    modifier =
      modifier
        .fillMaxWidth()
        .psBevelFrame(cornerRadius = 6.dp)
        .testTag("ps2_drive_library_card"),
    shape = RoundedCornerShape(6.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.90f)),
    border = null,
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      PsBiosSectionHeader(
        title = "DRIVE GAMES (${library.games.size})",
        trailingBadge = if (isFtpSlot) "ROUTER FTP" else "MEMORY CARD USB",
        ledActive = library.games.isNotEmpty(),
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text =
            when {
              library.games.isEmpty() ->
                if (isFtpSlot) "No PS2 games found on router drive yet"
                else "No PS2 games detected on drive yet"
              isFtpSlot -> "${library.games.size} game(s) found on router drive"
              else -> "${library.games.size} game(s) saved in memory blocks"
            },
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.weight(1f),
        )
        IconButton(
          onClick = onRefresh,
          enabled = !isBusy && !isDownloadingAllArt,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("ps2_sync_library_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Refresh,
            contentDescription = "Scan drive games and artwork",
            tint = MaterialTheme.colorScheme.primary,
          )
        }
      }

      // Auto-download toggle + manual batch download button
      Surface(
        modifier = Modifier.fillMaxWidth().psBevelFrame(cornerRadius = 4.dp),
        shape = RoundedCornerShape(4.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.85f),
      ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Row(
              modifier = Modifier.weight(1f),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = PsTheme.console.memoryLed,
                modifier = Modifier.size(18.dp),
              )
              Column {
                Text(
                  text = "Auto-download OPL box art",
                  style = MaterialTheme.typography.labelLarge,
                )
                Text(
                  text = "Saves covers, full case, CD art & screenshots into ART/",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
            Switch(
              checked = autoDownloadArtwork,
              onCheckedChange = onToggleAutoDownloadArtwork,
              modifier = Modifier.testTag("ps2_auto_art_switch"),
            )
          }

          if (library.missingArtworkCount > 0) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            OutlinedButton(
              onClick = onDownloadAllArtwork,
              enabled = !isBusy && !isDownloadingAllArt,
              shape = RoundedCornerShape(4.dp),
              modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("ps2_download_all_art_button"),
            ) {
              if (isDownloadingAllArt) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
              } else {
                Icon(
                  imageVector = Icons.Rounded.Download,
                  contentDescription = null,
                  modifier = Modifier.size(16.dp),
                )
              }
              Spacer(modifier = Modifier.width(6.dp))
              Text(
                text =
                  if (isDownloadingAllArt) "Downloading OPL Box Art..."
                  else "Download Missing Artwork (${library.missingArtworkCount})",
              )
            }
          }
        }
      }

      if (library.games.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          library.games.forEachIndexed { index, game ->
            val isArtLoading = game.id in downloadingArtGameIds
            Ps2DriveGameRow(
              slotIndex = index,
              game = game,
              isArtLoading = isArtLoading,
              isBusy = isBusy,
              onSelectGame = { onSelectGame(game) },
              onDownloadArt = { onDownloadSingleArtwork(game) },
              onDeleteClick = { onRequestDeleteGame(game) },
            )
          }
        }
      }
    }
  }
}

@Composable
private fun Ps2DriveGameRow(
  slotIndex: Int,
  game: Ps2DriveGame,
  isArtLoading: Boolean,
  isBusy: Boolean,
  onSelectGame: () -> Unit,
  onDownloadArt: () -> Unit,
  onDeleteClick: () -> Unit,
) {
  val artwork = game.effectiveArtwork
  Surface(
    modifier =
      Modifier
        .fillMaxWidth()
        .psBevelFrame(cornerRadius = 5.dp)
        .clip(RoundedCornerShape(5.dp))
        .clickable(enabled = !isBusy, onClick = onSelectGame)
        .testTag("ps2_game_row_${game.gameId}"),
    shape = RoundedCornerShape(5.dp),
    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Ps2BoxArtImage(
        game = game,
        isLoading = isArtLoading,
        width = 54.dp,
        height = 76.dp,
      )

      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        PsMemorySlotBadge(
          slotIndex = slotIndex,
          hasArtwork = game.hasArtwork,
        )
        Text(
          text = game.displayTitle,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = "${game.gameId} • ${artwork.downloadedCount}/${artwork.totalSlots} art • Tap to view",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.primary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      if (!game.hasArtwork && game.canDownloadArtwork) {
        IconButton(
          onClick = onDownloadArt,
          enabled = !isBusy && !isArtLoading,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("ps2_download_art_${game.gameId}"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Download,
            contentDescription = "Download box art for ${game.displayTitle}",
            tint = MaterialTheme.colorScheme.primary,
          )
        }
      }

      IconButton(
        onClick = onDeleteClick,
        enabled = !isBusy,
        modifier = Modifier.minimumInteractiveComponentSize().testTag("ps2_delete_game_${game.gameId}"),
      ) {
        Icon(
          imageVector = Icons.Rounded.DeleteOutline,
          contentDescription = "Delete ${game.displayTitle}",
          tint = MaterialTheme.colorScheme.error,
        )
      }
    }
  }
}

@Composable
fun Ps2BoxArtImage(
  game: Ps2DriveGame,
  isLoading: Boolean,
  width: Dp,
  height: Dp,
  modifier: Modifier = Modifier,
) {
  val shape = RoundedCornerShape(4.dp)
  Box(
    modifier =
      modifier
        .size(width = width, height = height)
        .clip(shape)
        .background(MaterialTheme.colorScheme.surfaceContainerLowest)
        .psBevelFrame(cornerRadius = 4.dp, bevelWidth = 1.5.dp),
    contentAlignment = Alignment.Center,
  ) {
    when {
      isLoading -> {
        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
      }
      game.artUri != null -> {
        AsyncImage(
          model = game.artUri,
          contentDescription = "${game.displayTitle} cover art",
          modifier = Modifier.fillMaxSize(),
          contentScale = ContentScale.Crop,
        )
      }
      else -> {
        Column(
          modifier = Modifier.padding(6.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.Center,
        ) {
          Icon(
            imageVector = Icons.Rounded.SportsEsports,
            contentDescription = "${game.displayTitle} box art placeholder",
            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f),
            modifier = Modifier.size(if (width >= 90.dp) 38.dp else 22.dp),
          )
          if (width >= 90.dp) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
              text = game.displayTitle,
              style = MaterialTheme.typography.labelSmall,
              textAlign = TextAlign.Center,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }
  }
}

@Composable
fun Ps2DeleteGameDialog(
  game: Ps2DriveGame,
  onConfirm: () -> Unit,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    shape = RoundedCornerShape(6.dp),
    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    modifier = Modifier.psBevelFrame(cornerRadius = 6.dp).testTag("ps2_delete_confirm_dialog"),
    icon = {
      Icon(
        imageVector = Icons.Rounded.DeleteForever,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.error,
      )
    },
    title = {
      Text(
        text = "Delete Game?",
        style = MaterialTheme.typography.titleLarge,
        textAlign = TextAlign.Center,
      )
    },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        Ps2BoxArtImage(
          game = game,
          isLoading = false,
          width = 128.dp,
          height = 182.dp,
        )
        Text(
          text = "Are you sure you want to delete ${game.displayTitle}?",
          style = MaterialTheme.typography.bodyLarge,
          fontWeight = FontWeight.Medium,
          textAlign = TextAlign.Center,
        )
      }
    },
    confirmButton = {
      Button(
        onClick = onConfirm,
        shape = RoundedCornerShape(4.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.7f)),
        colors =
          ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.error,
            contentColor = MaterialTheme.colorScheme.onError,
          ),
        modifier = Modifier.heightIn(min = 48.dp).testTag("ps2_confirm_delete_button"),
      ) {
        Text("Delete")
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        shape = RoundedCornerShape(4.dp),
        modifier = Modifier.heightIn(min = 48.dp).testTag("ps2_cancel_delete_button"),
      ) {
        Text("Cancel")
      }
    },
  )
}
