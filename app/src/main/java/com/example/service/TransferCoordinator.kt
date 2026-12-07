package com.example.service

import android.net.Uri
import com.example.engine.Ps2RootMode
import com.example.model.TransferProgressState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ActivePs2GameJobConfig(
  val sourceUri: Uri,
  val sourceName: String,
  val sourceSizeBytes: Long,
  val outputTreeUri: Uri,
  val rootMode: Ps2RootMode,
  val splitAsUlCfg: Boolean,
  val gameTitle: String,
  val gameId: String,
  val mediaTypeByte: Int,
  val verifyChecksums: Boolean,
  val overwriteExisting: Boolean,
)

/**
 * In-process reactive bridge between SplitTransferService and ViewModels.
 */
object TransferCoordinator {

  private val _ps2ProgressState = MutableStateFlow<TransferProgressState>(TransferProgressState.Idle)
  val ps2ProgressState: StateFlow<TransferProgressState> = _ps2ProgressState.asStateFlow()

  @Volatile var pendingPs2Job: ActivePs2GameJobConfig? = null
  @Volatile var cancelRequested: Boolean = false

  fun setPs2Progress(state: TransferProgressState) {
    _ps2ProgressState.value = state
  }

  fun requestCancel() {
    cancelRequested = true
  }
}
