package com.studynotes.app

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studynotes.app.data.model.defaultPalettes
import com.studynotes.app.data.model.defaultSizePresets
import com.studynotes.app.ui.AppNavigation
import com.studynotes.app.ui.theme.StudyNotesTheme
import com.studynotes.app.ui.theme.ThemeMode
import com.studynotes.app.ui.viewer.LocalPalettes
import com.studynotes.app.ui.viewer.LocalRecentColors
import com.studynotes.app.ui.viewer.EyedropperState
import com.studynotes.app.ui.viewer.LocalEyedropper
import com.studynotes.app.ui.viewer.LocalSizePresets
import com.studynotes.app.ui.viewer.PaletteState
import com.studynotes.app.ui.viewer.RecentColorsState
import com.studynotes.app.ui.viewer.SizePresetsState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var pendingDocumentId by mutableStateOf<Long?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    /**
     * A file handed over by another app. A PDF is imported and shown in the viewer; a recording is
     * copied into the app's storage and loaded into the floating bar. Handles both "Open with"
     * (ACTION_VIEW, file in the intent data) and the Share sheet (ACTION_SEND, file in EXTRA_STREAM).
     */
    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val uri: Uri = when (intent.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
            else -> null
        } ?: return
        val declaredType = intent.type
        // Read the name the sending app put beside the file before the intent is consumed.
        val nameHints = com.studynotes.app.data.DocumentNaming.Hints.from(intent)
        // Consume the intent so a rotation or recreation does not import the file twice.
        intent.action = null
        val app = application as StudyNotesApp
        val targetFolder = app.settings.lastLibraryFolder()
        ioScope.launch {
            val mime = declaredType ?: runCatching { contentResolver.getType(uri) }.getOrNull()
            if (mime?.startsWith("audio/") == true || mime == "application/ogg") {
                app.recorder.import(uri, nameHints)
                    .onSuccess { name ->
                        Toast.makeText(
                            this@MainActivity,
                            getString(R.string.toast_recording_added, name),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    .onFailure {
                        Toast.makeText(this@MainActivity, R.string.toast_recording_failed, Toast.LENGTH_LONG).show()
                    }
            } else {
                app.repository.importExternalPdf(uri, targetFolder, nameHints)
                    .onSuccess { pendingDocumentId = it.id }
                    .onFailure {
                        Toast.makeText(this@MainActivity, "Can't open this PDF", Toast.LENGTH_LONG).show()
                    }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        ioScope.cancel()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as StudyNotesApp
        if (savedInstanceState == null) handleIncomingIntent(intent)
        setContent {
            val themeMode by app.settings.themeMode.collectAsStateWithLifecycle(initialValue = ThemeMode.SYSTEM)
            val accentArgb by app.settings.accentColor.collectAsStateWithLifecycle(initialValue = 0)
            val sizePresets by app.settings.sizePresets.collectAsStateWithLifecycle(initialValue = defaultSizePresets())
            val palettes by app.settings.paletteOverrides.collectAsStateWithLifecycle(initialValue = defaultPalettes())
            val recentColors by app.settings.recentColors.collectAsStateWithLifecycle(initialValue = emptyList())
            val scope = rememberCoroutineScope()
            val presetsState = remember(sizePresets) {
                SizePresetsState(sizePresets) { key, index, value ->
                    scope.launch { app.settings.setSizePreset(key, index, value) }
                }
            }
            val paletteState = remember(palettes) {
                PaletteState(palettes) { key, index, argb ->
                    scope.launch { app.settings.setPaletteColor(key, index, argb) }
                }
            }
            val eyedropperState = remember { EyedropperState() }
            val recentState = remember(recentColors) {
                RecentColorsState(recentColors) { argb ->
                    scope.launch { app.settings.addRecentColor(argb) }
                }
            }
            StudyNotesTheme(
                themeMode = themeMode,
                accent = if (accentArgb == 0) null else Color(accentArgb)
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    CompositionLocalProvider(
                            LocalSizePresets provides presetsState,
                            LocalPalettes provides paletteState,
                            LocalRecentColors provides recentState,
                            LocalEyedropper provides eyedropperState
                        ) {
                        AppNavigation(
                            openDocumentId = pendingDocumentId,
                            onOpenDocumentHandled = { pendingDocumentId = null }
                        )
                    }
                }
            }
        }
    }
}
