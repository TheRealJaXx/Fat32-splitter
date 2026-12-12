package com.example.ui

import android.app.Application
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.net.Uri
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.engine.SafFileHelper
import com.example.engine.SplitNaming
import com.example.format.ActiveFormatJobConfig
import com.example.format.DriveFormatCoordinator
import com.example.format.ExFatFormatter
import com.example.format.Fat32FileEntry
import com.example.format.Fat32Formatter
import com.example.format.Fat32Volume
import com.example.format.FormatJobState
import com.example.format.MbrWriter
import com.example.format.NtfsFormatter
import com.example.format.PartitionScheme
import com.example.format.PartitionTableType
import com.example.format.TargetFilesystem
import com.example.format.UsbDriveInfo
import com.example.format.UsbScsiBlockDevice
import com.example.service.SplitTransferService
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class DirectUsbBrowserState(
  val connected: Boolean = false,
  val deviceId: Int? = null,
  val volumeLabel: String = "",
  val partitionScheme: PartitionScheme = PartitionScheme.UNKNOWN,
  val currentPath: String = "/",
  val entries: List<Fat32FileEntry> = emptyList(),
  val freeBytes: Long = 0L,
  val totalBytes: Long = 0L,
  val busy: Boolean = false,
  val copyProgress: String? = null,
  val error: String? = null,
  val showNewFolderDialog: Boolean = false,
  val newFolderName: String = "",
)

data class FormatUiState(
  val drives: List<UsbDriveInfo> = emptyList(),
  val selectedDeviceId: Int? = null,
  val partitionTable: PartitionTableType = PartitionTableType.MBR,
  val filesystem: TargetFilesystem = TargetFilesystem.FAT32,
  val volumeLabel: String = "PS2USB",
  val clusterSizeBytes: Int = TargetFilesystem.FAT32.defaultClusterBytes,
  val showAdvancedOptions: Boolean = false,
  val showConfirmDialog: Boolean = false,
  val confirmTypedText: String = "",
  val jobState: FormatJobState = FormatJobState.Idle,
  val safCheckResult: Pair<Boolean, String>? = null,
  val directUsb: DirectUsbBrowserState = DirectUsbBrowserState(),
) {
  val selectedDrive: UsbDriveInfo?
    get() = drives.firstOrNull { it.deviceId == selectedDeviceId } ?: drives.firstOrNull()

  val isFormatting: Boolean
    get() = jobState is FormatJobState.Formatting || jobState is FormatJobState.Probing

  val isConfirmPhraseMatched: Boolean
    get() = confirmTypedText.trim() == REQUIRED_CONFIRM_PHRASE

  val isOplPresetActive: Boolean
    get() =
      partitionTable == PartitionTableType.MBR &&
        filesystem == TargetFilesystem.FAT32 &&
        volumeLabel.trim().equals("PS2USB", ignoreCase = true) &&
        clusterSizeBytes == TargetFilesystem.FAT32.defaultClusterBytes

  val formatComboTitle: String
    get() = "${partitionTable.shortLabel} + ${filesystem.title}"

  companion object {
    const val REQUIRED_CONFIRM_PHRASE = "FORMAT"
  }
}

class FormatViewModel(application: Application) : AndroidViewModel(application) {

  private val _drives = MutableStateFlow<List<UsbDriveInfo>>(emptyList())
  private val _selectedDeviceId = MutableStateFlow<Int?>(null)
  private val _partitionTable = MutableStateFlow(PartitionTableType.MBR)
  private val _filesystem = MutableStateFlow(TargetFilesystem.FAT32)
  private val _volumeLabel = MutableStateFlow("PS2USB")
  private val _clusterSizeBytes = MutableStateFlow(TargetFilesystem.FAT32.defaultClusterBytes)
  private val _showAdvancedOptions = MutableStateFlow(false)
  private val _showConfirmDialog = MutableStateFlow(false)
  private val _confirmTypedText = MutableStateFlow("")
  private val _safCheckResult = MutableStateFlow<Pair<Boolean, String>?>(null)
  private val _directUsb = MutableStateFlow(DirectUsbBrowserState())

