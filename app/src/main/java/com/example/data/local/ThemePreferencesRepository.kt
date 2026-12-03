package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "streamtube_prefs")

class ThemePreferencesRepository(private val context: Context) {
  private val themeModeKey = stringPreferencesKey("theme_mode") // "system", "dark", "light"
  private val autoplayKey = booleanPreferencesKey("autoplay_enabled")
  private val incognitoKey = booleanPreferencesKey("incognito_enabled")
  private val backgroundPlayKey = booleanPreferencesKey("background_play_enabled")

  val themeOverride: Flow<Boolean?> =
    context.settingsDataStore.data.map { prefs ->
      when (prefs[themeModeKey]) {
        "dark" -> true
        "light" -> false
        else -> null
      }
    }

  val autoplayEnabled: Flow<Boolean> =
    context.settingsDataStore.data.map { prefs -> prefs[autoplayKey] ?: true }

  val incognitoEnabled: Flow<Boolean> =
    context.settingsDataStore.data.map { prefs -> prefs[incognitoKey] ?: false }

  val backgroundPlayEnabled: Flow<Boolean> =
    context.settingsDataStore.data.map { prefs -> prefs[backgroundPlayKey] ?: true }

  suspend fun setThemeMode(darkOverride: Boolean?) {
    context.settingsDataStore.edit { prefs ->
      prefs[themeModeKey] =
        when (darkOverride) {
          true -> "dark"
          false -> "light"
          null -> "system"
        }
    }
  }

  suspend fun setAutoplay(enabled: Boolean) {
    context.settingsDataStore.edit { prefs -> prefs[autoplayKey] = enabled }
  }

  suspend fun setIncognito(enabled: Boolean) {
    context.settingsDataStore.edit { prefs -> prefs[incognitoKey] = enabled }
  }

  suspend fun setBackgroundPlay(enabled: Boolean) {
    context.settingsDataStore.edit { prefs -> prefs[backgroundPlayKey] = enabled }
  }
}
