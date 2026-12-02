package com.studynotes.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studynotes.app.data.model.defaultSizePresets
import com.studynotes.app.ui.AppNavigation
import com.studynotes.app.ui.theme.StudyNotesTheme
import com.studynotes.app.ui.theme.ThemeMode
import com.studynotes.app.ui.viewer.LocalSizePresets
import com.studynotes.app.ui.viewer.SizePresetsState
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as StudyNotesApp
        setContent {
            val themeMode by app.settings.themeMode.collectAsStateWithLifecycle(initialValue = ThemeMode.SYSTEM)
            val sizePresets by app.settings.sizePresets.collectAsStateWithLifecycle(initialValue = defaultSizePresets())
            val scope = rememberCoroutineScope()
            val presetsState = remember(sizePresets) {
                SizePresetsState(sizePresets) { key, index, value ->
                    scope.launch { app.settings.setSizePreset(key, index, value) }
                }
            }
            StudyNotesTheme(themeMode = themeMode) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    CompositionLocalProvider(LocalSizePresets provides presetsState) {
                        AppNavigation()
                    }
                }
            }
        }
    }
}