  private val _events = MutableSharedFlow<String>(extraBufferCapacity = 6)
  val events: SharedFlow<String> = _events.asSharedFlow()

  val uiState: StateFlow<FormatUiState> =
    combine(
      _drives,
      _selectedDeviceId,
      _partitionTable,
      _filesystem,
      _volumeLabel,
      _clusterSizeBytes,
      _showAdvancedOptions,
      _showConfirmDialog,
      _confirmTypedText,
      DriveFormatCoordinator.formatState,
      _safCheckResult,
      _directUsb,
    ) { values ->
      @Suppress("UNCHECKED_CAST")
      val drives = values[0] as List<UsbDriveInfo>
      val selectedId = values[1] as Int?
      val table = values[2] as PartitionTableType
      val fs = values[3] as TargetFilesystem
      val label = values[4] as String
      val cluster = values[5] as Int
      val showAdvanced = values[6] as Boolean
      val showConfirm = values[7] as Boolean
      val typed = values[8] as String
      val jobState = values[9] as FormatJobState
      @Suppress("UNCHECKED_CAST")
      val safCheck = values[10] as Pair<Boolean, String>?
      val directUsb = values[11] as DirectUsbBrowserState
      FormatUiState(
        drives = drives,
        selectedDeviceId = selectedId,
        partitionTable = table,
        filesystem = fs,
        volumeLabel = label,
        clusterSizeBytes = cluster,
        showAdvancedOptions = showAdvanced,
        showConfirmDialog = showConfirm,
        confirmTypedText = typed,
        jobState = jobState,
        safCheckResult = safCheck,
        directUsb = directUsb,
      )
    }.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5_000),
      initialValue = FormatUiState(),
    )

  init {
    refreshDevices()
  }

  fun refreshDevices() {
    val app = getApplication<Application>()
    val existingById = _drives.value.associateBy { it.deviceId }
    val detected =
      UsbScsiBlockDevice.listAttachedMassStorageDevices(app).map { fresh ->
        val prev = existingById[fresh.deviceId]
        if (prev != null && prev.hasPermission == fresh.hasPermission && prev.probed) {
          fresh.copy(
            probed = prev.probed,
            sectorSizeBytes = prev.sectorSizeBytes,
            totalSectors = prev.totalSectors,
            detectedScheme = prev.detectedScheme,
            probeError = prev.probeError,
          )
        } else {
          fresh
        }
      }
    _drives.value = detected
    if (_selectedDeviceId.value == null || detected.none { it.deviceId == _selectedDeviceId.value }) {
      _selectedDeviceId.value = detected.firstOrNull()?.deviceId
    }
    val openUsbId = _directUsb.value.deviceId
    if (openUsbId != null && detected.none { it.deviceId == openUsbId }) {
      _directUsb.value = DirectUsbBrowserState()
    }

    detected.filter { it.hasPermission && !it.probed }.forEach { drive ->
      probeDrive(drive.deviceId)
    }
  }

  fun selectDrive(deviceId: Int) {
    _selectedDeviceId.value = deviceId
    if (_directUsb.value.deviceId != null && _directUsb.value.deviceId != deviceId) {
      _directUsb.value = DirectUsbBrowserState()
    }
  }

  fun requestUsbPermission(deviceId: Int) {
    val app = getApplication<Application>()
    val usbManager = app.getSystemService(Context.USB_SERVICE) as? UsbManager ?: return
    val usbDevice = usbManager.deviceList.values.firstOrNull { it.deviceId == deviceId }
    if (usbDevice == null) {
      _events.tryEmit("USB drive no longer connected")
      refreshDevices()
      return
    }
    if (usbManager.hasPermission(usbDevice)) {
      probeDrive(deviceId)
      return
    }
    val flags =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
      } else {
        PendingIntent.FLAG_UPDATE_CURRENT
      }
    val permIntent =
      PendingIntent.getBroadcast(
        app,
        deviceId,
        Intent(ACTION_USB_PERMISSION).setPackage(app.packageName),
        flags,
      )
    usbManager.requestPermission(usbDevice, permIntent)
  }

  fun onUsbPermissionResult(device: UsbDevice?, granted: Boolean) {
    refreshDevices()
    if (granted && device != null) {
      probeDrive(device.deviceId)
    } else if (!granted) {
      _events.tryEmit("USB Host permission denied")
    }
  }

  fun probeDrive(deviceId: Int) {
    val app = getApplication<Application>()
    val usbManager = app.getSystemService(Context.USB_SERVICE) as? UsbManager ?: return
    val usbDevice = usbManager.deviceList.values.firstOrNull { it.deviceId == deviceId } ?: return
    if (!usbManager.hasPermission(usbDevice)) return

    viewModelScope.launch {
      val currentDrive = _drives.value.firstOrNull { it.deviceId == deviceId }
      DriveFormatCoordinator.setState(
        FormatJobState.Probing(currentDrive?.displayTitle ?: usbDevice.deviceName)
      )
      try {
        UsbScsiBlockDevice.open(app, usbDevice).use { blockDev ->
          val sec0 = blockDev.readSectors(0L, 1)
          val sec1 = if (blockDev.totalSectors > 1L) blockDev.readSectors(1L, 1) else null
          val scheme = MbrWriter.inspectPartitionScheme(sec0, sec1)

          _drives.value =
            _drives.value.map { d ->
              if (d.deviceId == deviceId) {
                d.copy(
                  hasPermission = true,
                  probed = true,
                  sectorSizeBytes = blockDev.sectorSizeBytes,
                  totalSectors = blockDev.totalSectors,
                  detectedScheme = scheme,
                  probeError = null,
                  vendorName = d.vendorName.ifBlank { blockDev.scsiVendor },
                  productName = d.productName.ifBlank { blockDev.scsiProduct },
                )
              } else {
                d
              }
            }
          DriveFormatCoordinator.setState(FormatJobState.Idle)
        }
      } catch (t: Throwable) {
        _drives.value =
          _drives.value.map { d ->
            if (d.deviceId == deviceId) {
              d.copy(probed = false, probeError = t.message ?: "SCSI probe failed")
            } else {
              d
            }
          }
        DriveFormatCoordinator.setState(FormatJobState.Idle)
        _events.tryEmit("Could not read USB drive: ${t.message ?: "I/O error"}")
      }
    }
  }

  fun openDirectUsb(path: String = _directUsb.value.currentPath) {
    val drive = uiState.value.selectedDrive
    if (drive == null) {
      _events.tryEmit("Plug in a USB drive first")
      return
    }
    if (!drive.hasPermission) {
      requestUsbPermission(drive.deviceId)
      return
    }
    val usbDevice = findUsbDevice(drive.deviceId)
    if (usbDevice == null) {
      _events.tryEmit("USB drive disconnected")
      refreshDevices()
      return
    }

    val normalizedTarget = normalizeFatPath(path)
    viewModelScope.launch {
      _directUsb.value = _directUsb.value.copy(busy = true, error = null, copyProgress = null)
      try {
        val snapshot =
          withContext(Dispatchers.IO) {
            UsbScsiBlockDevice.open(getApplication(), usbDevice).use { blockDev ->
              val vol = Fat32Volume.open(blockDev)
              val entries = vol.listDirectory(normalizedTarget)
              val freeBytes = vol.getFreeSpaceBytes()
              val totalBytes = vol.getTotalSpaceBytes()
              _directUsb.value.copy(
                connected = true,
                deviceId = drive.deviceId,
                volumeLabel = vol.volumeLabel,
                partitionScheme = vol.partitionScheme,
                currentPath = normalizedTarget,
                entries = entries,
                freeBytes = freeBytes,
                totalBytes = totalBytes,
                busy = false,
                copyProgress = null,
                error = null,
              )
            }
          }
        _directUsb.value = snapshot
      } catch (t: Throwable) {
        _directUsb.value =
          _directUsb.value.copy(
            busy = false,
            copyProgress = null,
            error = t.message ?: "Could not open USB drive as FAT32.",
          )
      }
    }
  }

  fun navigateDirectUsb(folderName: String) {
    val next = joinFatPath(_directUsb.value.currentPath, folderName)
    openDirectUsb(next)
  }

  fun navigateDirectUsbUp() {
    val cur = normalizeFatPath(_directUsb.value.currentPath)
    if (cur == "/") return
    val parent = "/" + cur.trim('/').split('/').dropLast(1).joinToString("/")
    openDirectUsb(normalizeFatPath(parent))
  }

  fun closeDirectUsb() {
    _directUsb.value = DirectUsbBrowserState()
  }

  fun dismissDirectUsbError() {
    _directUsb.value = _directUsb.value.copy(error = null)
  }

  fun openNewDirectFolderDialog() {
    _directUsb.value = _directUsb.value.copy(showNewFolderDialog = true, newFolderName = "")
  }

  fun updateNewFolderName(name: String) {
    _directUsb.value = _directUsb.value.copy(newFolderName = name.take(64))
  }

  fun dismissNewDirectFolderDialog() {
    _directUsb.value = _directUsb.value.copy(showNewFolderDialog = false, newFolderName = "")
  }

  fun createDirectUsbFolder(rawName: String = _directUsb.value.newFolderName) {
    val clean = rawName.trim()
    if (clean.isEmpty()) {
      _directUsb.value = _directUsb.value.copy(error = "Enter a folder name.")
      return
    }
    val drive = uiState.value.selectedDrive ?: return
    if (!drive.hasPermission) {
      requestUsbPermission(drive.deviceId)
      return
    }
    val usbDevice = findUsbDevice(drive.deviceId) ?: return
    val curPath = normalizeFatPath(_directUsb.value.currentPath)
    val targetFolderPath = joinFatPath(curPath, clean)

    viewModelScope.launch {
      _directUsb.value =
        _directUsb.value.copy(
          busy = true,
          error = null,
          showNewFolderDialog = false,
          newFolderName = "",
        )
      try {
        val updated =
          withContext(Dispatchers.IO) {
            UsbScsiBlockDevice.open(getApplication(), usbDevice).use { blockDev ->
              val vol = Fat32Volume.open(blockDev)
              vol.ensureDirectory(targetFolderPath)
              val entries = vol.listDirectory(curPath)
              val freeBytes = vol.getFreeSpaceBytes()
              val totalBytes = vol.getTotalSpaceBytes()
              _directUsb.value.copy(
                connected = true,
                deviceId = drive.deviceId,
                volumeLabel = vol.volumeLabel,
                partitionScheme = vol.partitionScheme,
                currentPath = curPath,
                entries = entries,
                freeBytes = freeBytes,
                totalBytes = totalBytes,
                busy = false,
              )
            }
          }
        _directUsb.value = updated
        _events.tryEmit("Created '$clean' directly on ${updated.partitionScheme.label} USB")
      } catch (t: Throwable) {
        _directUsb.value =
          _directUsb.value.copy(
            busy = false,
            error = t.message ?: "Failed to create folder '$clean'.",
          )
      }
    }
  }

  fun createFmcbAndOplFoldersOnDirectUsb() {
    val drive = uiState.value.selectedDrive ?: return
    if (!drive.hasPermission) {
      requestUsbPermission(drive.deviceId)
      return
    }
    val usbDevice = findUsbDevice(drive.deviceId) ?: return
    val curPath = normalizeFatPath(_directUsb.value.currentPath)

    viewModelScope.launch {
      _directUsb.value =
        _directUsb.value.copy(
          busy = true,
          error = null,
          copyProgress = "Creating FreeMcBoot & OPL folders...",
        )
      try {
        val updated =
          withContext(Dispatchers.IO) {
            UsbScsiBlockDevice.open(getApplication(), usbDevice).use { blockDev ->
              val vol = Fat32Volume.open(blockDev)
              FMCB_OPL_DEFAULT_FOLDERS.forEach { folder ->
                vol.ensureDirectory("/$folder")
              }
              val entries = vol.listDirectory(curPath)
              val freeBytes = vol.getFreeSpaceBytes()
              val totalBytes = vol.getTotalSpaceBytes()
              _directUsb.value.copy(
                connected = true,
                deviceId = drive.deviceId,
                volumeLabel = vol.volumeLabel,
                partitionScheme = vol.partitionScheme,
                currentPath = curPath,
                entries = entries,
                freeBytes = freeBytes,
                totalBytes = totalBytes,
                busy = false,
                copyProgress = null,
              )
            }
          }
        _directUsb.value = updated
        _events.tryEmit("Created FreeMcBoot (APPS, BOOT) & OPL folders directly on USB")
      } catch (t: Throwable) {
        _directUsb.value =
          _directUsb.value.copy(
            busy = false,
            copyProgress = null,
            error = t.message ?: "Failed to create FreeMcBoot folders on USB.",
          )
      }
    }
  }

  fun copyDocumentsToDirectUsb(uris: List<Uri>) {
    if (uris.isEmpty()) return
    val drive = uiState.value.selectedDrive
    if (drive == null) {
      _events.tryEmit("Connect a USB drive first")
      return
    }
    if (!drive.hasPermission) {
      requestUsbPermission(drive.deviceId)
      return
    }
    val usbDevice = findUsbDevice(drive.deviceId)
    if (usbDevice == null) {
      _events.tryEmit("USB drive disconnected")
      refreshDevices()
      return
    }

    val app = getApplication<Application>()
    val targetDir = normalizeFatPath(_directUsb.value.currentPath)

    viewModelScope.launch {
      _directUsb.value =
        _directUsb.value.copy(
          busy = true,
          error = null,
          copyProgress = "Preparing ${uris.size} file(s)...",
        )
      try {
        val (updatedState, copiedCount) =
          withContext(Dispatchers.IO) {
            UsbScsiBlockDevice.open(app, usbDevice).use { blockDev ->
              val vol = Fat32Volume.open(blockDev)
              var count = 0
              for ((index, uri) in uris.withIndex()) {
                val docInfo =
                  SafFileHelper.querySingleDocument(app, uri)
                    ?: throw IOException("Could not read selected file info")
                val sizeLabel =
                  if (docInfo.sizeBytes > 0L) " (${SplitNaming.formatBytesHuman(docInfo.sizeBytes)})" else ""
                _directUsb.value =
                  _directUsb.value.copy(
                    copyProgress = "Writing ${docInfo.displayName}$sizeLabel [${index + 1}/${uris.size}]..."
                  )
                val input =
                  app.contentResolver.openInputStream(uri)
                    ?: throw IOException("Could not open ${docInfo.displayName}")
                input.use { stream ->
                  vol.writeFile(
                    dirPath = targetDir,
                    fileName = docInfo.displayName,
                    input = stream,
                    overwrite = true,
                  ) { written ->
                    if (docInfo.sizeBytes > 0L) {
                      val pct = ((written * 100L) / docInfo.sizeBytes).coerceIn(0L, 100L)
                      _directUsb.value =
                        _directUsb.value.copy(
                          copyProgress =
                            "Writing ${docInfo.displayName} ($pct%) [${index + 1}/${uris.size}]..."
                        )
                    }
                  }
                }
                count++
              }
              val entries = vol.listDirectory(targetDir)
              val freeBytes = vol.getFreeSpaceBytes()
              val totalBytes = vol.getTotalSpaceBytes()
              val nextState =
                _directUsb.value.copy(
                  connected = true,
                  deviceId = drive.deviceId,
                  volumeLabel = vol.volumeLabel,
                  partitionScheme = vol.partitionScheme,
                  currentPath = targetDir,
                  entries = entries,
                  freeBytes = freeBytes,
                  totalBytes = totalBytes,
                  busy = false,
                  copyProgress = null,
                  error = null,
                )
              nextState to count
            }
          }
        _directUsb.value = updatedState
        _events.tryEmit("Copied $copiedCount file(s) directly to $targetDir on ${updatedState.partitionScheme.label} USB")
      } catch (t: Throwable) {
        _directUsb.value =
          _directUsb.value.copy(
            busy = false,
            copyProgress = null,
            error = t.message ?: "Direct USB copy failed.",
          )
      }
    }
  }

  fun deleteDirectUsbEntry(entry: Fat32FileEntry) {
    val drive = uiState.value.selectedDrive ?: return
    if (!drive.hasPermission) {
      requestUsbPermission(drive.deviceId)
      return
    }
    val usbDevice = findUsbDevice(drive.deviceId) ?: return
    val curPath = normalizeFatPath(_directUsb.value.currentPath)
    val fullPath = joinFatPath(curPath, entry.name)

    viewModelScope.launch {
      _directUsb.value = _directUsb.value.copy(busy = true, error = null)
      try {
        val updated =
          withContext(Dispatchers.IO) {
            UsbScsiBlockDevice.open(getApplication(), usbDevice).use { blockDev ->
              val vol = Fat32Volume.open(blockDev)
              vol.deleteEntry(fullPath)
              val entries = vol.listDirectory(curPath)
              val freeBytes = vol.getFreeSpaceBytes()
              val totalBytes = vol.getTotalSpaceBytes()
              _directUsb.value.copy(
                connected = true,
                deviceId = drive.deviceId,
                volumeLabel = vol.volumeLabel,
                partitionScheme = vol.partitionScheme,
                currentPath = curPath,
                entries = entries,
                freeBytes = freeBytes,
                totalBytes = totalBytes,
                busy = false,
              )
            }
          }
        _directUsb.value = updated
        _events.tryEmit("Deleted ${entry.name} from USB")
      } catch (t: Throwable) {
        _directUsb.value =
          _directUsb.value.copy(
            busy = false,
            error = t.message ?: "Could not delete ${entry.name}.",
          )
      }
    }
  }

  fun presetOplFat32() {
    _partitionTable.value = PartitionTableType.MBR
    _filesystem.value = TargetFilesystem.FAT32
    _volumeLabel.value = "PS2USB"
    _clusterSizeBytes.value = TargetFilesystem.FAT32.defaultClusterBytes
  }

  fun presetGptFat32() {
    presetOplFat32()
  }

  fun formatDriveForOpl() {
    presetOplFat32()
    openConfirmDialog()
  }

  fun toggleAdvancedOptions() {
    _showAdvancedOptions.value = !_showAdvancedOptions.value
  }

  fun selectPartitionTable(type: PartitionTableType) {
    _partitionTable.value = type
  }

  fun selectFilesystem(fs: TargetFilesystem) {
    _filesystem.value = fs
    if (_clusterSizeBytes.value !in fs.clusterOptionsBytes) {
      _clusterSizeBytes.value = fs.defaultClusterBytes
    }
  }

  fun updateVolumeLabel(raw: String) {
    _volumeLabel.value = raw.take(32)
  }

  fun selectClusterSize(bytes: Int) {
    _clusterSizeBytes.value = bytes
  }

  fun verifySafWriteAccess(treeUri: Uri) {
    val app = getApplication<Application>()
    viewModelScope.launch {
      val result = SafFileHelper.probeTreeWriteAccess(app, treeUri)
      _safCheckResult.value =
        result.fold(
          onSuccess = { msg -> true to msg },
          onFailure = { err ->
            false to (err.message ?: "Android blocked folder/file creation on this drive.")
          },
        )
    }
  }

  fun dismissSafCheckResult() {
    _safCheckResult.value = null
  }

  fun openConfirmDialog() {
    val drive = uiState.value.selectedDrive
    if (drive == null) {
      _events.tryEmit("Connect a USB OTG drive first")
      return
    }
    if (!drive.hasPermission) {
      requestUsbPermission(drive.deviceId)
      return
    }
    if (!drive.probed || drive.totalSectors <= 0L) {
      probeDrive(drive.deviceId)
      return
    }
    _confirmTypedText.value = ""
    _showConfirmDialog.value = true
  }

  fun dismissConfirmDialog() {
    _showConfirmDialog.value = false
    _confirmTypedText.value = ""
  }

  fun updateConfirmTypedText(text: String) {
    _confirmTypedText.value = text
  }

  fun executeConfirmedFormat() {
    val state = uiState.value
    if (!state.isConfirmPhraseMatched) return
    val drive = state.selectedDrive ?: return
    val app = getApplication<Application>()
    val usbDevice = findUsbDevice(drive.deviceId)
    if (usbDevice == null) {
      _showConfirmDialog.value = false
      _events.tryEmit("USB drive disconnected before formatting")
      refreshDevices()
      return
    }

    val sanitizedLabel =
      when (state.filesystem) {
        TargetFilesystem.EXFAT -> ExFatFormatter.sanitizeVolumeLabel(state.volumeLabel)
        TargetFilesystem.FAT32 -> Fat32Formatter.sanitizeVolumeLabel(state.volumeLabel)
        TargetFilesystem.NTFS -> NtfsFormatter.sanitizeVolumeLabel(state.volumeLabel)
      }

    _showConfirmDialog.value = false
    _confirmTypedText.value = ""
    _safCheckResult.value = null
    _directUsb.value = DirectUsbBrowserState()

    SplitTransferService.startFormat(
      context = app,
      config =
        ActiveFormatJobConfig(
          usbDevice = usbDevice,
          deviceTitle = drive.displayTitle,
          partitionTable = state.partitionTable,
          filesystem = state.filesystem,
          volumeLabel = sanitizedLabel,
          clusterSizeBytes = state.clusterSizeBytes,
        ),
    )
  }

  fun dismissJobState() {
    if (!uiState.value.isFormatting) {
      DriveFormatCoordinator.setState(FormatJobState.Idle)
      refreshDevices()
    }
  }

  fun safelyEjectSelectedDrive() {
    val state = uiState.value
    if (state.isFormatting) {
      _events.tryEmit("Wait for formatting to finish before ejecting.")
      return
    }
    val drive = state.selectedDrive
    if (drive == null) {
      _events.tryEmit("No USB drive selected to eject.")
      return
    }
    val app = getApplication<Application>()
    val usbManager = app.getSystemService(Context.USB_SERVICE) as? UsbManager ?: return
    val usbDevice = usbManager.deviceList.values.firstOrNull { it.deviceId == drive.deviceId }
    if (usbDevice == null) {
      _events.tryEmit("USB drive is already disconnected.")
      refreshDevices()
      return
    }
    if (!usbManager.hasPermission(usbDevice)) {
      _events.tryEmit("No USB lock held by Open2Loader. Use Android Storage to eject safely.")
      return
    }

    viewModelScope.launch {
      try {
        UsbScsiBlockDevice.open(app, usbDevice).use { blockDev ->
          blockDev.safeEject()
        }
        _directUsb.value = DirectUsbBrowserState()
        _drives.value =
          _drives.value.map { d ->
            if (d.deviceId == drive.deviceId) d.copy(probed = false) else d
          }
        _events.tryEmit("Flushed cache and safely parked ${drive.displayTitle}. Safe to unplug.")
      } catch (t: Throwable) {
        _events.tryEmit("Safe eject check complete; use Android Storage if mounted (${t.message ?: "detached"}).".trim())
      }
    }
  }

  private fun findUsbDevice(deviceId: Int): UsbDevice? {
    val app = getApplication<Application>()
    val usbManager = app.getSystemService(Context.USB_SERVICE) as? UsbManager ?: return null
    return usbManager.deviceList.values.firstOrNull { it.deviceId == deviceId }
  }

  private fun normalizeFatPath(raw: String): String {
    val parts = raw.replace('\\', '/').split('/').filter { it.isNotBlank() && it != "." && it != ".." }
    return if (parts.isEmpty()) "/" else "/" + parts.joinToString("/")
  }

  private fun joinFatPath(base: String, child: String): String {
    val normBase = normalizeFatPath(base)
    val cleanChild = child.trim().trim('/')
    return if (normBase == "/") "/$cleanChild" else "$normBase/$cleanChild"
  }

  companion object {
    const val ACTION_USB_PERMISSION = "com.example.USB_HOST_PERMISSION"
    private val FMCB_OPL_DEFAULT_FOLDERS = listOf("APPS", "BOOT", "DVD", "CD", "ART", "CFG", "THM", "VMC")
  }
}
