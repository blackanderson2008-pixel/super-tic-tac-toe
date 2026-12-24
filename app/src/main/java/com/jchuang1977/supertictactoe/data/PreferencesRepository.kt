package com.jchuang1977.supertictactoe.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.jchuang1977.supertictactoe.data.model.AppPreferences
import com.jchuang1977.supertictactoe.ui.theme.ThemeMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException
import java.util.UUID

interface PreferencesRepository {
    val preferences: Flow<AppPreferences>
    suspend fun setThemeMode(mode: ThemeMode)
    suspend fun setHapticsEnabled(enabled: Boolean)
    suspend fun setNickname(nickname: String)
    suspend fun getOrCreateClientId(): String
}

class DataStorePreferencesRepository(
    private val dataStore: DataStore<Preferences>,
) : PreferencesRepository {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val HAPTICS_ENABLED = booleanPreferencesKey("haptics_enabled")
        val NICKNAME = stringPreferencesKey("player_nickname")
        val CLIENT_ID = stringPreferencesKey("online_client_id")
    }

    override val preferences: Flow<AppPreferences> = dataStore.data
        .catch { exception ->
            if (exception is CancellationException) throw exception
            if (exception is IOException) {
                emit(androidx.datastore.preferences.core.emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            val themeName = prefs[Keys.THEME_MODE]
            val themeMode = ThemeMode.entries.firstOrNull { it.name == themeName } ?: ThemeMode.SYSTEM
            val haptics = prefs[Keys.HAPTICS_ENABLED] ?: true
            val nickname = prefs[Keys.NICKNAME] ?: ""
            val clientId = prefs[Keys.CLIENT_ID] ?: ""
            AppPreferences(
                themeMode = themeMode,
                hapticsEnabled = haptics,
                nickname = nickname,
                clientId = clientId,
            )
        }

    override suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = mode.name
        }
    }

    override suspend fun setHapticsEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.HAPTICS_ENABLED] = enabled
        }
    }

    override suspend fun setNickname(nickname: String) {
        val sanitized = nickname.trim().take(20)
        dataStore.edit { prefs ->
            prefs[Keys.NICKNAME] = sanitized
        }
    }

    override suspend fun getOrCreateClientId(): String {
        val existing = dataStore.data.first()[Keys.CLIENT_ID]
        if (!existing.isNullOrBlank()) return existing
        val generated = "sttt_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        dataStore.edit { prefs ->
            if (prefs[Keys.CLIENT_ID].isNullOrBlank()) {
                prefs[Keys.CLIENT_ID] = generated
            }
        }
        return dataStore.data.first()[Keys.CLIENT_ID] ?: generated
    }
}
