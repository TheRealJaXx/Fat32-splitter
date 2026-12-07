package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.engine.Ps2BuildSummary
import com.example.engine.Ps2DriveLibrary
import com.example.engine.Ps2FileClassification
import com.example.engine.Ps2RootMode
import com.example.engine.Ps2SmbBuilder
import com.example.engine.Ps2SmbFolder
import com.example.engine.SafFileHelper
import com.example.engine.SplitNaming
import com.example.engine.UlCfgEntry
import com.example.model.TransferProgressState
import com.example.service.ActivePs2GameJobConfig
import com.example.service.SplitTransferService
import com.example.service.TransferCoordinator
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class Ps2UiState(
  val targetTreeUri: Uri? = null,
  val targetDisplayName: String? = null,
  val rootMode: Ps2RootMode = Ps2RootMode.PS2SMB_SUBFOLDER,
  val selectedFolders: Set<Ps2SmbFolder> =
    Ps2SmbFolder.entries.filter { it.defaultSelected }.toSet(),
  val existingUpperFolderNames: Set<String> = emptySet(),
  val hasPs2SmbDir: Boolean = false,
  val isInspecting: Boolean = false,
  val isBuilding: Boolean = false,
  val lastBuildSummary: Ps2BuildSummary? = null,
  val buildError: String? = null,
  val checkedFiles: List<Ps2FileClassification> = emptyList(),
  val selectedIsoUri: Uri? = null,
  val selectedIsoName: String? = null,
  val selectedIsoSizeBytes: Long = 0L,
  val isParsingIso: Boolean = false,
  val detectedFromSystemCnf: Boolean = false,
  val gameTitle: String = "",
  val gameId: String = "SLUS_000.00",
  val mediaTypeByte: Int = Ps2SmbBuilder.PS2_MEDIA_DVD,
  val splitAsUlCfg: Boolean = true,
  val verifyChecksums: Boolean = true,
  val ps2TransferState: TransferProgressState = TransferProgressState.Idle,
  val driveLibrary: Ps2DriveLibrary? = null,
) {
  val effectiveTargetLabel: String?
    get() =
      targetDisplayName?.let { name ->
        if (rootMode == Ps2RootMode.PS2SMB_SUBFOLDER) {
          "$name/${Ps2SmbBuilder.PS2SMB_DIR_NAME}"
        } else {
          name
        }
      }

  val exceedsFat32SingleFile: Boolean
    get() = selectedIsoSizeBytes > Ps2SmbBuilder.FAT32_MAX_FILE_BYTES

  val effectiveSplitAsUlCfg: Boolean
    get() = exceedsFat32SingleFile || splitAsUlCfg

  val expectedUlPartCount: Int
    get() =
      if (selectedIsoSizeBytes <= 0L) 1
      else SplitNaming.calculatePartCount(selectedIsoSizeBytes, Ps2SmbBuilder.PS2_UL_CHUNK_BYTES)

  val previewFirstPartName: String
    get() = Ps2SmbBuilder.ulPartFileName(gameTitle.ifBlank { "PS2_Game" }, gameId, 0)

  val previewLastPartName: String
    get() = Ps2SmbBuilder.ulPartFileName(gameTitle.ifBlank { "PS2_Game" }, gameId, expectedUlPartCount - 1)

  val previewDirectIsoPath: String
    get() {
      val folder = if (mediaTypeByte == Ps2SmbBuilder.PS2_MEDIA_CD) "CD" else "DVD"
      val ext = selectedIsoName?.substringAfterLast('.', "iso")?.lowercase() ?: "iso"
      val isoName = Ps2SmbBuilder.oplIsoFileName(gameId, gameTitle.ifBlank { "PS2_Game" }, ext)
      return if (rootMode == Ps2RootMode.PS2SMB_SUBFOLDER) {
        "${Ps2SmbBuilder.PS2SMB_DIR_NAME}/$folder/$isoName"
      } else {
        "$folder/$isoName"
      }
    }
}

class Ps2ViewModel(application: Application) : AndroidViewModel(application) {

  private val _uiState = MutableStateFlow(Ps2UiState())
  val uiState: StateFlow<Ps2UiState> = _uiState.asStateFlow()

  private val _events = MutableSharedFlow<String>(extraBufferCapacity = 4)
  val events: SharedFlow<String> = _events.asSharedFlow()

  init {
    viewModelScope.launch {
      TransferCoordinator.ps2ProgressState.collect { progress ->
        _uiState.update { it.copy(ps2TransferState = progress) }
        if (progress is TransferProgressState.Completed) {
          val state = _uiState.value
          state.targetTreeUri?.let { uri -> inspectCurrentTree(uri, state.rootMode) }
        }
      }
    }
  }

  fun onTargetDrivePicked(treeUri: Uri) {
    val app = getApplication<Application>()
    SafFileHelper.takePersistablePermission(app, treeUri, writeAccess = true)
    _uiState.update {
      it.copy(
        targetTreeUri = treeUri,
        lastBuildSummary = null,
        buildError = null,
      )
    }
    inspectCurrentTree(treeUri, _uiState.value.rootMode)
  }

