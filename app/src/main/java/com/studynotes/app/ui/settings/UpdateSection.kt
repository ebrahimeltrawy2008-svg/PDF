package com.studynotes.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.studynotes.app.R
import com.studynotes.app.data.update.DownloadState
import com.studynotes.app.data.update.UpdateError
import com.studynotes.app.update.ApkInstaller
import java.io.File

/**
 * The updater block at the bottom of the Settings screen.
 * Piece 1 = version row, "بحث عن تحديث" and the comparison result.
 * Piece 2 = the download button and its progress bar.
 * Piece 3 = the install button, the "allow installs" button and the system installer intent.
 */
@Composable
fun UpdateSection(viewModel: UpdaterViewModel = viewModel(factory = UpdaterViewModel.Factory)) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    var canInstall by remember { mutableStateOf(ApkInstaller.canInstall(context)) }

    // The user leaves the app to allow installs, so the permission is read again on every return.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        canInstall = ApkInstaller.canInstall(context)
    }

    UpdateSectionTitle(stringResource(R.string.settings_updates))

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(text = stringResource(R.string.update_current_version), style = MaterialTheme.typography.bodyLarge)
            Text(
                text = "v${state.installedVersionName} (${state.installedVersionCode})",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        FilledTonalButton(
            onClick = { viewModel.checkForUpdate() },
            enabled = state.phase != UpdatePhase.CHECKING && state.phase != UpdatePhase.DOWNLOADING
        ) {
            Text(stringResource(R.string.update_check))
        }
    }

    when (state.phase) {
        UpdatePhase.IDLE -> Unit

        UpdatePhase.CHECKING -> Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            Text(
                text = stringResource(R.string.update_checking),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 12.dp)
            )
        }

        UpdatePhase.UP_TO_DATE -> Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = stringResource(R.string.update_latest),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(start = 8.dp)
            )
        }

        UpdatePhase.AVAILABLE -> Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = stringResource(R.string.update_available, state.release?.versionName.orEmpty()),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            Button(onClick = { viewModel.downloadUpdate() }) {
                Text(stringResource(R.string.update_download))
            }
            state.error?.let { ErrorLine(it) }
        }

        UpdatePhase.DOWNLOADING -> Column(modifier = Modifier.fillMaxWidth()) {
            val running = state.download as? DownloadState.Running
            val percent = running?.percent ?: 0
            Text(
                text = stringResource(R.string.update_downloading, percent),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            ProgressBar(
                fraction = percent / 100f,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
            )
        }

        UpdatePhase.READY -> Column(modifier = Modifier.fillMaxWidth()) {
            if (!canInstall) {
                Text(
                    text = stringResource(R.string.update_allow_install_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                Button(onClick = { ApkInstaller.openInstallPermissionSettings(context) }) {
                    Text(stringResource(R.string.update_allow_install))
                }
            } else {
                Button(
                    onClick = {
                        val file = state.apkPath?.let { File(it) }
                        if (file != null && file.exists()) {
                            ApkInstaller.install(context, file).onFailure { viewModel.onInstallFailed() }
                        } else {
                            viewModel.onInstallFailed()
                        }
                    }
                ) {
                    Text(stringResource(R.string.update_install))
                }
            }
            state.error?.let { ErrorLine(it) }
        }

        UpdatePhase.ERROR -> Column(modifier = Modifier.fillMaxWidth()) {
            state.error?.let { ErrorLine(it) }
            TextButton(onClick = { viewModel.checkForUpdate() }) {
                Text(stringResource(R.string.update_retry))
            }
        }
    }
}

@Composable
private fun UpdateSectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 16.dp, bottom = 4.dp)
    )
}

@Composable
private fun ErrorLine(error: UpdateError) {
    Text(
        text = stringResource(
            when (error) {
                UpdateError.NO_RELEASE -> R.string.update_error_no_release
                UpdateError.NO_APK -> R.string.update_error_no_apk
                UpdateError.NETWORK -> R.string.update_error_network
                UpdateError.DOWNLOAD -> R.string.update_error_download
                UpdateError.INSTALL -> R.string.update_error_install
                UpdateError.UNKNOWN -> R.string.update_error_unknown
            }
        ),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.padding(top = 8.dp)
    )
}

@Composable
private fun ProgressBar(fraction: Float, modifier: Modifier = Modifier) {
    val clamped = fraction.coerceIn(0f, 1f)
    Box(
        modifier = modifier
            .height(6.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(clamped)
                .fillMaxHeight()
                .clip(RoundedCornerShape(3.dp))
                .background(MaterialTheme.colorScheme.primary)
        )
    }
}
