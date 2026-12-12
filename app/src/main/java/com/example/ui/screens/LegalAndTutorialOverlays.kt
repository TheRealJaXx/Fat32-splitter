package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Eject
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.model.AppTab
import com.example.ui.components.PsBiosSectionHeader
import com.example.ui.components.PsControllerSymbolsRow
import com.example.ui.components.PsMemoryCardGlyph
import com.example.ui.components.psBevelFrame
import com.example.ui.theme.PsTheme
import kotlinx.coroutines.delay

@Composable
fun PsStartupSplashScreen(
  onContinue: () -> Unit,
  modifier: Modifier = Modifier,
) {
  LaunchedEffect(Unit) {
    delay(2_800L)
    onContinue()
  }

  val console = PsTheme.console
  Box(
    modifier =
      modifier
        .fillMaxSize()
        .windowInsetsPadding(WindowInsets.safeDrawing)
        .padding(20.dp)
        .testTag("startup_splash_screen"),
    contentAlignment = Alignment.Center,
  ) {
    Card(
      modifier =
        Modifier
          .fillMaxWidth()
          .widthIn(max = 520.dp)
          .psBevelFrame(cornerRadius = 8.dp, highlighted = true),
      shape = MaterialTheme.shapes.large,
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f)),
      border = null,
    ) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          PsMemoryCardGlyph(
            tint = MaterialTheme.colorScheme.primary,
            ledColor = console.memoryLed,
            modifier = Modifier.size(28.dp),
          )
          Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurface,
          )
        }

        PsControllerSymbolsRow(symbolSize = 14.dp, spacing = 8.dp)

        Surface(
          modifier = Modifier.fillMaxWidth().psBevelFrame(cornerRadius = 4.dp),
          shape = MaterialTheme.shapes.small,
          color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.65f)),
        ) {
          Column(
            modifier = Modifier.padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.VerifiedUser,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(18.dp),
              )
              Text(
                text = stringResource(R.string.splash_not_for_sale_title),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
              )
            }
            Text(
              text = stringResource(R.string.splash_not_for_sale_body),
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurface,
              textAlign = TextAlign.Center,
            )
          }
        }

        Button(
          onClick = onContinue,
          shape = MaterialTheme.shapes.small,
          modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("splash_continue_button"),
        ) {
          Text("Continue")
        }
      }
    }
  }
}

@Composable
fun PsUserAgreementDialog(
  isFirstLaunchGate: Boolean,
  onAccept: () -> Unit,
  onDeclineOrClose: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = {
      if (!isFirstLaunchGate) {
        onDeclineOrClose()
      }
    },
    properties =
      DialogProperties(
        dismissOnBackPress = !isFirstLaunchGate,
        dismissOnClickOutside = !isFirstLaunchGate,
      ),
    shape = MaterialTheme.shapes.medium,
    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    modifier = Modifier.psBevelFrame(cornerRadius = 6.dp, highlighted = true).testTag("user_agreement_dialog"),
    icon = {
      Icon(
        imageVector = Icons.Rounded.Gavel,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.secondary,
      )
    },
    title = {
      Text(
        text = stringResource(R.string.user_agreement_title),
        style = MaterialTheme.typography.titleLarge,
        textAlign = TextAlign.Center,
      )
    },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Surface(
          modifier = Modifier.fillMaxWidth().psBevelFrame(cornerRadius = 4.dp),
          shape = MaterialTheme.shapes.small,
          color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.65f)),
        ) {
          Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top,
          ) {
            Icon(
              imageVector = Icons.Rounded.WarningAmber,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.error,
              modifier = Modifier.size(20.dp),
            )
            Text(
              text = stringResource(R.string.user_agreement_liability),
              style = MaterialTheme.typography.bodyMedium,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onSurface,
            )
          }
        }

        Text(
          text = stringResource(R.string.user_agreement_details),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Surface(
          modifier = Modifier.fillMaxWidth().psBevelFrame(cornerRadius = 4.dp),
          shape = MaterialTheme.shapes.small,
          color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.85f),
        ) {
          Text(
            text = stringResource(R.string.splash_not_for_sale_body),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(10.dp),
          )
        }
      }
    },
    confirmButton = {
      Button(
        onClick = onAccept,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.heightIn(min = 48.dp).testTag("accept_user_agreement_button"),
      ) {
        Text(if (isFirstLaunchGate) "I Understand & Accept" else "Done")
      }
    },
    dismissButton =
      if (isFirstLaunchGate) {
        {
          TextButton(
            onClick = onDeclineOrClose,
            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.heightIn(min = 48.dp).testTag("decline_user_agreement_button"),
          ) {
            Text("Decline & Exit")
          }
        }
      } else {
        null
      },
  )
}

