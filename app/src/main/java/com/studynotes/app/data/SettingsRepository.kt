package com.studynotes.app.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.studynotes.app.data.model.QuickSlot
import com.studynotes.app.data.model.ToolbarEdge
import com.studynotes.app.data.model.defaultQuickSlots
import com.studynotes.app.data.model.defaultPalettes
import com.studynotes.app.data.model.MAX_QUICK_SLOTS
import com.studynotes.app.data.model.defaultSizePresets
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
        val QUICK_SLOTS = stringPreferencesKey("quick_slots")
        val QUICK_X = floatPreferencesKey("quick_x")
        val QUICK_Y = floatPreferencesKey("quick_y")
        val QUICK_VISIBLE = booleanPreferencesKey("quick_visible")
        val SHOW_TABS = booleanPreferencesKey("show_file_tabs")
        val SIZE_PRESETS = stringPreferencesKey("size_presets")
        val PALETTE_OVERRIDES = stringPreferencesKey("palette_overrides")
        val RECENT_COLORS = stringPreferencesKey("recent_colors")
        val OPEN_TABS = stringPreferencesKey("open_tabs")
        val ALLOW_ZOOM_OUT = booleanPreferencesKey("allow_zoom_out")
        val COPY_FILES = booleanPreferencesKey("copy_files_on_import")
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

    private val gson = Gson()

    val quickSlots: Flow<List<QuickSlot>> = data.map { prefs ->
        val parsed = prefs[Keys.QUICK_SLOTS]?.let { json ->
            runCatching { gson.fromJson(json, Array<QuickSlot>::class.java)?.toList() }.getOrNull()
        }
        if (parsed != null && parsed.size in 1..MAX_QUICK_SLOTS) parsed else defaultQuickSlots()
    }.distinctUntilChanged()

    /** Position of the quick-tools bar as fractions (0..1) of the free screen area. */
    val quickBarPosition: Flow<Pair<Float, Float>> = data.map { prefs ->
        (prefs[Keys.QUICK_X] ?: 0.98f) to (prefs[Keys.QUICK_Y] ?: 0.35f)
    }.distinctUntilChanged()

    val quickBarVisible: Flow<Boolean> = data.map { prefs -> prefs[Keys.QUICK_VISIBLE] ?: true }.distinctUntilChanged()

    /** When true the page may be zoomed out below fit-width. Off keeps the page locked to fit-width. */
    val allowZoomOut: Flow<Boolean> = data.map { prefs -> prefs[Keys.ALLOW_ZOOM_OUT] ?: false }.distinctUntilChanged()

    /**
     * How a PDF brought into the library is stored. True (the default): the app keeps a full copy
     * in its own storage, so the file keeps working when the original is moved or deleted.
     * False: the app only remembers where the original file is, using less storage.
     */
    val copyFilesOnImport: Flow<Boolean> = data.map { prefs -> prefs[Keys.COPY_FILES] ?: true }.distinctUntilChanged()

    val showFileTabs: Flow<Boolean> = data.map { prefs -> prefs[Keys.SHOW_TABS] ?: true }.distinctUntilChanged()

    /** Documents shown as tabs in the reader, oldest first. */
    val openTabs: Flow<List<Long>> = data.map { prefs -> parseTabs(prefs[Keys.OPEN_TABS]) }.distinctUntilChanged()

    val sizePresets: Flow<Map<String, List<Float>>> = data.map { prefs ->
        parseSizePresets(prefs[Keys.SIZE_PRESETS])
    }.distinctUntilChanged()

    suspend fun setSizePreset(key: String, index: Int, value: Float) {
        store.edit { prefs ->
            val all = parseSizePresets(prefs[Keys.SIZE_PRESETS]).toMutableMap()
            val slots = (all[key] ?: return@edit).toMutableList()
            if (index !in slots.indices) return@edit
            slots[index] = value
            all[key] = slots
            prefs[Keys.SIZE_PRESETS] = gson.toJson(all)
        }
    }

    private fun parseSizePresets(json: String?): Map<String, List<Float>> {
        val defaults = defaultSizePresets()
        if (json == null) return defaults
        val type = object : TypeToken<Map<String, List<Double>>>() {}.type
        val parsed: Map<String, List<Double>> = runCatching { gson.fromJson<Map<String, List<Double>>>(json, type) }
            .getOrNull() ?: return defaults
        return defaults.mapValues { (key, fallback) ->
            parsed[key]?.takeIf { it.size == fallback.size }?.map { it.toFloat() } ?: fallback
        }
    }

    /** The tool palettes with the user's own colors swapped in, keyed like [defaultPalettes]. */
    val paletteOverrides: Flow<Map<String, List<Int>>> = data.map { prefs ->
        parsePaletteOverrides(prefs[Keys.PALETTE_OVERRIDES])
    }.distinctUntilChanged()

    private fun parsePaletteOverrides(json: String?): Map<String, List<Int>> {
        val defaults = defaultPalettes()
        if (json == null) return defaults
        val type = object : TypeToken<Map<String, List<Long>>>() {}.type
        val parsed: Map<String, List<Long>> = runCatching { gson.fromJson<Map<String, List<Long>>>(json, type) }
            .getOrNull() ?: return defaults
        return defaults.mapValues { (key, fallback) ->
            parsed[key]?.takeIf { it.size == fallback.size }?.map { it.toInt() } ?: fallback
        }
    }

    suspend fun setPaletteColor(key: String, index: Int, argb: Int) {
        store.edit { prefs ->
            val all = parsePaletteOverrides(prefs[Keys.PALETTE_OVERRIDES]).toMutableMap()
            val colors = (all[key] ?: return@edit).toMutableList()
            if (index !in colors.indices) return@edit
            colors[index] = argb
            all[key] = colors
            prefs[Keys.PALETTE_OVERRIDES] = gson.toJson(all)
        }
    }

    /** Last colors picked from the full palette, most recent first, at most ten. */
    val recentColors: Flow<List<Int>> = data.map { prefs ->
        parseRecentColors(prefs[Keys.RECENT_COLORS])
    }.distinctUntilChanged()

    private fun parseRecentColors(raw: String?): List<Int> =
        raw?.split(',')?.mapNotNull { it.trim().toLongOrNull(16)?.toInt() } ?: emptyList()

    suspend fun addRecentColor(argb: Int) {
        store.edit { prefs ->
            val opaque = argb or (0xFF shl 24)
            val colors = parseRecentColors(prefs[Keys.RECENT_COLORS]).toMutableList()
            colors.removeAll { (it and 0xFFFFFF) == (opaque and 0xFFFFFF) }
            colors.add(0, opaque)
            while (colors.size > MAX_RECENT_COLORS) colors.removeAt(colors.lastIndex)
            prefs[Keys.RECENT_COLORS] = colors.joinToString(",") { "%08X".format(it) }
        }
    }

    suspend fun setAllowZoomOut(allow: Boolean) {
        store.edit { it[Keys.ALLOW_ZOOM_OUT] = allow }
    }

    suspend fun setCopyFilesOnImport(copy: Boolean) {
        store.edit { it[Keys.COPY_FILES] = copy }
    }

    suspend fun setShowFileTabs(show: Boolean) {
        store.edit { it[Keys.SHOW_TABS] = show }
    }

    suspend fun addOpenTab(documentId: Long) {
        store.edit { prefs ->
            val tabs = parseTabs(prefs[Keys.OPEN_TABS]).toMutableList()
            if (documentId !in tabs) {
                tabs.add(documentId)
                while (tabs.size > MAX_TABS) {
                    val oldest = tabs.firstOrNull { it != documentId } ?: break
                    tabs.remove(oldest)
                }
                prefs[Keys.OPEN_TABS] = tabs.joinToString(",")
            }
        }
    }

    suspend fun setOpenTabOrder(ids: List<Long>) {
        store.edit { it[Keys.OPEN_TABS] = ids.joinToString(",") }
    }

    suspend fun removeOpenTab(documentId: Long) {
        store.edit { prefs ->
            val tabs = parseTabs(prefs[Keys.OPEN_TABS]).filter { it != documentId }
            prefs[Keys.OPEN_TABS] = tabs.joinToString(",")
        }
    }

    private fun parseTabs(raw: String?): List<Long> =
        raw?.split(',')?.mapNotNull { it.trim().toLongOrNull() } ?: emptyList()

    suspend fun setQuickSlots(slots: List<QuickSlot>) {
        store.edit { it[Keys.QUICK_SLOTS] = gson.toJson(slots) }
    }

    suspend fun setQuickBarPosition(x: Float, y: Float) {
        store.edit {
            it[Keys.QUICK_X] = x
            it[Keys.QUICK_Y] = y
        }
    }

    suspend fun setQuickBarVisible(visible: Boolean) {
        store.edit { it[Keys.QUICK_VISIBLE] = visible }
    }

    suspend fun setToolbarEdge(edge: ToolbarEdge) {
        store.edit { it[Keys.TOOLBAR_EDGE] = edge.name }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        store.edit { it[Keys.THEME] = mode.name }
    }

    suspend fun setViewMode(mode: ViewMode) {
        store.edit { it[Keys.VIEW] = mode.name }
    }

    private companion object {
        const val MAX_TABS = 8
        const val MAX_RECENT_COLORS = 10
    }
}
