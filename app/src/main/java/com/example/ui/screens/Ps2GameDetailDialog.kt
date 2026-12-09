package com.example.ui.screens

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.engine.Ps2ArtworkManager
import com.example.engine.Ps2ArtworkType
import com.example.engine.Ps2DriveGame
import com.example.ui.components.PsBiosSectionHeader
import com.example.ui.components.PsControllerSymbolsRow
import com.example.ui.components.psBevelFrame
import com.example.ui.theme.PsTheme

@Composable
fun Ps2GameDetailDialog(
  game: Ps2DriveGame,
  isDownloadingArt: Boolean,
  isBusy: Boolean,
  onDownloadAllArt: () -> Unit,
  onRequestDelete: () -> Unit,
  onDismiss: () -> Unit,
) {
  val artwork = game.effectiveArtwork
  var zoomedArtworkType by remember(game.id) { mutableStateOf<Ps2ArtworkType?>(null) }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      modifier =
        Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 20.dp)
          .widthIn(max = 580.dp)
          .psBevelFrame(cornerRadius = 8.dp, highlighted = true)
          .testTag("ps2_game_detail_dialog"),
      shape = MaterialTheme.shapes.large,
      color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
      Column(modifier = Modifier.fillMaxWidth()) {
        // Header bar
        Row(
          modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              PsBiosSectionHeader(
                title = "GAME ARTWORK",
                trailingBadge = "${artwork.downloadedCount}/${artwork.totalSlots} SAVED",
                ledActive = artwork.hasAnyArtwork,
                modifier = Modifier.weight(1f),
              )
              PsControllerSymbolsRow(symbolSize = 10.dp, spacing = 4.dp)
            }
            Text(
              text = game.displayTitle,
              style = MaterialTheme.typography.titleLarge,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = "Serial: ${game.gameId} • Stored in OPL ART/",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.primary,
            )
          }
          IconButton(
            onClick = onDismiss,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("ps2_detail_close_icon"),
          ) {
            Icon(imageVector = Icons.Rounded.Close, contentDescription = "Close game gallery")
          }
        }

        // Scrollable artwork showcase
        Column(
          modifier =
            Modifier
              .fillMaxWidth()
              .weight(1f, fill = false)
              .heightIn(max = 520.dp)
              .verticalScroll(rememberScrollState())
              .padding(horizontal = 16.dp, vertical = 6.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          // 1. Front Cover & Full Cover side-by-side
          Text(
            text = "COVERS (_COV & _COV2)",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            ArtworkPreviewTile(
              title = "Front Cover",
              oplFileHint = Ps2ArtworkManager.oplArtFileName(game.gameId, Ps2ArtworkType.FRONT_COVER),
              imageUri = artwork.frontCoverUri,
              isLoading = isDownloadingArt && artwork.frontCoverUri == null,
              aspectRatio = 0.70f,
              placeholderIcon = Icons.Rounded.SportsEsports,
              onClick = {
                if (artwork.frontCoverUri != null) zoomedArtworkType = Ps2ArtworkType.FRONT_COVER
              },
              modifier = Modifier.weight(1f).testTag("ps2_detail_art_front_cover"),
            )
            ArtworkPreviewTile(
              title = "Full / 3D Cover",
              oplFileHint = Ps2ArtworkManager.oplArtFileName(game.gameId, Ps2ArtworkType.FULL_COVER),
              imageUri = artwork.fullCoverUri,
              isLoading = isDownloadingArt && artwork.fullCoverUri == null,
              aspectRatio = 0.70f,
              placeholderIcon = Icons.Rounded.PhotoLibrary,
              onClick = {
                if (artwork.fullCoverUri != null) zoomedArtworkType = Ps2ArtworkType.FULL_COVER
              },
              modifier = Modifier.weight(1f).testTag("ps2_detail_art_full_cover"),
            )
          }

          // 2. CD / Disc Art (_ICO)
          Text(
            text = "CD / DISC ART (_ICO)",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          DiscArtworkShowcaseCard(
            discUri = artwork.discArtUri,
            oplFileHint = Ps2ArtworkManager.oplArtFileName(game.gameId, Ps2ArtworkType.DISC_ART),
            isLoading = isDownloadingArt && artwork.discArtUri == null,
            onClick = {
              if (artwork.discArtUri != null) zoomedArtworkType = Ps2ArtworkType.DISC_ART
            },
            modifier = Modifier.fillMaxWidth().testTag("ps2_detail_art_disc"),
          )

          // 3. In-Game Screenshots (_SCR & _SCR2)
          Text(
            text = "IN-GAME SCREENSHOTS (_SCR & _SCR2)",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            ArtworkPreviewTile(
              title = "Screenshot 1",
              oplFileHint = Ps2ArtworkManager.oplArtFileName(game.gameId, Ps2ArtworkType.SCREENSHOT_1),
              imageUri = artwork.screenshot1Uri,
              isLoading = isDownloadingArt && artwork.screenshot1Uri == null,
              aspectRatio = 1.45f,
              placeholderIcon = Icons.Rounded.Image,
              onClick = {
                if (artwork.screenshot1Uri != null) zoomedArtworkType = Ps2ArtworkType.SCREENSHOT_1
              },
              modifier = Modifier.weight(1f).testTag("ps2_detail_art_scr1"),
            )
            ArtworkPreviewTile(
              title = "Screenshot 2",
              oplFileHint = Ps2ArtworkManager.oplArtFileName(game.gameId, Ps2ArtworkType.SCREENSHOT_2),
              imageUri = artwork.screenshot2Uri,
              isLoading = isDownloadingArt && artwork.screenshot2Uri == null,
              aspectRatio = 1.45f,
              placeholderIcon = Icons.Rounded.Image,
              onClick = {
                if (artwork.screenshot2Uri != null) zoomedArtworkType = Ps2ArtworkType.SCREENSHOT_2
              },
              modifier = Modifier.weight(1f).testTag("ps2_detail_art_scr2"),
            )
          }
        }

        // Bottom actions
        Column(
          modifier = Modifier.fillMaxWidth().padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          if (game.hasMissingAnyArtwork) {
            Button(
              onClick = onDownloadAllArt,
              enabled = !isBusy && !isDownloadingArt,
              shape = MaterialTheme.shapes.small,
              modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("ps2_detail_download_art_button"),
            ) {
              if (isDownloadingArt) {
                CircularProgressIndicator(
                  modifier = Modifier.size(16.dp),
                  strokeWidth = 2.dp,
                  color = MaterialTheme.colorScheme.onPrimary,
                )
              } else {
                Icon(imageVector = Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
              }
              Spacer(modifier = Modifier.width(8.dp))
              Text(
                text =
                  if (isDownloadingArt) "Downloading Cover, Disc & Screenshots..."
                  else "Download Missing Artwork (${artwork.missingTypes.size})",
              )
            }
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            OutlinedButton(
              onClick = onRequestDelete,
              enabled = !isBusy,
              shape = MaterialTheme.shapes.small,
              colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
              modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("ps2_detail_delete_button"),
            ) {
              Icon(imageVector = Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Delete")
            }
            TextButton(
              onClick = onDismiss,
              shape = MaterialTheme.shapes.small,
              modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("ps2_detail_close_button"),
            ) {
              Text("Close")
            }
          }
        }
      }
    }
  }

  zoomedArtworkType?.let { type ->
    val uri = artwork.uriFor(type)
    if (uri != null) {
      ZoomedArtworkDialog(
        title = "${game.displayTitle} • ${type.displayLabel}",
        subtitle = Ps2ArtworkManager.oplArtFileName(game.gameId, type),
        imageUri = uri,
        onDismiss = { zoomedArtworkType = null },
      )
    }
  }
}

