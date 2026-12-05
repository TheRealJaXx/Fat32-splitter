package com.example.format

import android.hardware.usb.UsbDevice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ActiveFormatJobConfig(
  val usbDevice: UsbDevice,
  val deviceTitle: String,
  val partitionTable: PartitionTableType,
  val filesystem: TargetFilesystem,
  val volumeLabel: String,
  val clusterSizeBytes: Int,
)

object DriveFormatCoordinator {

  private val _formatState = MutableStateFlow<FormatJobState>(FormatJobState.Idle)
  val formatState: StateFlow<FormatJobState> = _formatState.asStateFlow()

  @Volatile var pendingFormatJob: ActiveFormatJobConfig? = null

  fun setState(state: FormatJobState) {
    _formatState.value = state
  }

  /**
   * Executes MBR or GPT partitioning + exFAT/FAT32/NTFS quick format on any BlockDevice.
   * Extracted for full reuse across real USB OTG hardware and JVM unit tests.
   */
  suspend fun formatBlockDevice(
    device: BlockDevice,
    deviceTitle: String,
    partitionTable: PartitionTableType = PartitionTableType.MBR,
    filesystem: TargetFilesystem,
    volumeLabel: String,
    clusterSizeBytes: Int,
    onProgress: suspend (stage: String, progress: Float) -> Unit,
  ): FormatJobState.Completed {
    val startMs = System.nanoTime() / 1_000_000L

    val finalLabel =
      when (filesystem) {
        TargetFilesystem.EXFAT -> ExFatFormatter.sanitizeVolumeLabel(volumeLabel)
        TargetFilesystem.FAT32 -> Fat32Formatter.sanitizeVolumeLabel(volumeLabel)
        TargetFilesystem.NTFS -> NtfsFormatter.sanitizeVolumeLabel(volumeLabel)
      }

    val layout =
      when (partitionTable) {
        PartitionTableType.MBR ->
          MbrWriter.computeLayout(
            totalSectors = device.totalSectors,
            sectorSizeBytes = device.sectorSizeBytes,
            filesystem = filesystem,
          )
        PartitionTableType.GPT ->
          GptWriter.computeLayout(
            totalSectors = device.totalSectors,
            sectorSizeBytes = device.sectorSizeBytes,
            filesystem = filesystem,
          )
      }

    when (partitionTable) {
      PartitionTableType.MBR ->
        MbrWriter.writeCleanMbr(device, layout) { stage, pct ->
          onProgress(stage, pct)
        }
      PartitionTableType.GPT ->
        GptWriter.writeCleanGpt(device, layout, finalLabel) { stage, pct ->
          onProgress(stage, pct)
        }
    }

    when (filesystem) {
      TargetFilesystem.EXFAT ->
        ExFatFormatter.format(
          device = device,
          layout = layout,
          volumeLabel = finalLabel,
          requestedClusterBytes = clusterSizeBytes,
          onProgress = onProgress,
        )
      TargetFilesystem.FAT32 ->
        Fat32Formatter.format(
          device = device,
          layout = layout,
          volumeLabel = finalLabel,
          requestedClusterBytes = clusterSizeBytes,
          onProgress = onProgress,
        )
      TargetFilesystem.NTFS ->
        NtfsFormatter.format(
          device = device,
          layout = layout,
          volumeLabel = finalLabel,
          requestedClusterBytes = clusterSizeBytes,
          onProgress = onProgress,
        )
    }

    onProgress("Verifying ${partitionTable.shortLabel} & boot sector...", 0.99f)
    val verifySec0 = device.readSectors(0L, 1)
    val verifySec1 = if (device.totalSectors > 1L) device.readSectors(1L, 1) else null
    val expectedScheme =
      when (partitionTable) {
        PartitionTableType.MBR -> PartitionScheme.MBR
        PartitionTableType.GPT -> PartitionScheme.GPT
      }
    check(MbrWriter.inspectPartitionScheme(verifySec0, verifySec1) == expectedScheme) {
      "Post-format verification failed: ${partitionTable.shortLabel} signature not persisted on drive"
    }

    val verifyVbr = device.readSectors(layout.partitionStartLba, 1)
    val expectedOem =
      when (filesystem) {
        TargetFilesystem.EXFAT -> "EXFAT   "
        TargetFilesystem.FAT32 -> "MSDOS5.0"
        TargetFilesystem.NTFS -> "NTFS    "
      }
    val actualOem = String(verifyVbr, 3, 8, Charsets.US_ASCII)
    check(actualOem == expectedOem) {
      "Post-format verification failed: Expected $expectedOem boot record, found '$actualOem'"
    }

    val elapsed = ((System.nanoTime() / 1_000_000L) - startMs).coerceAtLeast(1L)
    return FormatJobState.Completed(
      deviceTitle = deviceTitle,
      partitionTable = partitionTable,
      filesystem = filesystem,
      volumeLabel = finalLabel,
      partitionStartLba = layout.partitionStartLba,
      partitionSectors = layout.partitionSectors,
      sectorSizeBytes = device.sectorSizeBytes,
      clusterSizeBytes = clusterSizeBytes,
      elapsedMillis = elapsed,
    )
  }
}
