package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.SettingsRepository
import com.example.model.AppTab
import com.example.model.ThemeMode
import com.example.model.UserSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class MainUiState(
  val activeTab: AppTab = AppTab.PS2,
  val settings: UserSettings = UserSettings(),
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

  private val settingsRepo = SettingsRepository(application)
  private val _activeTab = MutableStateFlow(AppTab.PS2)

  val uiState: StateFlow<MainUiState> =
    combine(_activeTab, settingsRepo.settingsFlow) { tab, settings ->
      MainUiState(
        activeTab = tab,
        settings = settings,
      )
    }.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5_000),
      initialValue = MainUiState(),
    )

  fun selectTab(tab: AppTab) {
    _activeTab.value = tab
  }

  fun toggleVerifyChecksums(enabled: Boolean) {
    viewModelScope.launch { settingsRepo.updateVerifyChecksums(enabled) }
  }

  fun toggleOverwriteExisting(enabled: Boolean) {
    viewModelScope.launch { settingsRepo.updateOverwriteExisting(enabled) }
  }

  fun toggleAutoDownloadArtwork(enabled: Boolean) {
    viewModelScope.launch { settingsRepo.updateAutoDownloadArtwork(enabled) }
  }

  fun selectThemeMode(mode: ThemeMode) {
    viewModelScope.launch { settingsRepo.updateThemeMode(mode) }
  }
}
