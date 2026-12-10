package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.size
import com.example.R
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.engine.Ps2SmbBuilder
import com.example.engine.SplitNaming
import com.example.model.ThemeMode
import com.example.ui.MainUiState
import com.example.ui.components.PsBiosSectionHeader
import com.example.ui.components.PsControllerSymbolsRow
import com.example.ui.components.psBevelFrame

@Composable
fun SpecsScreen(
  uiState: MainUiState,
  onToggleOverwrite: (Boolean) -> Unit,
  onToggleVerifyChecksum: (Boolean) -> Unit,
  onToggleAutoDownloadArtwork: (Boolean) -> Unit,
  onSelectThemeMode: (ThemeMode) -> Unit,
  onOpenTutorial: () -> Unit = {},
  onOpenUserAgreement: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val settings = uiState.settings
  var showCalculator by rememberSaveable { mutableStateOf(false) }
  var calcGibInput by remember { mutableStateOf("4.7") }
  val parsedGib = calcGibInput.toDoubleOrNull()?.coerceIn(0.01, 200.0) ?: 0.0
  val simBytes = (parsedGib * 1024.0 * 1024.0 * 1024.0).toLong()
  val partSizes =
    remember(simBytes) {
      SplitNaming.calculatePartSizes(simBytes, Ps2SmbBuilder.PS2_UL_CHUNK_BYTES)
    }

  Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
      modifier = Modifier.fillMaxSize().widthIn(max = 840.dp).testTag("specs_options_list"),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      item(key = "quick_start") {
        Surface(
          modifier = Modifier.fillMaxWidth().psBevelFrame(cornerRadius = 6.dp, highlighted = true),
          shape = MaterialTheme.shapes.medium,
          color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.90f),
        ) {
          Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Info,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                )
                Text("How to Set Up Your PS2 Drive", style = MaterialTheme.typography.titleMedium)
              }
              PsControllerSymbolsRow(symbolSize = 11.dp, spacing = 4.dp)
            }
            GuideBullet(
              title = "1. Format Drive for OPL (Format Tab)",
              body = "Plug in your USB drive, go to Format, and tap Format Drive for OPL. Then unplug and replug it.",
            )
            GuideBullet(
              title = "2. Create OPL Folders (Format Tab)",
              body = "Tap Choose Drive in OPL Folders and hit Create OPL Folders to make DVD/, CD/, and ART/.",
            )
            GuideBullet(
              title = "3. Add PS2 Games (PS2 Tab)",
              body = "Pick your .iso game files and tap Add Game to Drive. Games over 4 GB split automatically and covers download into ART/.",
            )
            Spacer(modifier = Modifier.height(4.dp))
            OutlinedButton(
              onClick = onOpenTutorial,
              shape = MaterialTheme.shapes.small,
              modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("specs_tutorial_button"),
            ) {
              Icon(imageVector = Icons.AutoMirrored.Rounded.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Launch Interactive Tutorial")
            }
          }
        }
      }

      item(key = "preferences") {
        Card(
          modifier = Modifier.fillMaxWidth().psBevelFrame(cornerRadius = 6.dp),
          shape = MaterialTheme.shapes.medium,
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.88f)),
          border = null,
        ) {
          Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PsBiosSectionHeader(
              title = "SYSTEM CONFIGURATION",
              trailingBadge = "MEMORY CARD",
            )
            Text("Settings", style = MaterialTheme.typography.titleMedium)

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text("Auto-download box art", style = MaterialTheme.typography.titleSmall)
                Text(
                  "Automatically save covers, full case, CD art & screenshots into ART/",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              Switch(
                checked = settings.autoDownloadArtwork,
                onCheckedChange = onToggleAutoDownloadArtwork,
                modifier = Modifier.testTag("auto_art_switch"),
              )
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text("Replace existing game files", style = MaterialTheme.typography.titleSmall)
                Text(
                  "Overwrite if the same game is already on the drive",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              Switch(
                checked = settings.overwriteExisting,
                onCheckedChange = onToggleOverwrite,
                modifier = Modifier.testTag("overwrite_switch"),
              )
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text("Verify file copies", style = MaterialTheme.typography.titleSmall)
                Text(
                  "Double-check exact bytes when splitting games",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              Switch(
                checked = settings.verifyChecksums,
                onCheckedChange = onToggleVerifyChecksum,
              )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Text(
              text = "THEME",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              ThemeMode.entries.forEach { mode ->
                FilterChip(
                  selected = settings.themeMode == mode,
                  onClick = { onSelectThemeMode(mode) },
                  label = { Text(mode.label, style = MaterialTheme.typography.labelSmall) },
                  modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("theme_${mode.name.lowercase()}"),
                )
              }
            }
          }
        }
      }

      item(key = "calculator") {
        Card(
          modifier = Modifier.fillMaxWidth().psBevelFrame(cornerRadius = 6.dp),
          shape = MaterialTheme.shapes.medium,
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.88f)),
          border = null,
        ) {
          Column(modifier = Modifier.padding(12.dp)) {
            TextButton(
              onClick = { showCalculator = !showCalculator },
              modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
              Icon(imageVector = Icons.Rounded.Calculate, contentDescription = null)
              Spacer(modifier = Modifier.width(8.dp))
              Text(if (showCalculator) "Hide Split Size Calculator" else "Split Size Calculator (Optional)")
              Spacer(modifier = Modifier.width(4.dp))
              Icon(
                imageVector = if (showCalculator) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = null,
              )
            }

            AnimatedVisibility(visible = showCalculator) {
              Column(
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                OutlinedTextField(
                  value = calcGibInput,
                  onValueChange = { raw ->
                    calcGibInput = raw.filter { it.isDigit() || it == '.' }.take(6)
                  },
                  label = { Text("ISO Size (GiB)") },
                  suffix = { Text("GiB") },
                  singleLine = true,
                  keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                  modifier = Modifier.fillMaxWidth().testTag("calculator_gib_input"),
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                  listOf("0.65" to "CD", "4.35" to "DVD5", "7.95" to "DVD9").forEach { (gib, label) ->
                    FilterChip(
                      selected = calcGibInput == gib,
                      onClick = { calcGibInput = gib },
                      label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                      modifier = Modifier.heightIn(min = 48.dp),
                    )
                  }
                }

                Text(
                  text = "${partSizes.size} part(s) of 1 GiB max",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.primary,
                )
              }
            }
          }
        }
      }

      item(key = "legal_agreement") {
        Card(
          modifier = Modifier.fillMaxWidth().psBevelFrame(cornerRadius = 6.dp).testTag("specs_agreement_card"),
          shape = MaterialTheme.shapes.medium,
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.88f)),
          border = null,
        ) {
          Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(imageVector = Icons.Rounded.Gavel, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
              Text(stringResource(R.string.user_agreement_title), style = MaterialTheme.typography.titleMedium)
            }
            Text(
              text = stringResource(R.string.user_agreement_liability),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(
              onClick = onOpenUserAgreement,
              shape = MaterialTheme.shapes.small,
              modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("specs_view_agreement_button"),
            ) {
              Text("View User Agreement & Notice")
            }
          }
        }
      }
    }
  }
}

@Composable
private fun GuideBullet(title: String, body: String) {
  Column(modifier = Modifier.padding(top = 4.dp)) {
    Text(text = title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
    Spacer(modifier = Modifier.height(2.dp))
    Text(text = body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
  }
}
