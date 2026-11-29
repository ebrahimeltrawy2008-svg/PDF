package com.studynotes.app.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.studynotes.app.data.model.ToolbarEdge
import com.studynotes.app.data.model.ViewMode
import com.studynotes.app.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.settingsDataStore by preferencesDataStore(name = "settings")

class SettingsRepository(context: Context) {
    private val store = context.applicationContext.settingsDataStore

    private object Keys {
        val THEME = stringPreferencesKey("theme_mode")
        val VIEW = stringPreferencesKey("view_mode")
        val TOOLBAR_EDGE = stringPreferencesKey("toolbar_edge")
    }

    private val data = store.data.catch { e ->
        if (e is IOException) emit(emptyPreferences()) else throw e
    }

    val themeMode: Flow<ThemeMode> = data.map { prefs ->
        prefs[Keys.THEME]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.SYSTEM
    }.distinctUntilChanged()

    val viewMode: Flow<ViewMode> = data.map { prefs ->
        prefs[Keys.VIEW]?.let { runCatching { ViewMode.valueOf(it) }.getOrNull() } ?: ViewMode.GRID
    }.distinctUntilChanged()

    val toolbarEdge: Flow<ToolbarEdge> = data.map { prefs ->
        prefs[Keys.TOOLBAR_EDGE]?.let { runCatching { ToolbarEdge.valueOf(it) }.getOrNull() } ?: ToolbarEdge.TOP
    }.distinctUntilChanged()

    suspend fun setToolbarEdge(edge: ToolbarEdge) {
        store.edit { it[Keys.TOOLBAR_EDGE] = edge.name }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        store.edit { it[Keys.THEME] = mode.name }
    }

    suspend fun setViewMode(mode: ViewMode) {
        store.edit { it[Keys.VIEW] = mode.name }
    }
}
