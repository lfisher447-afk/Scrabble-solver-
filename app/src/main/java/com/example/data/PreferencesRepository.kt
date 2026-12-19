package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "tilefinder_prefs")

enum class AppThemeMode(val label: String) {
    SYSTEM("System"),
    DARK("Dark"),
    LIGHT("Light")
}

enum class AppAccentPalette(val label: String, val seedHex: Long) {
    TOURNAMENT_GOLD("Gold", 0xFFE8B84B),
    EMERALD_FELT("Emerald", 0xFF38B27A),
    COBALT_BOARD("Cobalt", 0xFF5398E6),
    CRIMSON_CLAY("Crimson", 0xFFE06454),
    ROYAL_PLUM("Plum", 0xFFAE82E6)
}

class PreferencesRepository(private val context: Context) {
    private object Keys {
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ACCENT_PALETTE = stringPreferencesKey("accent_palette")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val EXPRESSIVE_MOTION = booleanPreferencesKey("expressive_motion")
        val DEFAULT_MODE = stringPreferencesKey("default_game_mode")
        val SHOW_COORDINATES = booleanPreferencesKey("show_coordinates")
    }

    val themeMode: Flow<AppThemeMode> = context.dataStore.data.map { prefs ->
        val saved = prefs[Keys.THEME_MODE]
        if (saved != null) {
            runCatching { AppThemeMode.valueOf(saved) }.getOrDefault(AppThemeMode.DARK)
        } else {
            val legacyDark = prefs[Keys.DARK_THEME] ?: true
            if (legacyDark) AppThemeMode.DARK else AppThemeMode.LIGHT
        }
    }

    val accentPalette: Flow<AppAccentPalette> = context.dataStore.data.map { prefs ->
        val raw = prefs[Keys.ACCENT_PALETTE] ?: AppAccentPalette.TOURNAMENT_GOLD.name
        runCatching { AppAccentPalette.valueOf(raw) }.getOrDefault(AppAccentPalette.TOURNAMENT_GOLD)
    }

    val useDynamicColor: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.DYNAMIC_COLOR] ?: false
    }

    val useExpressiveMotion: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.EXPRESSIVE_MOTION] ?: true
    }

    val defaultGameMode: Flow<GameMode> = context.dataStore.data.map { prefs ->
        val raw = prefs[Keys.DEFAULT_MODE] ?: GameMode.SCRABBLE_US.name
        runCatching { GameMode.valueOf(raw) }.getOrDefault(GameMode.SCRABBLE_US)
    }

    val showCoordinates: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.SHOW_COORDINATES] ?: true
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.dataStore.edit {
            it[Keys.THEME_MODE] = mode.name
            it[Keys.DARK_THEME] = mode != AppThemeMode.LIGHT
        }
    }

    suspend fun setAccentPalette(palette: AppAccentPalette) {
        context.dataStore.edit { it[Keys.ACCENT_PALETTE] = palette.name }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }
    }

    suspend fun setExpressiveMotion(enabled: Boolean) {
        context.dataStore.edit { it[Keys.EXPRESSIVE_MOTION] = enabled }
    }

    suspend fun setDefaultGameMode(mode: GameMode) {
        context.dataStore.edit { it[Keys.DEFAULT_MODE] = mode.name }
    }

    suspend fun setShowCoordinates(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SHOW_COORDINATES] = enabled }
    }
}
