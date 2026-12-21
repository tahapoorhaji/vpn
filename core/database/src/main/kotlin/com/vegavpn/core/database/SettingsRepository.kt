package com.vegavpn.core.database

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.vegavpn.core.model.UserSettings
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

private val Context.vegaSettingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "vega_settings")

/**
 * Non-blocking Jetpack DataStore repository for type-safe UserSettings.
 * Zero main-thread SharedPreferences I/O.
 */
@Singleton
class SettingsRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val settingsKey = stringPreferencesKey("user_settings_v1")

    val settingsFlow: Flow<UserSettings> = context.vegaSettingsDataStore.data
        .map { prefs ->
            prefs[settingsKey]?.let { raw ->
                runCatching { json.decodeFromString<UserSettings>(raw) }.getOrNull()
            } ?: UserSettings()
        }
        .catch { emit(UserSettings()) }

    suspend fun current(): UserSettings = settingsFlow.first()

    suspend fun update(transform: (UserSettings) -> UserSettings) {
        context.vegaSettingsDataStore.edit { prefs ->
            val current = prefs[settingsKey]?.let { raw ->
                runCatching { json.decodeFromString<UserSettings>(raw) }.getOrNull()
            } ?: UserSettings()
            prefs[settingsKey] = json.encodeToString(transform(current))
        }
    }
}
