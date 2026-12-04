package com.example.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "field_fleet_settings"
)

enum class ThemePreference(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark")
}

data class AppSettings(
    val geminiApiKey: String = "",
    val geminiModelName: String = DEFAULT_GEMINI_MODEL,
    val tomTomApiKey: String = "",
    val trafficBufferPaddingMinutes: Int = DEFAULT_TRAFFIC_PADDING_MINUTES,
    val defaultTravelMinutes: Int = DEFAULT_TRAVEL_MINUTES,
    val defaultReminderOffsets: String = DEFAULT_REMINDER_OFFSETS,
    val themePreference: ThemePreference = ThemePreference.SYSTEM,
    val hasSeededSamples: Boolean = false
) {
    companion object {
        const val DEFAULT_GEMINI_MODEL = "gemini-2.5-flash"
        const val DEFAULT_TRAVEL_MINUTES = 45
        const val DEFAULT_TRAFFIC_PADDING_MINUTES = 10
        const val DEFAULT_REMINDER_OFFSETS = "60,30"
    }
}

class SettingsRepository(private val context: Context) {

    private object Keys {
        val GEMINI_API_KEY = stringPreferencesKey("gemini_api_key")
        val GEMINI_MODEL_NAME = stringPreferencesKey("gemini_model_name")
        val TOMTOM_API_KEY = stringPreferencesKey("tomtom_api_key")
        val TRAFFIC_BUFFER_PADDING = intPreferencesKey("traffic_buffer_padding_minutes")
        val DEFAULT_TRAVEL_MINUTES = intPreferencesKey("default_travel_minutes")
        val DEFAULT_REMINDER_OFFSETS = stringPreferencesKey("default_reminder_offsets")
        val THEME_PREFERENCE = stringPreferencesKey("theme_preference")
        val HAS_SEEDED_SAMPLES = booleanPreferencesKey("has_seeded_samples")
    }

    val settingsFlow: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        AppSettings(
            geminiApiKey = prefs[Keys.GEMINI_API_KEY].orEmpty(),
            geminiModelName = prefs[Keys.GEMINI_MODEL_NAME]
                ?.takeIf { it.isNotBlank() }
                ?: AppSettings.DEFAULT_GEMINI_MODEL,
            tomTomApiKey = prefs[Keys.TOMTOM_API_KEY].orEmpty(),
            trafficBufferPaddingMinutes = (prefs[Keys.TRAFFIC_BUFFER_PADDING]
                ?: AppSettings.DEFAULT_TRAFFIC_PADDING_MINUTES).coerceIn(0, 120),
            defaultTravelMinutes = (prefs[Keys.DEFAULT_TRAVEL_MINUTES]
                ?: AppSettings.DEFAULT_TRAVEL_MINUTES).coerceIn(0, 600),
            defaultReminderOffsets = prefs[Keys.DEFAULT_REMINDER_OFFSETS]
                ?.takeIf { it.isNotBlank() }
                ?: AppSettings.DEFAULT_REMINDER_OFFSETS,
            themePreference = prefs[Keys.THEME_PREFERENCE]
                ?.let { runCatching { ThemePreference.valueOf(it) }.getOrNull() }
                ?: ThemePreference.SYSTEM,
            hasSeededSamples = prefs[Keys.HAS_SEEDED_SAMPLES] ?: false
        )
    }

    suspend fun getSettingsOnce(): AppSettings = settingsFlow.first()

    suspend fun setGeminiApiKey(apiKey: String) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.GEMINI_API_KEY] = apiKey.trim()
        }
    }

    suspend fun setGeminiModelName(modelName: String) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.GEMINI_MODEL_NAME] = modelName.trim().ifBlank { AppSettings.DEFAULT_GEMINI_MODEL }
        }
    }

    suspend fun setTomTomApiKey(apiKey: String) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.TOMTOM_API_KEY] = apiKey.trim()
        }
    }

    suspend fun setTrafficBufferPaddingMinutes(minutes: Int) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.TRAFFIC_BUFFER_PADDING] = minutes.coerceIn(0, 120)
        }
    }

    suspend fun setDefaultTravelMinutes(minutes: Int) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.DEFAULT_TRAVEL_MINUTES] = minutes.coerceIn(0, 600)
        }
    }

    suspend fun setDefaultReminderOffsets(offsets: String) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.DEFAULT_REMINDER_OFFSETS] = offsets.trim().ifBlank { AppSettings.DEFAULT_REMINDER_OFFSETS }
        }
    }

    suspend fun setThemePreference(theme: ThemePreference) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.THEME_PREFERENCE] = theme.name
        }
    }

    suspend fun markSamplesSeeded() {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.HAS_SEEDED_SAMPLES] = true
        }
    }
}
