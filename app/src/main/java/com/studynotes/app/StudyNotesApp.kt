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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class StudyNotesApp : Application() {
    val database: AppDatabase by lazy { AppDatabase.getInstance(this) }
    val repository: AppRepository by lazy { AppRepository(this, database) }
    val settings: SettingsRepository by lazy { SettingsRepository(this) }

    /** Tool, color, size and lock settings are shared by every open file, so switching tabs keeps them. */
    val toolStateFlow = MutableStateFlow(ToolState())

    override fun onCreate() {
        super.onCreate()
        // Older versions kept only a link to the original file. While copy mode is on, copy those
        // files into the app's own storage so they keep working when the original is moved or
        // deleted. Files whose original is gone keep their entry and are retried next start.
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            if (settings.copyFilesOnImport.first()) repository.migrateReferencedDocuments()
        }
    }
}
