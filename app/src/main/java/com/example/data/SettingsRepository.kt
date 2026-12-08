package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.ThemeMode
import com.example.model.UserSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "ps2_assist_settings")

class SettingsRepository(private val context: Context) {

  private object Keys {
    val VERIFY_CHECKSUMS = booleanPreferencesKey("verify_checksums")
    val OVERWRITE_EXISTING = booleanPreferencesKey("overwrite_existing")
    val AUTO_DOWNLOAD_ARTWORK = booleanPreferencesKey("auto_download_artwork")
    val THEME_MODE = stringPreferencesKey("theme_mode")
    val ACCEPTED_USER_AGREEMENT = booleanPreferencesKey("accepted_user_agreement")
  }

  val settingsFlow: Flow<UserSettings> =
    context.settingsDataStore.data.map { prefs ->
      UserSettings(
        verifyChecksums = prefs[Keys.VERIFY_CHECKSUMS] ?: true,
        overwriteExisting = prefs[Keys.OVERWRITE_EXISTING] ?: true,
        autoDownloadArtwork = prefs[Keys.AUTO_DOWNLOAD_ARTWORK] ?: true,
        themeMode =
          runCatching { ThemeMode.valueOf(prefs[Keys.THEME_MODE] ?: ThemeMode.DARK.name) }
            .getOrDefault(ThemeMode.DARK),
        acceptedUserAgreement = prefs[Keys.ACCEPTED_USER_AGREEMENT] ?: false,
      )
    }

  suspend fun updateVerifyChecksums(enabled: Boolean) {
    context.settingsDataStore.edit { it[Keys.VERIFY_CHECKSUMS] = enabled }
  }

  suspend fun updateOverwriteExisting(enabled: Boolean) {
    context.settingsDataStore.edit { it[Keys.OVERWRITE_EXISTING] = enabled }
  }

  suspend fun updateAutoDownloadArtwork(enabled: Boolean) {
    context.settingsDataStore.edit { it[Keys.AUTO_DOWNLOAD_ARTWORK] = enabled }
  }

  suspend fun updateThemeMode(mode: ThemeMode) {
    context.settingsDataStore.edit { it[Keys.THEME_MODE] = mode.name }
  }

  suspend fun updateAcceptedUserAgreement(accepted: Boolean) {
    context.settingsDataStore.edit { it[Keys.ACCEPTED_USER_AGREEMENT] = accepted }
  }
}