private data class TutorialStep(
  val title: String,
  val tabHint: String,
  val summary: String,
  val detail: String,
  val icon: ImageVector,
  val targetTab: AppTab?,
)

private val Open2LoaderTutorialSteps =
  listOf(
    TutorialStep(
      title = "1. Format USB Drive for OPL",
      tabHint = "FORMAT TAB",
      summary = "Prepare any USB stick or portable drive for FreeMcBoot apps & OPL.",
      detail =
        "Plug in your USB drive via a USB-C OTG adapter, go to the Format tab, tap Scan USB, and choose Format Drive for OPL (Recommended) for MBR + FAT32 (required for FreeMcBoot, uLaunchELF & OPL). Formatting erases all files on the drive, so back up important data first.",
      icon = Icons.Rounded.Usb,
      targetTab = AppTab.FORMAT,
    ),
    TutorialStep(
      title = "2. Replug & Create OPL Folders",
      tabHint = "FORMAT TAB",
      summary = "Create the DVD/, CD/, and ART/ directories OPL expects.",
      detail =
        "Unplug and replug the freshly formatted drive so Android mounts it. Under 2. OPL Folders, tap Choose Drive, pick USB Root (/) for PS2 USB or PS2SMB Folder for network sharing, and tap Create OPL Folders.",
      icon = Icons.Rounded.CreateNewFolder,
      targetTab = AppTab.FORMAT,
    ),
    TutorialStep(
      title = "3. Add PS2 Games (USB or FTP)",
      tabHint = "PS2 TAB",
      summary = "Copy standard ISOs or split 4 GB+ games to Phone USB (Slot 1) or Router FTP (Slot 2).",
      detail =
        "Open the PS2 tab. Use Slot 1 for a USB drive plugged into your phone, or Slot 2 to connect via Wi-Fi FTP to a USB drive plugged into your router. Pick any .iso game — files over 4 GB split into 1 GB ul.cfg parts automatically.",
      icon = Icons.Rounded.SportsEsports,
      targetTab = AppTab.PS2,
    ),
    TutorialStep(
      title = "4. Box Art & Game Library",
      tabHint = "PS2 TAB",
      summary = "Browse USB or router drive games and download covers, disc art & screenshots.",
      detail =
        "Open2Loader scans your USB or FTP router drive and lists all detected PS2 games in ART/. Tap any game to view its front cover, full cover, CD art, and in-game screenshots, download missing art, or tap Trash to remove a game cleanly.",
      icon = Icons.Rounded.AutoAwesome,
      targetTab = AppTab.PS2,
    ),
    TutorialStep(
      title = "5. Safely Eject Before Unplugging",
      tabHint = "PS2 OR FORMAT TAB",
      summary = "Protect your USB filesystem and ul.cfg from corruption.",
      detail =
        "Always wait for file transfers to finish, then tap Safely Eject. Open2Loader releases its drive access and lets you trigger Android Storage's system Eject (or flush USB hardware cache) before unplugging.",
      icon = Icons.Rounded.Eject,
      targetTab = null,
    ),
  )