@Composable
private fun ArtworkPreviewTile(
  title: String,
  oplFileHint: String,
  imageUri: Uri?,
  isLoading: Boolean,
  aspectRatio: Float,
  placeholderIcon: androidx.compose.ui.graphics.vector.ImageVector,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    modifier =
      modifier
        .psBevelFrame(cornerRadius = 5.dp, highlighted = imageUri != null)
        .clip(RoundedCornerShape(5.dp))
        .clickable(enabled = imageUri != null, onClick = onClick),
    shape = RoundedCornerShape(5.dp),
    color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.9f),
  ) {
    Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Box(
        modifier =
          Modifier
            .fillMaxWidth()
            .aspectRatio(aspectRatio)
            .clip(RoundedCornerShape(4.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow),
        contentAlignment = Alignment.Center,
      ) {
        when {
          isLoading -> {
            CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
          }
          imageUri != null -> {
            AsyncImage(
              model = imageUri,
              contentDescription = "$title artwork",
              modifier = Modifier.fillMaxSize(),
              contentScale = ContentScale.Crop,
            )
            Surface(
              color = Color.Black.copy(alpha = 0.55f),
              shape = CircleShape,
              modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.ZoomIn,
                contentDescription = "Zoom $title",
                tint = Color.White,
                modifier = Modifier.padding(4.dp).size(14.dp),
              )
            }
          }
          else -> {
            Column(
              modifier = Modifier.padding(8.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.Center,
            ) {
              Icon(
                imageVector = placeholderIcon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                modifier = Modifier.size(26.dp),
              )
              Spacer(modifier = Modifier.height(4.dp))
              Text(
                text = "Not Saved",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
              )
            }
          }
        }
      }

      Text(
        text = title,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = oplFileHint,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun DiscArtworkShowcaseCard(
  discUri: Uri?,
  oplFileHint: String,
  isLoading: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val console = PsTheme.console
  Surface(
    modifier =
      modifier
        .psBevelFrame(cornerRadius = 5.dp, highlighted = discUri != null)
        .clip(RoundedCornerShape(5.dp))
        .clickable(enabled = discUri != null, onClick = onClick),
    shape = RoundedCornerShape(5.dp),
    color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.9f),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Box(
        modifier =
          Modifier
            .size(76.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
      ) {
        when {
          isLoading -> {
            CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
          }
          discUri != null -> {
            AsyncImage(
              model = discUri,
              contentDescription = "CD / Disc art",
              modifier = Modifier.fillMaxSize().clip(CircleShape),
              contentScale = ContentScale.Crop,
            )
            // Classic PlayStation disc center spindle ring overlay
            Canvas(modifier = Modifier.fillMaxSize()) {
              val center = Offset(size.width / 2f, size.height / 2f)
              drawCircle(
                color = console.bevelHighlight.copy(alpha = 0.6f),
                radius = size.minDimension * 0.14f,
                center = center,
                style = Stroke(width = 2.dp.toPx()),
              )
              drawCircle(
                color = console.bevelShadow.copy(alpha = 0.8f),
                radius = size.minDimension * 0.08f,
                center = center,
              )
            }
          }
          else -> {
            Icon(
              imageVector = Icons.Rounded.Album,
              contentDescription = "No CD disc art",
              tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
              modifier = Modifier.size(34.dp),
            )
          }
        }
      }

      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
          text = if (discUri != null) "CD / DVD Disc Label Ready" else "Disc Art Not Downloaded",
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
        )
        Text(
          text = oplFileHint,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.primary,
        )
        Text(
          text =
            if (discUri != null) "Tap disc to zoom • Used by OPL disc icon themes"
            else "Tap Download Missing Artwork below to fetch from OPL ART archives.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

@Composable
private fun ZoomedArtworkDialog(
  title: String,
  subtitle: String,
  imageUri: Uri,
  onDismiss: () -> Unit,
) {
  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      modifier =
        Modifier
          .fillMaxWidth()
          .padding(20.dp)
          .widthIn(max = 560.dp)
          .psBevelFrame(cornerRadius = 8.dp, highlighted = true)
          .testTag("ps2_zoomed_artwork_dialog"),
      shape = MaterialTheme.shapes.large,
      color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
      Column(
        modifier = Modifier.padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = title,
              style = MaterialTheme.typography.titleMedium,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = subtitle,
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.primary,
            )
          }
          IconButton(onClick = onDismiss, modifier = Modifier.minimumInteractiveComponentSize()) {
            Icon(imageVector = Icons.Rounded.Close, contentDescription = "Close zoomed preview")
          }
        }
        Box(
          modifier =
            Modifier
              .fillMaxWidth()
              .heightIn(min = 200.dp, max = 420.dp)
              .clip(RoundedCornerShape(6.dp))
              .background(MaterialTheme.colorScheme.surfaceContainerLowest),
          contentAlignment = Alignment.Center,
        ) {
          AsyncImage(
            model = imageUri,
            contentDescription = title,
            modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
            contentScale = ContentScale.Fit,
          )
        }
      }
    }
  }
}
