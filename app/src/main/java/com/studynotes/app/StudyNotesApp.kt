package com.studynotes.app

import android.app.Application
import com.studynotes.app.data.AppRepository
import com.studynotes.app.data.SettingsRepository
import com.studynotes.app.data.local.AppDatabase
import com.studynotes.app.data.model.ToolState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class StudyNotesApp : Application() {
    val database: AppDatabase by lazy { AppDatabase.getInstance(this) }
    val repository: AppRepository by lazy { AppRepository(this, database) }
    val settings: SettingsRepository by lazy { SettingsRepository(this) }
    val recorder: com.studynotes.app.media.RecordingPlayer by lazy { com.studynotes.app.media.RecordingPlayer(this) }

    /** Tool, color, size and lock settings are shared by every open file, so switching tabs keeps them. */
    val toolStateFlow = MutableStateFlow(ToolState())

    override fun onCreate() {
        super.onCreate()
        // The page templates that ship with the app, read once so the page picker can offer them.
        com.studynotes.app.pdf.template.TemplateLibrary.init(this)
        // Tool colors (with opacity), sizes and toggles survive a restart: load the saved state,
        // then keep saving it whenever something changes. Debounced so a slider drag does not
        // write on every pixel; a change lands at most a third of a second after it is made.
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            settings.toolSettings.first()?.let { toolStateFlow.value = it }
            toolStateFlow.drop(1).debounce(300L).collect { settings.setToolSettings(it) }
        }
        // Older versions kept only a link to the original file. While copy mode is on, copy those
        // files into the app's own storage so they keep working when the original is moved or
        // deleted. Files whose original is gone keep their entry and are retried next start.
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            if (settings.copyFilesOnImport.first()) repository.migrateReferencedDocuments()
        }
        // Drops recordings older than 10 days and loads the newest one into the floating bar.
        recorder.init()
    }
}
