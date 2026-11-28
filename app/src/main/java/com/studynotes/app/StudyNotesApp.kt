package com.studynotes.app

import android.app.Application
import com.studynotes.app.data.AppRepository
import com.studynotes.app.data.SettingsRepository
import com.studynotes.app.data.local.AppDatabase

class StudyNotesApp : Application() {
    val database: AppDatabase by lazy { AppDatabase.getInstance(this) }
    val repository: AppRepository by lazy { AppRepository(this, database) }
    val settings: SettingsRepository by lazy { SettingsRepository(this) }
}
