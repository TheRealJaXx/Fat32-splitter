package com.example.engine

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.example.model.ChunkSizePreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class Ps2RootMode(
  val id: String,
  val title: String,
  val subtitle: String,
) {
  PS2SMB_SUBFOLDER(
    id = "ps2smb",
    title = "PS2SMB/ Folder",
    subtitle = "Creates <Drive>/PS2SMB/DVD, CD, ART... (standard OPL SMB & backup tree)",
  ),
  DRIVE_ROOT(
    id = "root",
    title = "Drive Root (/)",
    subtitle = "Creates DVD, CD, ART... directly at drive root for PS2 USB FAT32 mode",
  ),
}

enum class Ps2SmbFolder(
  val folderName: String,
  val roleBadge: String,
  val description: String,
  val defaultSelected: Boolean,
) {
  DVD(
    folderName = "DVD",
    roleBadge = "PS2 DVD ISOs",
    description = "PS2 DVD game images (.iso) over 700 MiB up to the 4 GiB - 1 B FAT32 ceiling.",
    defaultSelected = true,
  ),
  CD(
    folderName = "CD",
    roleBadge = "PS2 CD Images",
    description = "Blue-disc PS2 CD images (<= 700 MiB .iso / .bin).",
    defaultSelected = true,
  ),
  ART(
    folderName = "ART",
    roleBadge = "Covers & Icons",
    description = "OPL box art, disc icons, backgrounds & screenshots.",
    defaultSelected = true,
  ),
  CFG(
    folderName = "CFG",
    roleBadge = "Game Configs",
    description = "Per-game OPL compatibility mode & GSM display configs.",
    defaultSelected = true,
  ),
  CHT(
    folderName = "CHT",
    roleBadge = "Cheat Files",
    description = "PS2RD cheat files named <GAME_ID>.cht.",
    defaultSelected = true,
  ),
  THM(
    folderName = "THM",
    roleBadge = "OPL Themes",
    description = "Custom OPL skin & UI theme folders (thm_*).",
    defaultSelected = true,
  ),
  VMC(
    folderName = "VMC",
    roleBadge = "Virtual MC",
    description = "Virtual Memory Card .bin images for OPL saves.",
    defaultSelected = true,
  ),
  APPS(
    folderName = "APPS",
    roleBadge = "ELF Homebrew",
    description = "PS2 homebrew .elf tools (uLaunchELF / OPL apps) & conf_apps.cfg.",
    defaultSelected = true,
  ),
  LNG(
    folderName = "LNG",
    roleBadge = "Languages",
    description = "Optional OPL UI translation .lng & font files.",
    defaultSelected = false,
  ),
  POPS(
    folderName = "POPS",
    roleBadge = "PS1 POPStarter",
    description = "Optional PS1 .VCD images and POPS_IOX.PAK.",
    defaultSelected = false,
  ),
}

data class Ps2TreeInspection(
  val treeDisplayName: String,
  val resolvedTargetLabel: String,
  val hasPs2SmbFolder: Boolean,
  val existingUpperNames: Set<String>,
)

data class Ps2BuildSummary(
  val treeDisplayName: String,
  val targetPathLabel: String,
  val createdFolders: List<String>,
  val existingFolders: List<String>,
  val createdPs2SmbRoot: Boolean,
)

data class Ps2FileClassification(
  val fileName: String,
  val sizeBytes: Long,
  val targetFolder: Ps2SmbFolder?,
  val fitsFat32SingleFile: Boolean,
  val note: String,
)

object Ps2SmbBuilder {

  const val PS2SMB_DIR_NAME = "PS2SMB"
  const val PS2_CD_MAX_BYTES = 734_003_200L // 700 MiB threshold between CD and DVD ISOs
  const val FAT32_MAX_FILE_BYTES = ChunkSizePreset.FAT32_MAX_BYTES

  suspend fun inspectTree(
    context: Context,
    treeUri: Uri,
    rootMode: Ps2RootMode,
  ): Ps2TreeInspection =
    withContext(Dispatchers.IO) {
      val resolver = context.contentResolver
      val treeName = SafFileHelper.resolveTreeDisplayName(context, treeUri)
      val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
      val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)
      val topDirs = SafFileHelper.listChildDirectoryNames(resolver, treeUri, rootDocUri)
      val ps2SmbUri = SafFileHelper.findChildDirectoryUri(resolver, treeUri, rootDocUri, PS2SMB_DIR_NAME)

