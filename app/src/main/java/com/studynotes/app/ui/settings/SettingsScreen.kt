package com.studynotes.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studynotes.app.R
import com.studynotes.app.StudyNotesApp
import com.studynotes.app.ui.components.GlassSurface
import com.studynotes.app.ui.theme.AccentPreset
import com.studynotes.app.ui.theme.AccentPresets
import com.studynotes.app.ui.theme.ThemeMode
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val settings = (context.applicationContext as StudyNotesApp).settings
    val scope = rememberCoroutineScope()
    val theme by settings.themeMode.collectAsStateWithLifecycle(initialValue = ThemeMode.SYSTEM)
    val accent by settings.accentColor.collectAsStateWithLifecycle(initialValue = 0)
    val showTabs by settings.showFileTabs.collectAsStateWithLifecycle(initialValue = true)
    val allowZoomOut by settings.allowZoomOut.collectAsStateWithLifecycle(initialValue = false)
    val showQuick by settings.quickBarVisible.collectAsStateWithLifecycle(initialValue = true)
    val copyFiles by settings.copyFilesOnImport.collectAsStateWithLifecycle(initialValue = true)
    val app = context.applicationContext as StudyNotesApp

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
            AppearanceSection(
                theme = theme,
                accent = accent,
                onTheme = { mode -> scope.launch { settings.setThemeMode(mode) } },
                onAccent = { argb -> scope.launch { settings.setAccentColor(argb) } },
                onReset = { scope.launch { settings.resetAppearance() } }
            )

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

/**
 * How the app looks: the four looks, the twelve colour presets, and one button that puts both back
 * the way they shipped. The cards are glass, and the chosen preset carries the app's accent.
 */
@Composable
private fun AppearanceSection(
    theme: ThemeMode,
    accent: Int,
    onTheme: (ThemeMode) -> Unit,
    onAccent: (Int) -> Unit,
    onReset: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = stringResource(R.string.settings_appearance),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = stringResource(R.string.settings_reset_defaults),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onReset)
                .padding(horizontal = 8.dp, vertical = 6.dp)
        )
    }

    GlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        shape = RoundedCornerShape(22.dp),
        shadowElevation = 3.dp
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(
                text = stringResource(R.string.settings_ui_theme),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ThemeMode.entries.forEach { mode ->
                    val label = when (mode) {
                        ThemeMode.SYSTEM -> stringResource(R.string.theme_system)
                        ThemeMode.LIGHT -> stringResource(R.string.theme_light)
                        ThemeMode.DARK -> stringResource(R.string.theme_dark)
                        ThemeMode.OLED -> stringResource(R.string.theme_oled)
                    }
                    GlassChoice(
                        label = label,
                        selected = theme == mode,
                        modifier = Modifier.weight(1f),
                        onClick = { onTheme(mode) }
                    )
                }
            }

            Text(
                text = stringResource(R.string.settings_colour_presets),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 16.dp)
            )
            AccentPresets.chunked(4).forEach { rowPresets ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowPresets.forEach { preset ->
                        AccentTile(
                            preset = preset,
                            selected = accent == preset.color.toArgb(),
                            modifier = Modifier.weight(1f),
                            onClick = { onAccent(preset.color.toArgb()) }
                        )
                    }
                }
            }
        }
    }
}

/** One of the four looks, as a glass button that lights up with the accent when it is the one in use. */
@Composable
private fun GlassChoice(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .height(40.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f)
            )
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
    }
}

/** A preset: its colour across the top and its name underneath, ticked when it is the one in use. */
@Composable
private fun AccentTile(
    preset: AccentPreset,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f))
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) preset.color else MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick)
            .padding(6.dp)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(22.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(preset.color)
        )
        Row(
            modifier = Modifier.padding(top = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(preset.nameRes),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                modifier = Modifier.weight(1f)
            )
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = preset.color,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}
