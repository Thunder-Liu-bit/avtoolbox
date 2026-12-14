package com.avtoolbox.app.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "settings")

/**
 * 主题色等轻量设置。
 * 首版支持：暗色模式开关 + 主题色（以 ARGB 整数保存，默认红色）。
 */
class SettingsRepository(private val context: Context) {

    private val KEY_DARK = booleanPreferencesKey("dark_mode")
    private val KEY_THEME_COLOR = intPreferencesKey("theme_color")
    private val KEY_USE_SYSTEM_THEME = booleanPreferencesKey("use_system_theme")

    val darkMode: Flow<Boolean> = context.dataStore.data.map { it[KEY_DARK] ?: false }
    val useSystemTheme: Flow<Boolean> = context.dataStore.data.map { it[KEY_USE_SYSTEM_THEME] ?: true }
    val themeColor: Flow<Int> = context.dataStore.data.map { it[KEY_THEME_COLOR] ?: 0xFFE53935.toInt() }

    suspend fun setDarkMode(enabled: Boolean) {
        context.dataStore.edit { it[KEY_DARK] = enabled }
    }

    suspend fun setUseSystemTheme(enabled: Boolean) {
        context.dataStore.edit { it[KEY_USE_SYSTEM_THEME] = enabled }
    }

    suspend fun setThemeColor(argb: Int) {
        context.dataStore.edit { it[KEY_THEME_COLOR] = argb }
    }
}
