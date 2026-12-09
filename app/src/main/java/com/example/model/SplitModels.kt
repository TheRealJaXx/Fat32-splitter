package com.example.model

enum class AppTab {
  PS2,
  FORMAT,
  SPECS,
}

enum class ThemeMode(val label: String) {
  SYSTEM("System"),
  DARK("Obsidian Dark"),
  LIGHT("Lab Light"),
}

enum class SplitNamingFormat(
  val id: String,
  val displayName: String,
) {
  ZERO_BASED_000(
    id = "seq_000",
    displayName = "Zero-based (.000)",
  ),
  SEQUENTIAL_001(
    id = "seq_001",
    displayName = "Standard (.001)",
  );

  companion object {
    fun fromId(id: String?): SplitNamingFormat =
      entries.firstOrNull { it.id == id } ?: ZERO_BASED_000
  }
}

enum class ChunkSizePreset(
  val id: String,
  val label: String,
  val sizeBytes: Long,
) {
  ONE_GIB(
    id = "1_gib",
    label = "1 GiB (OPL ul.*)",
    sizeBytes = 1_073_741_824L,
  ),
  FAT32_EXACT(
    id = "fat32_max",
    label = "4 GiB - 1 B (FAT32 Max)",
    sizeBytes = 4_294_967_295L,
  );

  companion object {
    const val FAT32_MAX_BYTES: Long = 4_294_967_295L
  }
}

sealed interface TransferProgressState {
  data object Idle : TransferProgressState

  data class Running(
    val isJoinMode: Boolean,
    val currentFileName: String,
    val currentPartLabel: String,
    val fileIndex: Int,
    val totalFiles: Int,
    val bytesProcessed: Long,
    val totalBytes: Long,
    val speedBytesPerSec: Long,
    val elapsedMillis: Long,
  ) : TransferProgressState {
    val overallProgress: Float
      get() =
        if (totalBytes <= 0L) 0f
        else (bytesProcessed.toDouble() / totalBytes.toDouble()).toFloat().coerceIn(0f, 1f)
  }

  data class Completed(
    val isJoinMode: Boolean,
    val filesProcessed: Int,
    val filesSkipped: Int,
    val partsCreated: Int,
    val totalBytesProcessed: Long,
    val elapsedMillis: Long,
    val verifiedChecksums: Boolean,
  ) : TransferProgressState

  data class Cancelled(
    val isJoinMode: Boolean,
    val filesCompletedBeforeCancel: Int,
  ) : TransferProgressState

  data class Failed(
    val isJoinMode: Boolean,
    val message: String,
  ) : TransferProgressState
}

data class UserSettings(
  val verifyChecksums: Boolean = true,
  val overwriteExisting: Boolean = true,
  val autoDownloadArtwork: Boolean = true,
  val themeMode: ThemeMode = ThemeMode.DARK,
  val acceptedUserAgreement: Boolean = false,
  val ftpHost: String = "192.168.1.1",
  val ftpPort: Int = 21,
  val ftpUsername: String = "",
  val ftpRemotePath: String = "/",
  val ftpAnonymous: Boolean = false,
)