      val effectiveDirs =
        when (rootMode) {
          Ps2RootMode.PS2SMB_SUBFOLDER ->
            if (ps2SmbUri != null) {
              SafFileHelper.listChildDirectoryNames(resolver, treeUri, ps2SmbUri)
            } else {
              emptySet()
            }
          Ps2RootMode.DRIVE_ROOT -> topDirs
        }

      val targetLabel =
        when (rootMode) {
          Ps2RootMode.PS2SMB_SUBFOLDER -> "$treeName/$PS2SMB_DIR_NAME"
          Ps2RootMode.DRIVE_ROOT -> treeName
        }

      Ps2TreeInspection(
        treeDisplayName = treeName,
        resolvedTargetLabel = targetLabel,
        hasPs2SmbFolder = ps2SmbUri != null,
        existingUpperNames = effectiveDirs.map { it.uppercase() }.toSet(),
      )
    }

  suspend fun buildPs2SmbFolders(
    context: Context,
    treeUri: Uri,
    rootMode: Ps2RootMode,
    folders: List<Ps2SmbFolder>,
  ): Ps2BuildSummary =
    withContext(Dispatchers.IO) {
      val resolver = context.contentResolver
      val treeName = SafFileHelper.resolveTreeDisplayName(context, treeUri)
      val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
      val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)

      var createdPs2SmbRoot = false
      val baseDocUri =
        when (rootMode) {
          Ps2RootMode.PS2SMB_SUBFOLDER -> {
            val existingBase =
              SafFileHelper.findChildDirectoryUri(resolver, treeUri, rootDocUri, PS2SMB_DIR_NAME)
            if (existingBase != null) {
              existingBase
            } else {
              createdPs2SmbRoot = true
              SafFileHelper.ensureSingleDirectory(resolver, treeUri, rootDocUri, PS2SMB_DIR_NAME)
            }
          }
          Ps2RootMode.DRIVE_ROOT -> rootDocUri
        }

      val existingNames =
        SafFileHelper.listChildDirectoryNames(resolver, treeUri, baseDocUri)
          .map { it.uppercase() }
          .toMutableSet()

      val created = mutableListOf<String>()
      val alreadyExisting = mutableListOf<String>()

      for (folder in folders) {
        if (existingNames.contains(folder.folderName.uppercase())) {
          alreadyExisting.add(folder.folderName)
        } else {
          SafFileHelper.ensureSingleDirectory(resolver, treeUri, baseDocUri, folder.folderName)
          existingNames.add(folder.folderName.uppercase())
          created.add(folder.folderName)
        }
      }

      val targetLabel =
        when (rootMode) {
          Ps2RootMode.PS2SMB_SUBFOLDER -> "$treeName/$PS2SMB_DIR_NAME"
          Ps2RootMode.DRIVE_ROOT -> treeName
        }

      Ps2BuildSummary(
        treeDisplayName = treeName,
        targetPathLabel = targetLabel,
        createdFolders = created,
        existingFolders = alreadyExisting,
        createdPs2SmbRoot = createdPs2SmbRoot,
      )
    }

  /**
   * Checks whether a selected PS2 file is valid for FAT32 and which PS2SMB folder it belongs in.
   */
  fun classifyForFat32Ps2(fileName: String, sizeBytes: Long): Ps2FileClassification {
    val ext = fileName.substringAfterLast('.', "").lowercase()
    val fitsFat32 = sizeBytes <= FAT32_MAX_FILE_BYTES
    return when (ext) {
      "iso" ->
        if (!fitsFat32) {
          Ps2FileClassification(
            fileName = fileName,
            sizeBytes = sizeBytes,
            targetFolder = Ps2SmbFolder.DVD,
            fitsFat32SingleFile = false,
            note = "Exceeds FAT32 4 GiB - 1 B limit (${SplitNaming.formatBytesHuman(sizeBytes)}). PS2 FAT32 USB/OPL requires splitting via USBUtil / ul.cfg.",
          )
        } else if (sizeBytes <= PS2_CD_MAX_BYTES) {
          Ps2FileClassification(
            fileName = fileName,
            sizeBytes = sizeBytes,
            targetFolder = Ps2SmbFolder.CD,
            fitsFat32SingleFile = true,
            note = "FAT32 OK • <=700 MiB CD-size ISO -> place in ${Ps2SmbFolder.CD.folderName}/",
          )
        } else {
          Ps2FileClassification(
            fileName = fileName,
            sizeBytes = sizeBytes,
            targetFolder = Ps2SmbFolder.DVD,
            fitsFat32SingleFile = true,
            note = "FAT32 OK • DVD ISO fits cleanly in ${Ps2SmbFolder.DVD.folderName}/",
          )
        }
      "bin", "cue" ->
        Ps2FileClassification(
          fileName = fileName,
          sizeBytes = sizeBytes,
          targetFolder = if (sizeBytes <= 64L * 1024L * 1024L) Ps2SmbFolder.VMC else Ps2SmbFolder.CD,
          fitsFat32SingleFile = fitsFat32,
          note =
            if (!fitsFat32) "Exceeds FAT32 4 GiB limit"
            else if (sizeBytes <= 64L * 1024L * 1024L) "FAT32 OK • Memory Card / small image -> ${Ps2SmbFolder.VMC.folderName}/"
            else "FAT32 OK • Convert BIN/CUE to ISO or place CD image in ${Ps2SmbFolder.CD.folderName}/",
        )
      "elf" ->
        Ps2FileClassification(
          fileName = fileName,
          sizeBytes = sizeBytes,
          targetFolder = Ps2SmbFolder.APPS,
          fitsFat32SingleFile = fitsFat32,
          note = "FAT32 OK • Homebrew ELF -> ${Ps2SmbFolder.APPS.folderName}/",
        )
      "cht" ->
        Ps2FileClassification(
          fileName = fileName,
          sizeBytes = sizeBytes,
          targetFolder = Ps2SmbFolder.CHT,
          fitsFat32SingleFile = fitsFat32,
          note = "FAT32 OK • PS2RD cheat file -> ${Ps2SmbFolder.CHT.folderName}/",
        )
      "cfg" ->
        Ps2FileClassification(
          fileName = fileName,
          sizeBytes = sizeBytes,
          targetFolder = Ps2SmbFolder.CFG,
          fitsFat32SingleFile = fitsFat32,
          note = "FAT32 OK • OPL config -> ${Ps2SmbFolder.CFG.folderName}/",
        )
      "vcd" ->
        Ps2FileClassification(
          fileName = fileName,
          sizeBytes = sizeBytes,
          targetFolder = Ps2SmbFolder.POPS,
          fitsFat32SingleFile = fitsFat32,
          note =
            if (!fitsFat32) "Exceeds FAT32 4 GiB limit"
            else "FAT32 OK • PS1 POPStarter VCD -> ${Ps2SmbFolder.POPS.folderName}/",
        )
      "png", "jpg", "jpeg", "bmp" ->
        Ps2FileClassification(
          fileName = fileName,
          sizeBytes = sizeBytes,
          targetFolder = Ps2SmbFolder.ART,
          fitsFat32SingleFile = fitsFat32,
          note = "FAT32 OK • OPL cover/artwork -> ${Ps2SmbFolder.ART.folderName}/",
        )
      "lng" ->
        Ps2FileClassification(
          fileName = fileName,
          sizeBytes = sizeBytes,
          targetFolder = Ps2SmbFolder.LNG,
          fitsFat32SingleFile = fitsFat32,
          note = "FAT32 OK • OPL language file -> ${Ps2SmbFolder.LNG.folderName}/",
        )
      else ->
        Ps2FileClassification(
          fileName = fileName,
          sizeBytes = sizeBytes,
          targetFolder = null,
          fitsFat32SingleFile = fitsFat32,
          note =
            if (!fitsFat32) "Exceeds FAT32 4 GiB - 1 B single-file limit"
            else "FAT32 OK • Within 4 GiB FAT32 limit",
        )
    }
  }
}
