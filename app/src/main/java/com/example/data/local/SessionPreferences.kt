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

enum class AppThemeMode(val storageKey: String, val label: String) {
    SYSTEM("system", "Ikuti HP"),
    LIGHT("light", "Terang"),
    DARK("dark", "Gelap");

    companion object {
        fun fromStorageKey(raw: String?): AppThemeMode =
            entries.firstOrNull { it.storageKey.equals(raw, ignoreCase = true) } ?: SYSTEM
    }
}

private val Context.apotekDataStore: DataStore<Preferences> by preferencesDataStore(name = "apotekku_warehouse_prefs")

class SessionPreferences(private val context: Context) {

    companion object {
        private val KEY_AUTO_LOW_STOCK_NOTIF = booleanPreferencesKey("auto_low_stock_notif")
        private val KEY_THEME_MODE = stringPreferencesKey("app_theme_mode")
    }

    val autoLowStockNotification: Flow<Boolean> = context.apotekDataStore.data.map { prefs ->
        prefs[KEY_AUTO_LOW_STOCK_NOTIF] ?: true
    }

    val themeMode: Flow<AppThemeMode> = context.apotekDataStore.data.map { prefs ->
        AppThemeMode.fromStorageKey(prefs[KEY_THEME_MODE])
    }

    suspend fun setAutoLowStockNotification(enabled: Boolean) {
        context.apotekDataStore.edit { prefs ->
            prefs[KEY_AUTO_LOW_STOCK_NOTIF] = enabled
        }
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.apotekDataStore.edit { prefs ->
            prefs[KEY_THEME_MODE] = mode.storageKey
        }
    }
}