  fun selectRootMode(mode: Ps2RootMode) {
    _uiState.update { it.copy(rootMode = mode, lastBuildSummary = null, buildError = null) }
    _uiState.value.targetTreeUri?.let { uri ->
      inspectCurrentTree(uri, mode)
    }
  }

  private fun inspectCurrentTree(treeUri: Uri, mode: Ps2RootMode) {
    val app = getApplication<Application>()
    viewModelScope.launch {
      _uiState.update { it.copy(isInspecting = true) }
      try {
        val inspection = Ps2SmbBuilder.inspectTree(app, treeUri, mode)
        val library = Ps2SmbBuilder.syncUlCfgWithDrive(app, treeUri, mode)
        _uiState.update {
          it.copy(
            targetDisplayName = inspection.treeDisplayName,
            hasPs2SmbDir = inspection.hasPs2SmbFolder,
            existingUpperFolderNames = inspection.existingUpperNames,
            driveLibrary = library,
            isInspecting = false,
          )
        }
        if (library.autoSyncedUlCfg) {
          _events.tryEmit(
            "Updated ul.cfg automatically (removed ${library.removedStaleCount}, fixed ${library.updatedPartCountCount})"
          )
        }
      } catch (t: Throwable) {
        _uiState.update {
          it.copy(
            isInspecting = false,
            targetDisplayName = SafFileHelper.resolveTreeDisplayName(app, treeUri),
            buildError = t.message ?: "Could not inspect selected drive",
          )
        }
      }
    }
  }

  fun refreshDriveLibrary() {
    val state = _uiState.value
    val uri = state.targetTreeUri ?: return
    inspectCurrentTree(uri, state.rootMode)
  }

  fun deleteUlGame(entry: UlCfgEntry) {
    val state = _uiState.value
    val treeUri = state.targetTreeUri ?: return
    val app = getApplication<Application>()
    viewModelScope.launch {
      _uiState.update { it.copy(isInspecting = true) }
      try {
        val updated = Ps2SmbBuilder.deleteUlGameFromDrive(app, treeUri, state.rootMode, entry)
        _uiState.update { it.copy(driveLibrary = updated, isInspecting = false) }
        _events.tryEmit("Removed ${entry.gameTitle} and updated ul.cfg")
      } catch (t: Throwable) {
        _uiState.update {
          it.copy(isInspecting = false, buildError = t.message ?: "Could not delete ${entry.gameTitle}")
        }
      }
    }
  }

  fun onPs2IsoPicked(uri: Uri) {
    val app = getApplication<Application>()
    SafFileHelper.takePersistablePermission(app, uri, writeAccess = false)
    viewModelScope.launch {
      _uiState.update { it.copy(isParsingIso = true) }
      val doc = SafFileHelper.querySingleDocument(app, uri)
      if (doc == null) {
        _uiState.update { it.copy(isParsingIso = false) }
        _events.tryEmit("Unable to read selected PS2 ISO")
        return@launch
      }
      val meta =
        Ps2SmbBuilder.extractPs2IsoMetadata(
          context = app,
          uri = uri,
          fallbackFileName = doc.displayName,
          sizeBytes = doc.sizeBytes,
        )
      val mustSplit = doc.sizeBytes > Ps2SmbBuilder.FAT32_MAX_FILE_BYTES
      _uiState.update {
        it.copy(
          selectedIsoUri = uri,
          selectedIsoName = doc.displayName,
          selectedIsoSizeBytes = doc.sizeBytes,
          isParsingIso = false,
          detectedFromSystemCnf = meta.detectedFromSystemCnf,
          gameTitle = meta.gameTitle,
          gameId = meta.gameId,
          mediaTypeByte = meta.suggestedMediaTypeByte,
          splitAsUlCfg = mustSplit,
          ps2TransferState = TransferProgressState.Idle,
        )
      }
    }
  }

  fun updateGameTitle(title: String) {
    _uiState.update { it.copy(gameTitle = title.take(31)) }
  }

  fun updateGameId(id: String) {
    _uiState.update { it.copy(gameId = id.take(15)) }
  }

  fun selectMediaType(mediaTypeByte: Int) {
    _uiState.update { it.copy(mediaTypeByte = mediaTypeByte) }
  }

  fun setSplitAsUlCfg(split: Boolean) {
    _uiState.update { state ->
      val enforced = state.exceedsFat32SingleFile || split
      state.copy(splitAsUlCfg = enforced)
    }
  }

  fun toggleVerifyChecksums() {
    _uiState.update { it.copy(verifyChecksums = !it.verifyChecksums) }
  }

  fun clearSelectedIso() {
    _uiState.update {
      it.copy(
        selectedIsoUri = null,
        selectedIsoName = null,
        selectedIsoSizeBytes = 0L,
        detectedFromSystemCnf = false,
        gameTitle = "",
        gameId = "SLUS_000.00",
        ps2TransferState = TransferProgressState.Idle,
      )
    }
  }

