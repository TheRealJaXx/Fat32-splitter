package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.engine.Ps2BuildSummary
import com.example.engine.Ps2FileClassification
import com.example.engine.Ps2RootMode
import com.example.engine.Ps2SmbBuilder
import com.example.engine.Ps2SmbFolder
import com.example.engine.SafFileHelper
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
}

class Ps2ViewModel(application: Application) : AndroidViewModel(application) {

  private val _uiState = MutableStateFlow(Ps2UiState())
  val uiState: StateFlow<Ps2UiState> = _uiState.asStateFlow()

  private val _events = MutableSharedFlow<String>(extraBufferCapacity = 4)
  val events: SharedFlow<String> = _events.asSharedFlow()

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
        _uiState.update {
          it.copy(
            targetDisplayName = inspection.treeDisplayName,
            hasPs2SmbDir = inspection.hasPs2SmbFolder,
            existingUpperFolderNames = inspection.existingUpperNames,
            isInspecting = false,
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
