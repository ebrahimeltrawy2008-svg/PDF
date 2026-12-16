package com.studynotes.app.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.studynotes.app.data.model.QuickSlot
import com.studynotes.app.data.model.ToolbarEdge
import com.studynotes.app.data.model.defaultQuickSlots
import com.studynotes.app.data.model.filledFrom
import com.studynotes.app.data.model.defaultPalettes
import com.studynotes.app.data.model.MAX_QUICK_SLOTS
import com.studynotes.app.data.model.defaultSizePresets
import com.studynotes.app.data.model.EraserMode
import com.studynotes.app.data.model.ToolState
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
    private val library = context.applicationContext.getSharedPreferences("library_location", Context.MODE_PRIVATE)

    fun lastLibraryFolder(): Long? = library.getLong("last_folder", 0L).takeIf { it > 0L }

    // apply updates the process value immediately for Share/Open with, then persists it to disk.
    fun rememberLibraryFolder(id: Long?) {
        library.edit().putLong("last_folder", id ?: 0L).apply()
    }

    private object Keys {
        val THEME = stringPreferencesKey("theme_mode")
        val ACCENT = intPreferencesKey("accent_color")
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
        val TOOL_STATE = stringPreferencesKey("tool_state")
        val AUDIO_BAR = booleanPreferencesKey("audio_bar_enabled")
        val AUDIO_X = floatPreferencesKey("audio_bar_x")
        val AUDIO_Y = floatPreferencesKey("audio_bar_y")
    }

    private val data = store.data.catch { e ->
        if (e is IOException) emit(emptyPreferences()) else throw e
    }

    val themeMode: Flow<ThemeMode> = data.map { prefs ->
        prefs[Keys.THEME]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.SYSTEM
    }.distinctUntilChanged()

    /** The chosen colour preset as an ARGB value, 0 for the app's own look. */
    val accentColor: Flow<Int> = data.map { prefs -> prefs[Keys.ACCENT] ?: 0 }.distinctUntilChanged()

    suspend fun setAccentColor(argb: Int) {
        store.edit { it[Keys.ACCENT] = argb }
    }

    /** Back to the app's own colours and to following the phone's light or dark setting. */
    suspend fun resetAppearance() {
        store.edit {
            it.remove(Keys.ACCENT)
            it[Keys.THEME] = ThemeMode.SYSTEM.name
        }
    }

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
        // Settings used to belong to the tool, not to the slot. A slot saved before that still has
        // them empty, so it starts from the tool-wide values it was following until now.
        val current = prefs[Keys.TOOL_STATE]?.let { json ->
            runCatching { gson.fromJson(json, SavedToolSettings::class.java)?.toToolState() }.getOrNull()
        } ?: ToolState()
        val slots = if (parsed != null && parsed.size in 1..MAX_QUICK_SLOTS) parsed else defaultQuickSlots()
        slots.map { it.filledFrom(current) }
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

    /**
     * Every tool's last color (opacity rides in the color's alpha channel), size and toggles,
     * so they survive an app restart. Null until saved once. Older entries simply fall back to
     * defaults for fields they don't know.
     */
    val toolSettings: Flow<ToolState?> = data.map { prefs ->
        prefs[Keys.TOOL_STATE]?.let { json ->
            runCatching { gson.fromJson(json, SavedToolSettings::class.java) }.getOrNull()?.toToolState()
        }
    }.distinctUntilChanged()

    suspend fun setToolSettings(state: ToolState) {
        store.edit { it[Keys.TOOL_STATE] = gson.toJson(SavedToolSettings.fromToolState(state)) }
    }

    /** The floating audio controller over the PDF (needs notification access to find the playing audio). */
    val audioBarEnabled: Flow<Boolean> = data.map { prefs -> prefs[Keys.AUDIO_BAR] ?: true }.distinctUntilChanged()

    suspend fun setAudioBarEnabled(enabled: Boolean) {
        store.edit { it[Keys.AUDIO_BAR] = enabled }
    }

    /** Position of the audio bar as fractions (0..1) of the free screen area. */
    val audioBarPosition: Flow<Pair<Float, Float>> = data.map { prefs ->
        (prefs[Keys.AUDIO_X] ?: 0.5f) to (prefs[Keys.AUDIO_Y] ?: 0.12f)
    }.distinctUntilChanged()

    suspend fun setAudioBarPosition(x: Float, y: Float) {
        store.edit { it[Keys.AUDIO_X] = x; it[Keys.AUDIO_Y] = y }
    }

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

    /** Forgets every open tab: nothing is kept unless it is open as a tab right now. */
    suspend fun clearOpenTabs() {
        store.edit { prefs -> prefs[Keys.OPEN_TABS] = "" }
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

/** The parts of [ToolState] kept across restarts, all nullable so a missing field falls back to its default. */
private data class SavedToolSettings(
    val penColorArgb: Int? = null,
    val penWidth: Float? = null,
    val highlighterColorArgb: Int? = null,
    val highlighterWidth: Float? = null,
    val highlighterStraight: Boolean? = null,
    val highlighterIntensity: Float? = null,
    val highlighterZoomLock: Boolean? = null,
    val highlighterInverse: Boolean? = null,
    val highlighterStabilization: Float? = null,
    val eraserMode: String? = null,
    val eraserWidth: Float? = null,
    val laserColorArgb: Int? = null,
    val tapeColorArgb: Int? = null,
    val tapeStriped: Boolean? = null,
    val textColorArgb: Int? = null,
    val textSize: Float? = null,
    val palmRejection: Boolean? = null,
    val penStabilization: Float? = null,
    val penNeon: Boolean? = null,
    val penNeonStrength: Float? = null,
    val penScale: Float? = null,
    val textFont: Int? = null,
    val textBold: Boolean? = null,
    val textItalic: Boolean? = null,
    val textAlign: Int? = null,
    val textBackgroundArgb: Int? = null,
    val textBorderArgb: Int? = null,
    val textCornerRadius: Float? = null
) {
    fun toToolState(): ToolState {
        val d = ToolState()
        return d.copy(
            penColorArgb = penColorArgb ?: d.penColorArgb,
            penWidth = penWidth ?: d.penWidth,
            highlighterColorArgb = highlighterColorArgb ?: d.highlighterColorArgb,
            highlighterWidth = highlighterWidth ?: d.highlighterWidth,
            highlighterStraight = highlighterStraight ?: d.highlighterStraight,
            highlighterIntensity = highlighterIntensity ?: d.highlighterIntensity,
            highlighterZoomLock = highlighterZoomLock ?: d.highlighterZoomLock,
            highlighterInverse = highlighterInverse ?: d.highlighterInverse,
            highlighterStabilization = highlighterStabilization ?: d.highlighterStabilization,
            eraserMode = eraserMode?.let { runCatching { EraserMode.valueOf(it) }.getOrNull() } ?: d.eraserMode,
            eraserWidth = eraserWidth ?: d.eraserWidth,
            laserColorArgb = laserColorArgb ?: d.laserColorArgb,
            tapeColorArgb = tapeColorArgb ?: d.tapeColorArgb,
            tapeStriped = tapeStriped ?: d.tapeStriped,
            textColorArgb = textColorArgb ?: d.textColorArgb,
            textSize = textSize ?: d.textSize,
            palmRejection = palmRejection ?: d.palmRejection,
            penStabilization = penStabilization ?: d.penStabilization,
            penNeon = penNeon ?: d.penNeon,
            penNeonStrength = penNeonStrength ?: d.penNeonStrength,
            penScale = penScale ?: d.penScale,
            textFont = textFont ?: d.textFont,
            textBold = textBold ?: d.textBold,
            textItalic = textItalic ?: d.textItalic,
            textAlign = textAlign ?: d.textAlign,
            textBackgroundArgb = textBackgroundArgb ?: d.textBackgroundArgb,
            textBorderArgb = textBorderArgb ?: d.textBorderArgb,
            textCornerRadius = textCornerRadius ?: d.textCornerRadius
        )
    }

    companion object {
        fun fromToolState(s: ToolState) = SavedToolSettings(
            penColorArgb = s.penColorArgb,
            penWidth = s.penWidth,
            highlighterColorArgb = s.highlighterColorArgb,
            highlighterWidth = s.highlighterWidth,
            highlighterStraight = s.highlighterStraight,
            highlighterIntensity = s.highlighterIntensity,
            highlighterZoomLock = s.highlighterZoomLock,
            highlighterInverse = s.highlighterInverse,
            highlighterStabilization = s.highlighterStabilization,
            eraserMode = s.eraserMode.name,
            eraserWidth = s.eraserWidth,
            laserColorArgb = s.laserColorArgb,
            tapeColorArgb = s.tapeColorArgb,
            tapeStriped = s.tapeStriped,
            textColorArgb = s.textColorArgb,
            textSize = s.textSize,
            palmRejection = s.palmRejection,
            penStabilization = s.penStabilization,
            penNeon = s.penNeon,
            penNeonStrength = s.penNeonStrength,
            penScale = s.penScale,
            textFont = s.textFont,
            textBold = s.textBold,
            textItalic = s.textItalic,
            textAlign = s.textAlign,
            textBackgroundArgb = s.textBackgroundArgb,
            textBorderArgb = s.textBorderArgb,
            textCornerRadius = s.textCornerRadius
        )
    }
}
