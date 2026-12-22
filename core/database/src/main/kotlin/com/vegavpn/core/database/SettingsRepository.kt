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
 * Tri-state onboarding gate preventing any cold-start flash of OnboardingScreen
 * once the user has accepted terms.
 */
sealed interface OnboardingGateState {
    data object Loading : OnboardingGateState
    data object Required : OnboardingGateState
    data object Completed : OnboardingGateState
}

/**
 * Non-blocking Jetpack DataStore repository for type-safe UserSettings,
 * with a tiny synchronous SharedPreferences mirror strictly for the `onboardingAccepted`
 * boolean so `SplashScreen.setKeepOnScreenCondition` resolves in <2ms on cold start.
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
    private val gatePrefs by lazy {
        context.getSharedPreferences(GATE_PREFS_NAME, Context.MODE_PRIVATE)
    }

    val settingsFlow: Flow<UserSettings> = context.vegaSettingsDataStore.data
        .map { prefs ->
            prefs[settingsKey]?.let { raw ->
                runCatching { json.decodeFromString<UserSettings>(raw) }.getOrNull()
            } ?: UserSettings()
        }
        .catch { emit(UserSettings()) }

    fun readOnboardingAcceptedFast(): Boolean =
        runCatching { gatePrefs.getBoolean(KEY_ONBOARDING_ACCEPTED, false) }.getOrDefault(false)

    fun markOnboardingAcceptedFast() {
        runCatching {
            gatePrefs.edit().putBoolean(KEY_ONBOARDING_ACCEPTED, true).commit()
        }
    }

    suspend fun current(): UserSettings = settingsFlow.first()

    suspend fun update(transform: (UserSettings) -> UserSettings) {
        var nextOnboarding = false
        context.vegaSettingsDataStore.edit { prefs ->
            val current = prefs[settingsKey]?.let { raw ->
                runCatching { json.decodeFromString<UserSettings>(raw) }.getOrNull()
            } ?: UserSettings()
            val updated = transform(current)
            nextOnboarding = updated.onboardingCompleted
            prefs[settingsKey] = json.encodeToString(updated)
        }
        if (nextOnboarding) {
            markOnboardingAcceptedFast()
        }
    }

    companion object {
        private const val GATE_PREFS_NAME = "vega_onboarding_gate"
        private const val KEY_ONBOARDING_ACCEPTED = "onboarding_accepted"
    }
}
