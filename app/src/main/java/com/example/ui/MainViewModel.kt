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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class MainUiState(
  val activeTab: AppTab = AppTab.PS2,
  val settings: UserSettings = UserSettings(),
  val settingsLoaded: Boolean = false,
  val splashDismissed: Boolean = false,
  val showTutorial: Boolean = false,
  val showAgreementViewer: Boolean = false,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

  private val settingsRepo = SettingsRepository(application)
  private val _activeTab = MutableStateFlow(AppTab.PS2)
  private val _splashDismissed = MutableStateFlow(false)
  private val _showTutorial = MutableStateFlow(false)
  private val _showAgreementViewer = MutableStateFlow(false)

  val uiState: StateFlow<MainUiState> =
    combine(
      _activeTab,
      settingsRepo.settingsFlow.map<UserSettings, UserSettings?> { it },
      _splashDismissed,
      _showTutorial,
      _showAgreementViewer,
    ) { tab, loadedSettings, splashDismissed, showTutorial, showAgreementViewer ->
      MainUiState(
        activeTab = tab,
        settings = loadedSettings ?: UserSettings(),
        settingsLoaded = loadedSettings != null,
        splashDismissed = splashDismissed,
        showTutorial = showTutorial,
        showAgreementViewer = showAgreementViewer,
      )
    }.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5_000),
      initialValue = MainUiState(),
    )

  fun selectTab(tab: AppTab) {
    _activeTab.value = tab
  }

  fun dismissSplash() {
    _splashDismissed.value = true
  }

  fun acceptUserAgreement() {
    viewModelScope.launch {
      settingsRepo.updateAcceptedUserAgreement(true)
    }
  }

  fun openTutorial() {
    _showTutorial.value = true
  }

  fun closeTutorial() {
    _showTutorial.value = false
  }

  fun openAgreementViewer() {
    _showAgreementViewer.value = true
  }

  fun closeAgreementViewer() {
    _showAgreementViewer.value = false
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