@Composable
fun PsTutorialDialog(
  onDismiss: () -> Unit,
  onNavigateToTab: (AppTab) -> Unit,
) {
  var stepIndex by rememberSaveable { mutableIntStateOf(0) }
  val step = Open2LoaderTutorialSteps[stepIndex.coerceIn(0, Open2LoaderTutorialSteps.lastIndex)]
  val isLast = stepIndex == Open2LoaderTutorialSteps.lastIndex

  AlertDialog(
    onDismissRequest = onDismiss,
    shape = MaterialTheme.shapes.medium,
    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    modifier = Modifier.psBevelFrame(cornerRadius = 6.dp, highlighted = true).testTag("ps2_tutorial_dialog"),
    icon = {
      Icon(
        imageVector = step.icon,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
      )
    },
    title = {
      Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        PsBiosSectionHeader(
          title = "OPEN2LOADER TUTORIAL",
          trailingBadge = "STEP ${stepIndex + 1} / ${Open2LoaderTutorialSteps.size}",
        )
        Text(
          text = step.title,
          style = MaterialTheme.typography.titleMedium,
          textAlign = TextAlign.Center,
        )
      }
    },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Open2LoaderTutorialSteps.forEachIndexed { idx, _ ->
            Box(
              modifier =
                Modifier
                  .weight(1f)
                  .height(4.dp)
                  .background(
                    color =
                      if (idx <= stepIndex) MaterialTheme.colorScheme.primary
                      else MaterialTheme.colorScheme.outlineVariant,
                    shape = MaterialTheme.shapes.extraSmall,
                  )
            )
          }
        }

        Surface(
          color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
          shape = MaterialTheme.shapes.extraSmall,
        ) {
          Text(
            text = step.tabHint,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
          )
        }

        Text(
          text = step.summary,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
        )

        Text(
          text = step.detail,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        step.targetTab?.let { tab ->
          OutlinedButton(
            onClick = {
              onNavigateToTab(tab)
              onDismiss()
            },
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("tutorial_jump_${tab.name.lowercase()}"),
          ) {
            Text(
              when (tab) {
                AppTab.PS2 -> "Open PS2 Tab"
                AppTab.FORMAT -> "Open Format Tab"
                AppTab.SPECS -> "Open Settings Tab"
              }
            )
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          if (isLast) onDismiss() else stepIndex++
        },
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.heightIn(min = 48.dp).testTag("tutorial_next_button"),
      ) {
        Text(if (isLast) "Finish" else "Next")
        if (!isLast) {
          Spacer(modifier = Modifier.width(4.dp))
          Icon(
            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
          )
        }
      }
    },
    dismissButton = {
      if (stepIndex > 0) {
        TextButton(
          onClick = { stepIndex-- },
          shape = MaterialTheme.shapes.small,
          modifier = Modifier.heightIn(min = 48.dp).testTag("tutorial_back_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
          )
          Spacer(modifier = Modifier.width(4.dp))
          Text("Back")
        }
      } else {
        TextButton(
          onClick = onDismiss,
          shape = MaterialTheme.shapes.small,
          modifier = Modifier.heightIn(min = 48.dp).testTag("tutorial_close_button"),
        ) {
          Text("Close")
        }
      }
    },
  )
}

@Composable
fun PsSafeEjectDialog(
  driveLabel: String,
  onOpenStorageSettings: () -> Unit,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    shape = MaterialTheme.shapes.medium,
    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    modifier = Modifier.psBevelFrame(cornerRadius = 6.dp, highlighted = true).testTag("ps2_eject_dialog"),
    icon = {
      Icon(
        imageVector = Icons.Rounded.CheckCircle,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.tertiary,
      )
    },
    title = {
      Text(
        text = "Safe to Eject Drive",
        style = MaterialTheme.typography.titleLarge,
        textAlign = TextAlign.Center,
      )
    },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Surface(
          modifier = Modifier.fillMaxWidth().psBevelFrame(cornerRadius = 4.dp),
          shape = MaterialTheme.shapes.small,
          color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f),
        ) {
          Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
              text = driveLabel,
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.Bold,
            )
            Text(
              text = "Open2Loader closed all drive locks and released folder access.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
        Text(
          text =
            "For full OS unmount on Android, tap Open Android Storage and select Eject on your USB drive before unplugging.",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(
          onClick = onOpenStorageSettings,
          shape = MaterialTheme.shapes.small,
          modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("ps2_open_storage_settings_button"),
        ) {
          Icon(imageVector = Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("Open Android Storage")
        }
      }
    },
    confirmButton = {
      Button(
        onClick = onDismiss,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.heightIn(min = 48.dp).testTag("ps2_eject_done_button"),
      ) {
        Text("Done")
      }
    },
  )
}