  fun startPs2GameJob(overwriteExisting: Boolean = true) {
    val state = _uiState.value
    val treeUri = state.targetTreeUri
    val isoUri = state.selectedIsoUri
    val isoName = state.selectedIsoName
    if (treeUri == null) {
      _events.tryEmit("Choose your FAT32 USB drive or folder first")
      return
    }
    if (isoUri == null || isoName == null) {
      _events.tryEmit("Pick a PS2 ISO image first")
      return
    }
    if (state.ps2TransferState is TransferProgressState.Running) return

    val app = getApplication<Application>()
    TransferCoordinator.setPs2Progress(
      TransferProgressState.Running(
        isJoinMode = false,
        currentFileName = state.gameTitle.ifBlank { isoName },
        currentPartLabel = "Preparing transfer...",
        fileIndex = 1,
        totalFiles = 1,
        bytesProcessed = 0L,
        totalBytes = state.selectedIsoSizeBytes,
        speedBytesPerSec = 0L,
        elapsedMillis = 0L,
      )
    )
    SplitTransferService.startPs2Game(
      context = app,
      config =
        ActivePs2GameJobConfig(
          sourceUri = isoUri,
          sourceName = isoName,
          sourceSizeBytes = state.selectedIsoSizeBytes,
          outputTreeUri = treeUri,
          rootMode = state.rootMode,
          splitAsUlCfg = state.effectiveSplitAsUlCfg,
          gameTitle = state.gameTitle.ifBlank { Ps2SmbBuilder.deriveTitleFromFileName(isoName) },
          gameId = state.gameId.ifBlank { "SLUS_000.00" },
          mediaTypeByte = state.mediaTypeByte,
          verifyChecksums = state.verifyChecksums,
          overwriteExisting = overwriteExisting,
        ),
    )
  }

  fun cancelPs2GameJob() {
    SplitTransferService.cancel(getApplication())
  }

  fun dismissPs2TransferState() {
    TransferCoordinator.setPs2Progress(TransferProgressState.Idle)
  }

  fun toggleFolder(folder: Ps2SmbFolder) {
    _uiState.update { state ->
      val next = state.selectedFolders.toMutableSet()
      if (!next.add(folder)) {
        next.remove(folder)
      }
      state.copy(selectedFolders = next)
    }
  }

  fun selectDefaultFolders() {
    _uiState.update {
      it.copy(selectedFolders = Ps2SmbFolder.entries.filter { f -> f.defaultSelected }.toSet())
    }
  }

  fun selectAllFolders() {
    _uiState.update { it.copy(selectedFolders = Ps2SmbFolder.entries.toSet()) }
  }

  fun buildFolders() {
    val state = _uiState.value
    val treeUri = state.targetTreeUri
    if (treeUri == null) {
      _events.tryEmit("Choose your FAT32 USB drive or folder first")
      return
    }
    if (state.selectedFolders.isEmpty()) {
      _events.tryEmit("Select at least one PS2SMB folder to create")
      return
    }
    if (state.isBuilding) return

    val orderedFolders = Ps2SmbFolder.entries.filter { it in state.selectedFolders }
    val app = getApplication<Application>()
    viewModelScope.launch {
      _uiState.update { it.copy(isBuilding = true, buildError = null, lastBuildSummary = null) }
      try {
        val summary = Ps2SmbBuilder.buildPs2SmbFolders(app, treeUri, state.rootMode, orderedFolders)
        val inspection = Ps2SmbBuilder.inspectTree(app, treeUri, state.rootMode)
        _uiState.update {
          it.copy(
            isBuilding = false,
            lastBuildSummary = summary,
            hasPs2SmbDir = inspection.hasPs2SmbFolder,
            existingUpperFolderNames = inspection.existingUpperNames,
          )
        }
        val createdCount = summary.createdFolders.size
        _events.tryEmit(
          if (createdCount > 0) {
            "Created $createdCount folder(s) in ${summary.targetPathLabel}"
          } else {
            "All selected PS2SMB folders already exist"
          }
        )
      } catch (t: Throwable) {
        _uiState.update {
          it.copy(
            isBuilding = false,
            buildError = t.message ?: "Android denied folder creation on the selected drive. Make sure it is formatted as MBR + FAT32.",
          )
        }
      }
    }
  }

  fun checkPs2Files(uris: List<Uri>) {
    if (uris.isEmpty()) return
    val app = getApplication<Application>()
    viewModelScope.launch {
      val items = mutableListOf<Ps2FileClassification>()
      for (uri in uris) {
        val doc = SafFileHelper.querySingleDocument(app, uri) ?: continue
        items.add(Ps2SmbBuilder.classifyForFat32Ps2(doc.displayName, doc.sizeBytes))
      }
      _uiState.update { it.copy(checkedFiles = items) }
    }
  }

  fun clearCheckedFiles() {
    _uiState.update { it.copy(checkedFiles = emptyList()) }
  }

  fun dismissStatus() {
    _uiState.update { it.copy(lastBuildSummary = null, buildError = null) }
  }
}
