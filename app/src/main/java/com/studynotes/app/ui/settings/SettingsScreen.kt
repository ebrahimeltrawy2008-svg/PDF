package com.studynotes.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studynotes.app.R
import com.studynotes.app.StudyNotesApp
import com.studynotes.app.ui.theme.ThemeMode
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val settings = (context.applicationContext as StudyNotesApp).settings
    val scope = rememberCoroutineScope()
    val theme by settings.themeMode.collectAsStateWithLifecycle(initialValue = ThemeMode.SYSTEM)
    val showTabs by settings.showFileTabs.collectAsStateWithLifecycle(initialValue = true)
    val allowZoomOut by settings.allowZoomOut.collectAsStateWithLifecycle(initialValue = false)
    val showQuick by settings.quickBarVisible.collectAsStateWithLifecycle(initialValue = true)
    val copyFiles by settings.copyFilesOnImport.collectAsStateWithLifecycle(initialValue = true)
    val audioBar by settings.audioBarEnabled.collectAsStateWithLifecycle(initialValue = true)
    val app = context.applicationContext as StudyNotesApp
    var audioAccess by remember { mutableStateOf(app.audio.hasAccess()) }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
        audioAccess = app.audio.hasAccess()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            SectionTitle(stringResource(R.string.settings_appearance))
            ThemeMode.entries.forEach { mode ->
                val label = when (mode) {
                    ThemeMode.SYSTEM -> stringResource(R.string.theme_system)
                    ThemeMode.LIGHT -> stringResource(R.string.theme_light)
                    ThemeMode.DARK -> stringResource(R.string.theme_dark)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectable(
                            selected = theme == mode,
                            onClick = { scope.launch { settings.setThemeMode(mode) } },
                            role = Role.RadioButton
                        )
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(selected = theme == mode, onClick = null)
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(start = 12.dp)
                    )
                }
            }

            SectionTitle(stringResource(R.string.settings_reader))
            SwitchRow(
                title = stringResource(R.string.settings_file_tabs),
                description = stringResource(R.string.settings_file_tabs_desc),
                checked = showTabs,
                onCheckedChange = { scope.launch { settings.setShowFileTabs(it) } }
            )
            SwitchRow(
                title = stringResource(R.string.quick_tools),
                description = stringResource(R.string.settings_quick_tools_desc),
                checked = showQuick,
                onCheckedChange = { scope.launch { settings.setQuickBarVisible(it) } }
            )

            SwitchRow(
                title = stringResource(R.string.settings_zoom_out),
                description = stringResource(R.string.settings_zoom_out_desc),
                checked = allowZoomOut,
                onCheckedChange = { scope.launch { settings.setAllowZoomOut(it) } }
            )

            SwitchRow(
                title = stringResource(R.string.settings_audio_bar),
                description = stringResource(R.string.settings_audio_bar_desc),
                checked = audioBar,
                onCheckedChange = { scope.launch { settings.setAudioBarEnabled(it) } }
            )
            if (audioBar) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(
                            if (audioAccess) R.string.settings_audio_access_on else R.string.settings_audio_access_off
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    androidx.compose.material3.TextButton(onClick = {
                        runCatching {
                            context.startActivity(
                                android.content.Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    }) { Text(stringResource(R.string.settings_audio_access_open)) }
                }
                if (!audioAccess) {
                    Text(
                        text = stringResource(R.string.settings_audio_access_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                }
            }

            SectionTitle(stringResource(R.string.settings_files))
            StorageOptionRow(
                title = stringResource(R.string.storage_mode_copy_title),
                description = stringResource(R.string.storage_mode_copy_desc),
                selected = copyFiles,
                onClick = { scope.launch { settings.setCopyFilesOnImport(true) } }
            )
            StorageOptionRow(
                title = stringResource(R.string.storage_mode_reference_title),
                description = stringResource(R.string.storage_mode_reference_desc),
                selected = !copyFiles,
                onClick = { scope.launch { settings.setCopyFilesOnImport(false) } }
            )
            Text(
                text = stringResource(R.string.storage_mode_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 4.dp)
            )

            // Updater: installed version, "check for update", download and install.
            UpdateSection()
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 16.dp, bottom = 4.dp)
    )
}

@Composable
private fun StorageOptionRow(
    title: String,
    description: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = null)
        Column(Modifier.padding(start = 12.dp)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
