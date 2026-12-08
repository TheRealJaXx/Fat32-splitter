package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.SettingsRepository
import com.example.engine.Ps2ArtworkManager
import com.example.engine.Ps2BuildSummary
import com.example.engine.Ps2DriveGame
import com.example.engine.Ps2DriveLibrary
import com.example.engine.Ps2DriveLibraryManager
import com.example.engine.Ps2FileClassification
import com.example.engine.Ps2RootMode
import com.example.engine.Ps2SmbBuilder
import com.example.engine.Ps2SmbFolder
import com.example.engine.SafFileHelper
import com.example.engine.SplitNaming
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
import kotlinx.coroutines.flow.first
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
  val autoDownloadArtwork: Boolean = true,
  val ps2TransferState: TransferProgressState = TransferProgressState.Idle,
  val driveLibrary: Ps2DriveLibrary? = null,
  val downloadingArtGameIds: Set<String> = emptySet(),
  val isDownloadingAllArt: Boolean = false,
  val pendingDeleteGame: Ps2DriveGame? = null,
  val ejectedDriveLabel: String? = null,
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

  private val settingsRepo = SettingsRepository(application)
  private val _uiState = MutableStateFlow(Ps2UiState())
  val uiState: StateFlow<Ps2UiState> = _uiState.asStateFlow()

  private val _events = MutableSharedFlow<String>(extraBufferCapacity = 4)
  val events: SharedFlow<String> = _events.asSharedFlow()

  private val attemptedAutoArtGameIds = mutableSetOf<String>()

  init {
    viewModelScope.launch {
      settingsRepo.settingsFlow.collect { settings ->
        _uiState.update { it.copy(autoDownloadArtwork = settings.autoDownloadArtwork) }
      }
    }

    viewModelScope.launch {
      TransferCoordinator.ps2ProgressState.collect { progress ->
        _uiState.update { it.copy(ps2TransferState = progress) }
        if (progress is TransferProgressState.Completed) {
          val state = _uiState.value
          state.targetTreeUri?.let { uri -> inspectCurrentTree(uri, state.rootMode, autoFetchArt = true) }
        }
      }
    }
  }

  fun onTargetDrivePicked(treeUri: Uri) {
    val app = getApplication<Application>()
    SafFileHelper.takePersistablePermission(app, treeUri, writeAccess = true)
    attemptedAutoArtGameIds.clear()
    _uiState.update {
      it.copy(
        targetTreeUri = treeUri,
        lastBuildSummary = null,
        buildError = null,
      )
    }
    inspectCurrentTree(treeUri, _uiState.value.rootMode, autoFetchArt = true)
  }

  fun selectRootMode(mode: Ps2RootMode) {
    attemptedAutoArtGameIds.clear()
    _uiState.update { it.copy(rootMode = mode, lastBuildSummary = null, buildError = null) }
    _uiState.value.targetTreeUri?.let { uri ->
      inspectCurrentTree(uri, mode, autoFetchArt = true)
    }
  }

  private fun inspectCurrentTree(
    treeUri: Uri,
    mode: Ps2RootMode,
    autoFetchArt: Boolean = false,
  ) {
    val app = getApplication<Application>()
    viewModelScope.launch {
      _uiState.update { it.copy(isInspecting = true) }
      try {
        val inspection = Ps2SmbBuilder.inspectTree(app, treeUri, mode)
        val library = Ps2DriveLibraryManager.syncAndScanDriveLibrary(app, treeUri, mode)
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
        if (autoFetchArt && _uiState.value.autoDownloadArtwork && library.missingArtworkCount > 0) {
          autoDownloadMissingArtwork(treeUri, mode, library)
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
    inspectCurrentTree(uri, state.rootMode, autoFetchArt = false)
  }

  fun toggleAutoDownloadArtwork(enabled: Boolean) {
    viewModelScope.launch {
      settingsRepo.updateAutoDownloadArtwork(enabled)
    }
    if (enabled) {
      val state = _uiState.value
      val uri = state.targetTreeUri ?: return
      val lib = state.driveLibrary ?: return
      if (lib.missingArtworkCount > 0) {
        viewModelScope.launch { autoDownloadMissingArtwork(uri, state.rootMode, lib) }
      }
    }
  }

  private suspend fun autoDownloadMissingArtwork(
    treeUri: Uri,
    mode: Ps2RootMode,
    library: Ps2DriveLibrary,
  ) {
    val pending =
      library.games.filter {
        !it.hasArtwork && it.canDownloadArtwork && attemptedAutoArtGameIds.add("${mode.id}:${it.gameId}")
      }
    if (pending.isEmpty()) return
    downloadCoversForGames(treeUri, mode, pending, announceIfNoneFound = false)
  }

  fun downloadArtworkForGame(game: Ps2DriveGame) {
    val state = _uiState.value
    val treeUri = state.targetTreeUri ?: return
    if (!game.canDownloadArtwork) {
      _events.tryEmit("Set a valid PS2 Game ID (e.g. SLUS_203.12) to fetch cover art")
      return
    }
    viewModelScope.launch {
      downloadCoversForGames(treeUri, state.rootMode, listOf(game), announceIfNoneFound = true)
    }
  }

  fun downloadMissingArtwork() {
    val state = _uiState.value
    val treeUri = state.targetTreeUri ?: return
    val gamesToFetch = state.driveLibrary?.games?.filter { !it.hasArtwork && it.canDownloadArtwork }.orEmpty()
    if (gamesToFetch.isEmpty()) {
      _events.tryEmit("All detected games already have OPL artwork")
      return
    }
    viewModelScope.launch {
      downloadCoversForGames(treeUri, state.rootMode, gamesToFetch, announceIfNoneFound = true)
    }
  }

  private suspend fun downloadCoversForGames(
    treeUri: Uri,
    mode: Ps2RootMode,
    games: List<Ps2DriveGame>,
    announceIfNoneFound: Boolean,
  ) {
    val app = getApplication<Application>()
    _uiState.update { state ->
      state.copy(
        isDownloadingAllArt = games.size > 1,
        downloadingArtGameIds = state.downloadingArtGameIds + games.map { it.id },
      )
    }

    var downloadedCount = 0
    val uniqueByGameId = games.distinctBy { it.gameId }
    val updatedArtByGameId = mutableMapOf<String, Uri>()

    try {
      for (game in uniqueByGameId) {
        val savedUri = Ps2ArtworkManager.downloadCoverToDrive(app, treeUri, mode, game.gameId)
        if (savedUri != null) {
          downloadedCount++
          updatedArtByGameId[game.gameId] = savedUri
        }
      }

      if (updatedArtByGameId.isNotEmpty()) {
        val inspection = Ps2SmbBuilder.inspectTree(app, treeUri, mode)
        _uiState.update { state ->
          val currentLib = state.driveLibrary
          val patchedLib =
            currentLib?.copy(
              games =
                currentLib.games.map { item ->
                  val newUri = updatedArtByGameId[item.gameId]
                  if (newUri != null) item.copy(artUri = newUri) else item
                }
            )
          state.copy(
            driveLibrary = patchedLib,
            existingUpperFolderNames = inspection.existingUpperNames,
          )
        }
        _events.tryEmit("Saved $downloadedCount OPL cover(s) to ART/")
      } else if (announceIfNoneFound) {
        _events.tryEmit("No OPL cover art found online for selected game(s)")
      }
    } finally {
      _uiState.update { state ->
        state.copy(
          isDownloadingAllArt = false,
          downloadingArtGameIds = state.downloadingArtGameIds - games.map { it.id }.toSet(),
        )
      }
    }
  }

  fun requestDeleteGame(game: Ps2DriveGame) {
    _uiState.update { it.copy(pendingDeleteGame = game) }
  }

  fun dismissDeleteDialog() {
    _uiState.update { it.copy(pendingDeleteGame = null) }
  }

  fun confirmDeleteGame() {
    val state = _uiState.value
    val game = state.pendingDeleteGame ?: return
    val treeUri = state.targetTreeUri ?: return
    val app = getApplication<Application>()
    _uiState.update { it.copy(pendingDeleteGame = null, isInspecting = true) }

    viewModelScope.launch {
      try {
        val updated = Ps2DriveLibraryManager.deleteGameFromDrive(app, treeUri, state.rootMode, game)
        _uiState.update { it.copy(driveLibrary = updated, isInspecting = false) }
        _events.tryEmit("Deleted ${game.displayTitle}")
      } catch (t: Throwable) {
        _uiState.update {
          it.copy(isInspecting = false, buildError = t.message ?: "Could not delete ${game.displayTitle}")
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

  fun startPs2GameJob() {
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
    viewModelScope.launch {
      val overwriteExisting = settingsRepo.settingsFlow.first().overwriteExisting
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
            buildError = t.message ?: "Android denied folder creation on the selected drive. Format as GPT + FAT32 or exFAT.",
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

  fun safelyEjectDrive() {
    val state = _uiState.value
    val uri = state.targetTreeUri ?: return
    if (
      state.isBuilding ||
        state.isInspecting ||
        state.isDownloadingAllArt ||
        state.ps2TransferState is TransferProgressState.Running
    ) {
      _events.tryEmit("Wait for the active transfer or artwork download to finish before ejecting.")
      return
    }

    val app = getApplication<Application>()
    val label = state.effectiveTargetLabel ?: state.targetDisplayName ?: "USB Drive"
    runCatching {
      app.contentResolver.releasePersistableUriPermission(
        uri,
        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
      )
    }
    attemptedAutoArtGameIds.clear()
    _uiState.update {
      it.copy(
        targetTreeUri = null,
        targetDisplayName = null,
        existingUpperFolderNames = emptySet(),
        hasPs2SmbDir = false,
        driveLibrary = null,
        lastBuildSummary = null,
        pendingDeleteGame = null,
        ejectedDriveLabel = label,
      )
    }
    _events.tryEmit("Released Open2Loader access to $label")
  }

  fun dismissEjectDialog() {
    _uiState.update { it.copy(ejectedDriveLabel = null) }
  }
}
