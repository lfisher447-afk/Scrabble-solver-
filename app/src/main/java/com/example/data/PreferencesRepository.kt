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

class PreferencesRepository(private val context: Context) {
    private object Keys {
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val DEFAULT_MODE = stringPreferencesKey("default_game_mode")
        val SHOW_COORDINATES = booleanPreferencesKey("show_coordinates")
    }

    val isDarkTheme: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.DARK_THEME] ?: true
    }

    val defaultGameMode: Flow<GameMode> = context.dataStore.data.map { prefs ->
        val raw = prefs[Keys.DEFAULT_MODE] ?: GameMode.SCRABBLE_US.name
        runCatching { GameMode.valueOf(raw) }.getOrDefault(GameMode.SCRABBLE_US)
    }

    val showCoordinates: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.SHOW_COORDINATES] ?: true
    }

    suspend fun setDarkTheme(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DARK_THEME] = enabled }
    }

    suspend fun setDefaultGameMode(mode: GameMode) {
        context.dataStore.edit { it[Keys.DEFAULT_MODE] = mode.name }
    }

    suspend fun setShowCoordinates(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SHOW_COORDINATES] = enabled }
    }
}
