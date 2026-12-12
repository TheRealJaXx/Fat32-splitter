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
import com.example.engine.Ps2GameArtworkSet
import com.example.engine.Ps2RootMode
import com.example.engine.Ps2SmbBuilder
import com.example.engine.Ps2SmbFolder
import com.example.engine.SafFileHelper
import com.example.engine.SplitNaming
import com.example.ftp.FtpConnectionConfig
import com.example.ftp.FtpPathUtils
import com.example.ftp.FtpRemoteEntry
import com.example.ftp.Ps2FtpLibraryManager
import com.example.model.TransferProgressState
import com.example.service.ActivePs2GameJobConfig
import com.example.service.Ps2TransferDestination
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

enum class Ps2ConnectionSlot {
  SLOT_1_USB,
  SLOT_2_FTP,
}

data class Ps2UiState(
  val activeSlot: Ps2ConnectionSlot = Ps2ConnectionSlot.SLOT_1_USB,
  val targetTreeUri: Uri? = null,
  val targetDisplayName: String? = null,
  val rootMode: Ps2RootMode = Ps2RootMode.DRIVE_ROOT,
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
  val selectedGameForDetail: Ps2DriveGame? = null,
  val pendingDeleteGame: Ps2DriveGame? = null,
  val ejectedDriveLabel: String? = null,
  // Slot 2: Router USB Drive over FTP
  val ftpHost: String = "192.168.1.1",
  val ftpPortText: String = "21",
  val ftpUsername: String = "",
  val ftpPassword: String = "",
  val ftpRemotePath: String = "/",
  val ftpAnonymous: Boolean = false,
  val ftpConnected: Boolean = false,
  val ftpEffectiveBasePath: String? = null,
  val ftpIsConnecting: Boolean = false,
  val ftpConnectionError: String? = null,
  val showFtpEditor: Boolean = true,
  val showFtpBrowser: Boolean = false,
  val ftpBrowsePath: String = "/",
  val ftpBrowseEntries: List<FtpRemoteEntry> = emptyList(),
  val ftpIsBrowsing: Boolean = false,
) {
  val isFtpSlot: Boolean
    get() = activeSlot == Ps2ConnectionSlot.SLOT_2_FTP

  val hasActiveTarget: Boolean
    get() =
      if (isFtpSlot) {
        ftpConnected && ftpEffectiveBasePath != null
      } else {
        targetTreeUri != null
      }

  fun currentFtpConfig(): FtpConnectionConfig =
    FtpConnectionConfig(
      host = ftpHost.trim(),
      port = ftpPortText.toIntOrNull()?.coerceIn(1, 65535) ?: 21,
      username = ftpUsername,
      password = ftpPassword,
      remotePath = ftpRemotePath.ifBlank { "/" },
      anonymous = ftpAnonymous,
    )

  val effectiveTargetLabel: String?
    get() =
      if (isFtpSlot) {
        if (ftpConnected && ftpEffectiveBasePath != null) {
          currentFtpConfig().displayEndpoint(ftpEffectiveBasePath)
        } else {
          null
        }
      } else {
        targetDisplayName?.let { name ->
          if (rootMode == Ps2RootMode.PS2SMB_SUBFOLDER) {
            "$name/${Ps2SmbBuilder.PS2SMB_DIR_NAME}"
          } else {
            name
          }
        }
      }

  val usbTargetLabel: String?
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
      return when {
        isFtpSlot -> {
          val base = ftpEffectiveBasePath?.trimEnd('/') ?: ""
          if (base.isEmpty() || base == "/") "/$folder/$isoName" else "$base/$folder/$isoName"
        }
        rootMode == Ps2RootMode.PS2SMB_SUBFOLDER -> "${Ps2SmbBuilder.PS2SMB_DIR_NAME}/$folder/$isoName"
        else -> "$folder/$isoName"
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
  private var loadedFtpProfileFromSettings = false
  private var usbDriveLibrary: Ps2DriveLibrary? = null
  private var ftpDriveLibrary: Ps2DriveLibrary? = null
  private var usbUpperFolderNames: Set<String> = emptySet()
  private var ftpUpperFolderNames: Set<String> = emptySet()

  init {
    viewModelScope.launch {
      settingsRepo.settingsFlow.collect { settings ->
        _uiState.update { state ->
          if (!loadedFtpProfileFromSettings) {
            loadedFtpProfileFromSettings = true
            state.copy(
              autoDownloadArtwork = settings.autoDownloadArtwork,
              ftpHost = settings.ftpHost,
              ftpPortText = settings.ftpPort.toString(),
              ftpUsername = settings.ftpUsername,
              ftpRemotePath = settings.ftpRemotePath,
              ftpAnonymous = settings.ftpAnonymous,
            )
          } else {
            state.copy(autoDownloadArtwork = settings.autoDownloadArtwork)
          }
        }
      }
    }

    viewModelScope.launch {
      TransferCoordinator.ps2ProgressState.collect { progress ->
        _uiState.update { it.copy(ps2TransferState = progress) }
        if (progress is TransferProgressState.Completed) {
          refreshDriveLibrary(autoFetchArt = true)
        }
      }
    }
  }

  fun selectConnectionSlot(slot: Ps2ConnectionSlot) {
    if (_uiState.value.activeSlot == slot) return
    _uiState.update { state ->
      val nextLibrary = if (slot == Ps2ConnectionSlot.SLOT_1_USB) usbDriveLibrary else ftpDriveLibrary
      val nextFolders = if (slot == Ps2ConnectionSlot.SLOT_1_USB) usbUpperFolderNames else ftpUpperFolderNames
      state.copy(
        activeSlot = slot,
        driveLibrary = nextLibrary,
        existingUpperFolderNames = nextFolders,
        selectedGameForDetail = null,
        pendingDeleteGame = null,
        buildError = null,
      )
    }
  }

  fun updateFtpHost(host: String) {
    _uiState.update { it.copy(ftpHost = host, ftpConnectionError = null) }
  }

  fun updateFtpPort(portText: String) {
    val digitsOnly = portText.filter { it.isDigit() }.take(5)
    _uiState.update { it.copy(ftpPortText = digitsOnly, ftpConnectionError = null) }
  }

  fun updateFtpUsername(username: String) {
    _uiState.update { it.copy(ftpUsername = username, ftpConnectionError = null) }
  }

  fun updateFtpPassword(password: String) {
    _uiState.update { it.copy(ftpPassword = password, ftpConnectionError = null) }
  }

  fun updateFtpRemotePath(path: String) {
    _uiState.update { it.copy(ftpRemotePath = path, ftpConnectionError = null) }
  }

  fun toggleFtpAnonymous(anonymous: Boolean) {
    _uiState.update { it.copy(ftpAnonymous = anonymous, ftpConnectionError = null) }
  }

  fun toggleFtpEditor() {
    _uiState.update { it.copy(showFtpEditor = !it.showFtpEditor) }
  }

  fun connectFtpDrive(autoFetchArt: Boolean = true) {
    val state = _uiState.value
    val config = state.currentFtpConfig()
    if (config.normalizedHost.isBlank()) {
      _uiState.update { it.copy(ftpConnectionError = "Enter your router IP address or hostname (e.g. 192.168.1.1)") }
      return
    }
    if (state.ftpIsConnecting) return

    val app = getApplication<Application>()
    viewModelScope.launch {
      _uiState.update {
        it.copy(
          ftpIsConnecting = true,
          isInspecting = true,
          ftpConnectionError = null,
          buildError = null,
        )
      }
      settingsRepo.updateFtpProfile(
        host = config.normalizedHost,
        port = config.normalizedPort,
        username = config.username.trim(),
        remotePath = config.normalizedPath,
        anonymous = config.anonymous,
      )
      try {
        val result = Ps2FtpLibraryManager.syncAndScanFtpLibrary(app, config)
        ftpDriveLibrary = result.library
        ftpUpperFolderNames = result.existingUpperFolderNames
        _uiState.update { cur ->
          cur.copy(
            ftpConnected = true,
            ftpEffectiveBasePath = result.effectiveBasePath,
            ftpIsConnecting = false,
            isInspecting = false,
            showFtpEditor = false,
            ftpConnectionError = null,
            existingUpperFolderNames =
              if (cur.isFtpSlot) result.existingUpperFolderNames else cur.existingUpperFolderNames,
            driveLibrary = if (cur.isFtpSlot) result.library else cur.driveLibrary,
          )
        }
        if (result.library.autoSyncedUlCfg) {
          _events.tryEmit(
            "Updated ul.cfg on router drive (removed ${result.library.removedStaleCount}, fixed ${result.library.updatedPartCountCount})"
          )
        } else {
          _events.tryEmit(
            "Connected to ${config.displayEndpoint(result.effectiveBasePath)} (${result.library.games.size} game(s))"
          )
        }
        if (autoFetchArt && _uiState.value.autoDownloadArtwork && result.library.missingArtworkCount > 0) {
          autoDownloadMissingArtworkForFtp(config, result.effectiveBasePath, result.library)
        }
      } catch (t: Throwable) {
        _uiState.update {
          it.copy(
            ftpIsConnecting = false,
            isInspecting = false,
            ftpConnectionError = t.message ?: "Could not connect to FTP router drive",
          )
        }
      }
    }
  }

  fun disconnectFtpDrive() {
    ftpDriveLibrary = null
    ftpUpperFolderNames = emptySet()
    _uiState.update { state ->
      state.copy(
        ftpConnected = false,
        ftpEffectiveBasePath = null,
        ftpConnectionError = null,
        showFtpEditor = true,
        showFtpBrowser = false,
        driveLibrary = if (state.isFtpSlot) null else state.driveLibrary,
        existingUpperFolderNames = if (state.isFtpSlot) emptySet() else state.existingUpperFolderNames,
        selectedGameForDetail = if (state.isFtpSlot) null else state.selectedGameForDetail,
        pendingDeleteGame = if (state.isFtpSlot) null else state.pendingDeleteGame,
      )
    }
    _events.tryEmit("Disconnected from router FTP drive")
  }

  fun openFtpBrowser() {
    val state = _uiState.value
    val config = state.currentFtpConfig()
    if (config.normalizedHost.isBlank()) {
      _uiState.update { it.copy(ftpConnectionError = "Enter your router IP address before browsing folders") }
      return
    }
    val initialPath = FtpPathUtils.normalizePath(state.ftpRemotePath)
    _uiState.update {
      it.copy(
        showFtpBrowser = true,
        ftpBrowsePath = initialPath,
        ftpBrowseEntries = emptyList(),
        ftpConnectionError = null,
      )
    }
    loadFtpBrowseDirectory(config, initialPath)
  }

  fun navigateFtpBrowser(path: String) {
    val config = _uiState.value.currentFtpConfig()
    val clean = FtpPathUtils.normalizePath(path)
    _uiState.update { it.copy(ftpBrowsePath = clean) }
    loadFtpBrowseDirectory(config, clean)
  }

  fun navigateFtpBrowserUp() {
    val current = _uiState.value.ftpBrowsePath
    val parent = FtpPathUtils.parentPath(current)
    if (parent != current) {
      navigateFtpBrowser(parent)
    }
  }

  fun confirmFtpBrowserPath() {
    val chosen = _uiState.value.ftpBrowsePath
    _uiState.update {
      it.copy(
        ftpRemotePath = chosen,
        showFtpBrowser = false,
      )
    }
    connectFtpDrive(autoFetchArt = true)
  }

  fun dismissFtpBrowser() {
    _uiState.update { it.copy(showFtpBrowser = false) }
  }

  private fun loadFtpBrowseDirectory(config: FtpConnectionConfig, path: String) {
    viewModelScope.launch {
      _uiState.update { it.copy(ftpIsBrowsing = true, ftpConnectionError = null) }
      try {
        val dirs = Ps2FtpLibraryManager.listSubdirectories(config, path)
        _uiState.update { it.copy(ftpIsBrowsing = false, ftpBrowseEntries = dirs) }
      } catch (t: Throwable) {
        _uiState.update {
          it.copy(
            ftpIsBrowsing = false,
            ftpConnectionError = t.message ?: "Could not browse FTP directory $path",
          )
        }
      }
    }
  }

  fun createOplFoldersOnFtp() {
    val state = _uiState.value
    val basePath = state.ftpEffectiveBasePath
    if (!state.ftpConnected || basePath == null) {
      _events.tryEmit("Connect to the router FTP drive first")
      return
    }
    val config = state.currentFtpConfig()
    viewModelScope.launch {
      _uiState.update { it.copy(isBuilding = true, ftpConnectionError = null) }
      try {
        val created = Ps2FtpLibraryManager.createOplFolders(config, basePath)
        _uiState.update { it.copy(isBuilding = false) }
        _events.tryEmit(
          if (created.isNotEmpty()) "Created ${created.joinToString(", ")} on router drive"
          else "All standard OPL folders already exist on router drive"
        )
        connectFtpDrive(autoFetchArt = false)
      } catch (t: Throwable) {
        _uiState.update {
          it.copy(
            isBuilding = false,
            ftpConnectionError = t.message ?: "Could not create OPL folders on router FTP drive",
          )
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
        usbDriveLibrary = library
        usbUpperFolderNames = inspection.existingUpperNames
        _uiState.update { cur ->
          cur.copy(
            targetDisplayName = inspection.treeDisplayName,
            hasPs2SmbDir = inspection.hasPs2SmbFolder,
            existingUpperFolderNames =
              if (!cur.isFtpSlot) inspection.existingUpperNames else cur.existingUpperFolderNames,
            driveLibrary = if (!cur.isFtpSlot) library else cur.driveLibrary,
            isInspecting = false,
          )
        }
        if (library.autoSyncedUlCfg) {
          _events.tryEmit(
            "Updated ul.cfg automatically (removed ${library.removedStaleCount}, fixed ${library.updatedPartCountCount})"
          )
        }
        if (autoFetchArt && _uiState.value.autoDownloadArtwork && library.missingArtworkCount > 0) {
          autoDownloadMissingArtworkForUsb(treeUri, mode, library)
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

  fun refreshDriveLibrary(autoFetchArt: Boolean = false) {
    val state = _uiState.value
    if (state.isFtpSlot) {
      if (state.ftpConnected) {
        connectFtpDrive(autoFetchArt = autoFetchArt)
      }
    } else {
      val uri = state.targetTreeUri ?: return
      inspectCurrentTree(uri, state.rootMode, autoFetchArt = autoFetchArt)
    }
  }

  fun toggleAutoDownloadArtwork(enabled: Boolean) {
    viewModelScope.launch {
      settingsRepo.updateAutoDownloadArtwork(enabled)
    }
    if (enabled) {
      val state = _uiState.value
      val lib = state.driveLibrary ?: return
      if (lib.missingArtworkCount <= 0) return
      if (state.isFtpSlot) {
        val basePath = state.ftpEffectiveBasePath
        if (state.ftpConnected && basePath != null) {
          viewModelScope.launch {
            autoDownloadMissingArtworkForFtp(state.currentFtpConfig(), basePath, lib)
          }
        }
      } else {
        val uri = state.targetTreeUri ?: return
        viewModelScope.launch { autoDownloadMissingArtworkForUsb(uri, state.rootMode, lib) }
      }
    }
  }

  private suspend fun autoDownloadMissingArtworkForUsb(
    treeUri: Uri,
    mode: Ps2RootMode,
    library: Ps2DriveLibrary,
  ) {
    val pending =
      library.games.filter {
        it.hasMissingAnyArtwork && attemptedAutoArtGameIds.add("usb:${mode.id}:${it.gameId}")
      }
    if (pending.isEmpty()) return
    downloadCoversForUsb(treeUri, mode, pending, announceIfNoneFound = false)
  }

  private suspend fun autoDownloadMissingArtworkForFtp(
    config: FtpConnectionConfig,
    basePath: String,
    library: Ps2DriveLibrary,
  ) {
    val pending =
      library.games.filter {
        it.hasMissingAnyArtwork && attemptedAutoArtGameIds.add("ftp:${config.cacheKey}:${it.gameId}")
      }
    if (pending.isEmpty()) return
    downloadCoversForFtp(config, basePath, pending, announceIfNoneFound = false)
  }

  fun downloadArtworkForGame(game: Ps2DriveGame) {
    val state = _uiState.value
    if (!game.canDownloadArtwork) {
      _events.tryEmit("Set a valid PS2 Game ID (e.g. SLUS_203.12) to fetch cover art")
      return
    }
    if (state.isFtpSlot) {
      val basePath = state.ftpEffectiveBasePath ?: return
      if (!state.ftpConnected) return
      viewModelScope.launch {
        downloadCoversForFtp(state.currentFtpConfig(), basePath, listOf(game), announceIfNoneFound = true)
      }
    } else {
      val treeUri = state.targetTreeUri ?: return
      viewModelScope.launch {
        downloadCoversForUsb(treeUri, state.rootMode, listOf(game), announceIfNoneFound = true)
      }
    }
  }

  fun downloadMissingArtwork() {
    val state = _uiState.value
    val gamesToFetch = state.driveLibrary?.games?.filter { it.hasMissingAnyArtwork }.orEmpty()
    if (gamesToFetch.isEmpty()) {
      _events.tryEmit("All detected games already have complete OPL artwork")
      return
    }
    if (state.isFtpSlot) {
      val basePath = state.ftpEffectiveBasePath ?: return
      if (!state.ftpConnected) return
      viewModelScope.launch {
        downloadCoversForFtp(state.currentFtpConfig(), basePath, gamesToFetch, announceIfNoneFound = true)
      }
    } else {
      val treeUri = state.targetTreeUri ?: return
      viewModelScope.launch {
        downloadCoversForUsb(treeUri, state.rootMode, gamesToFetch, announceIfNoneFound = true)
      }
    }
  }

  private suspend fun downloadCoversForUsb(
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

    var downloadedFilesCount = 0
    val updatedArtByGameId = mutableMapOf<String, Ps2GameArtworkSet>()

    try {
      for (game in games.distinctBy { it.gameId }) {
        val missingTypes = game.effectiveArtwork.missingTypes
        if (missingTypes.isEmpty()) continue
        val savedSet =
          Ps2ArtworkManager.downloadArtworkPackToDrive(
            context = app,
            treeUri = treeUri,
            rootMode = mode,
            gameId = game.gameId,
            displayTitle = game.displayTitle,
            typesToFetch = missingTypes,
          )
        if (savedSet.hasAnyArtwork) {
          downloadedFilesCount += savedSet.downloadedCount
          updatedArtByGameId[game.gameId] = game.effectiveArtwork.mergeMissingWith(savedSet)
        }
      }

      if (updatedArtByGameId.isNotEmpty()) {
        val inspection = Ps2SmbBuilder.inspectTree(app, treeUri, mode)
        usbUpperFolderNames = inspection.existingUpperNames
        applyUpdatedArtworkToLibrary(
          updatedArtByGameId = updatedArtByGameId,
          updatedUpperFolders = inspection.existingUpperNames,
          forFtpSlot = false,
          downloadedFilesCount = downloadedFilesCount,
        )
      } else if (announceIfNoneFound) {
        _events.tryEmit("No additional OPL artwork found online for selected game(s)")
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

  private suspend fun downloadCoversForFtp(
    config: FtpConnectionConfig,
    basePath: String,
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

    var downloadedFilesCount = 0
    val updatedArtByGameId = mutableMapOf<String, Ps2GameArtworkSet>()

    try {
      for (game in games.distinctBy { it.gameId }) {
        val missingTypes = game.effectiveArtwork.missingTypes
        if (missingTypes.isEmpty()) continue
        val savedSet =
          runCatching {
            Ps2FtpLibraryManager.downloadArtworkPackToFtp(
              context = app,
              config = config,
              basePath = basePath,
              gameId = game.gameId,
              displayTitle = game.displayTitle,
              typesToFetch = missingTypes,
            )
          }.getOrDefault(Ps2GameArtworkSet())
        if (savedSet.hasAnyArtwork) {
          downloadedFilesCount += savedSet.downloadedCount
          updatedArtByGameId[game.gameId] = game.effectiveArtwork.mergeMissingWith(savedSet)
        }
      }

      if (updatedArtByGameId.isNotEmpty()) {
        ftpUpperFolderNames = ftpUpperFolderNames + Ps2SmbFolder.ART.folderName.uppercase()
        applyUpdatedArtworkToLibrary(
          updatedArtByGameId = updatedArtByGameId,
          updatedUpperFolders = ftpUpperFolderNames,
          forFtpSlot = true,
          downloadedFilesCount = downloadedFilesCount,
        )
      } else if (announceIfNoneFound) {
        _events.tryEmit("No additional OPL artwork found online for selected game(s)")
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

  private fun applyUpdatedArtworkToLibrary(
    updatedArtByGameId: Map<String, Ps2GameArtworkSet>,
    updatedUpperFolders: Set<String>,
    forFtpSlot: Boolean,
    downloadedFilesCount: Int,
  ) {
    fun patchLibrary(current: Ps2DriveLibrary?): Ps2DriveLibrary? =
      current?.copy(
        games =
          current.games.map { item ->
            val newSet = updatedArtByGameId[item.gameId]
            if (newSet != null) {
              item.copy(artUri = newSet.frontCoverUri ?: item.artUri, artwork = newSet)
            } else {
              item
            }
          }
      )

    if (forFtpSlot) {
      ftpDriveLibrary = patchLibrary(ftpDriveLibrary)
    } else {
      usbDriveLibrary = patchLibrary(usbDriveLibrary)
    }

    _uiState.update { state ->
      val updatedSelected =
        state.selectedGameForDetail?.let { detail ->
          val newSet = updatedArtByGameId[detail.gameId]
          if (newSet != null) {
            detail.copy(artUri = newSet.frontCoverUri ?: detail.artUri, artwork = newSet)
          } else {
            detail
          }
        }
      state.copy(
        driveLibrary =
          if (state.isFtpSlot == forFtpSlot) patchLibrary(state.driveLibrary) else state.driveLibrary,
        selectedGameForDetail = updatedSelected,
        existingUpperFolderNames =
          if (state.isFtpSlot == forFtpSlot) updatedUpperFolders else state.existingUpperFolderNames,
      )
    }
    _events.tryEmit("Saved $downloadedFilesCount OPL artwork file(s) to ART/")
  }

  fun inspectGameDetails(game: Ps2DriveGame) {
    _uiState.update { it.copy(selectedGameForDetail = game) }
  }

  fun dismissGameDetails() {
    _uiState.update { it.copy(selectedGameForDetail = null) }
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
    val app = getApplication<Application>()

    if (state.isFtpSlot) {
      val basePath = state.ftpEffectiveBasePath ?: return
      if (!state.ftpConnected) return
      val config = state.currentFtpConfig()
      _uiState.update {
        it.copy(
          pendingDeleteGame = null,
          selectedGameForDetail =
            if (it.selectedGameForDetail?.id == game.id) null else it.selectedGameForDetail,
          isInspecting = true,
        )
      }
      viewModelScope.launch {
        try {
          val updated = Ps2FtpLibraryManager.deleteGameFromFtp(app, config, basePath, game)
          ftpDriveLibrary = updated.library
          ftpUpperFolderNames = updated.existingUpperFolderNames
          _uiState.update { cur ->
            cur.copy(
              driveLibrary = if (cur.isFtpSlot) updated.library else cur.driveLibrary,
              existingUpperFolderNames =
                if (cur.isFtpSlot) updated.existingUpperFolderNames else cur.existingUpperFolderNames,
              isInspecting = false,
            )
          }
          _events.tryEmit("Deleted ${game.displayTitle} from router drive")
        } catch (t: Throwable) {
          _uiState.update {
            it.copy(
              isInspecting = false,
              ftpConnectionError = t.message ?: "Could not delete ${game.displayTitle}",
            )
          }
        }
      }
      return
    }

    val treeUri = state.targetTreeUri ?: return
    _uiState.update {
      it.copy(
        pendingDeleteGame = null,
        selectedGameForDetail =
          if (it.selectedGameForDetail?.id == game.id) null else it.selectedGameForDetail,
        isInspecting = true,
      )
    }

    viewModelScope.launch {
      try {
        val updated = Ps2DriveLibraryManager.deleteGameFromDrive(app, treeUri, state.rootMode, game)
        usbDriveLibrary = updated
        _uiState.update { cur ->
          cur.copy(
            driveLibrary = if (!cur.isFtpSlot) updated else cur.driveLibrary,
            isInspecting = false,
          )
        }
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
    val isoUri = state.selectedIsoUri
    val isoName = state.selectedIsoName

    val destination: Ps2TransferDestination =
      if (state.isFtpSlot) {
        val basePath = state.ftpEffectiveBasePath
        if (!state.ftpConnected || basePath == null) {
          _events.tryEmit("Connect to your router FTP drive in Slot 2 first")
          return
        }
        Ps2TransferDestination.FtpRouter(config = state.currentFtpConfig(), basePath = basePath)
      } else {
        val treeUri = state.targetTreeUri
        if (treeUri == null) {
          _events.tryEmit("Choose your FAT32 USB drive or folder first")
          return
        }
        Ps2TransferDestination.UsbSaf(outputTreeUri = treeUri, rootMode = state.rootMode)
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
          currentPartLabel =
            if (state.isFtpSlot) "Connecting to FTP router..." else "Preparing transfer...",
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
            destination = destination,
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
        usbUpperFolderNames = inspection.existingUpperNames
        _uiState.update { cur ->
          cur.copy(
            isBuilding = false,
            lastBuildSummary = summary,
            hasPs2SmbDir = inspection.hasPs2SmbFolder,
            existingUpperFolderNames =
              if (!cur.isFtpSlot) inspection.existingUpperNames else cur.existingUpperFolderNames,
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
            buildError = t.message ?: "Android denied folder creation on the selected drive. Format as MBR + FAT32 or exFAT.",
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
    if (state.isFtpSlot) {
      if (state.ps2TransferState is TransferProgressState.Running || state.isDownloadingAllArt) {
        _events.tryEmit("Wait for the active FTP transfer or artwork download to finish first.")
        return
      }
      disconnectFtpDrive()
      return
    }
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
    val label = state.usbTargetLabel ?: state.targetDisplayName ?: "USB Drive"
    runCatching {
      app.contentResolver.releasePersistableUriPermission(
        uri,
        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
      )
    }
    usbDriveLibrary = null
    usbUpperFolderNames = emptySet()
    attemptedAutoArtGameIds.clear()
    _uiState.update { cur ->
      cur.copy(
        targetTreeUri = null,
        targetDisplayName = null,
        existingUpperFolderNames = if (!cur.isFtpSlot) emptySet() else cur.existingUpperFolderNames,
        hasPs2SmbDir = false,
        driveLibrary = if (!cur.isFtpSlot) null else cur.driveLibrary,
        lastBuildSummary = null,
        pendingDeleteGame = if (!cur.isFtpSlot) null else cur.pendingDeleteGame,
        ejectedDriveLabel = label,
      )
    }
    _events.tryEmit("Released Open2Loader access to $label")
  }

  fun dismissEjectDialog() {
    _uiState.update { it.copy(ejectedDriveLabel = null) }
  }
}
