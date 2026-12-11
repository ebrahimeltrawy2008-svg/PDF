package com.studynotes.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.studynotes.app.BuildConfig
import com.studynotes.app.StudyNotesApp
import com.studynotes.app.data.update.DownloadState
import com.studynotes.app.data.update.UpdateError
import com.studynotes.app.data.update.UpdateException
import com.studynotes.app.data.update.UpdateInfo
import com.studynotes.app.data.update.UpdateRepository
import com.studynotes.app.data.update.isNewerVersion
import com.studynotes.app.data.update.versionCore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class UpdatePhase { IDLE, CHECKING, UP_TO_DATE, AVAILABLE, DOWNLOADING, READY, ERROR }

data class UpdaterUiState(
    val phase: UpdatePhase = UpdatePhase.IDLE,
    val installedVersionName: String = BuildConfig.VERSION_NAME,
    val installedVersionCode: Int = BuildConfig.VERSION_CODE,
    val release: UpdateInfo? = null,
    val download: DownloadState = DownloadState.Idle,
    val error: UpdateError? = null,
    val apkPath: String? = null
)

class UpdaterViewModel(private val repository: UpdateRepository) : ViewModel() {

    private val _state = MutableStateFlow(UpdaterUiState())
    val state: StateFlow<UpdaterUiState> = _state.asStateFlow()

    /** Piece 1: ask GitHub for the latest release and compare it with the installed version. */
    fun checkForUpdate() {
        val phase = _state.value.phase
        if (phase == UpdatePhase.CHECKING || phase == UpdatePhase.DOWNLOADING) return
        _state.update { it.copy(phase = UpdatePhase.CHECKING, error = null, release = null, apkPath = null) }
        viewModelScope.launch {
            repository.fetchLatestRelease()
                .onSuccess { release ->
                    val newer = isNewer(release)
                    _state.update {
                        it.copy(
                            phase = if (newer) UpdatePhase.AVAILABLE else UpdatePhase.UP_TO_DATE,
                            release = release
                        )
                    }
                }
                .onFailure { failure ->
                    _state.update { it.copy(phase = UpdatePhase.ERROR, error = failure.toUpdateError()) }
                }
        }
    }

    /** Piece 2: download the APK with progress. */
    fun downloadUpdate() {
        val release = _state.value.release ?: return
        if (_state.value.phase == UpdatePhase.DOWNLOADING) return
        _state.update {
            it.copy(
                phase = UpdatePhase.DOWNLOADING,
                error = null,
                download = DownloadState.Running(0L, release.apkSizeBytes)
            )
        }
        viewModelScope.launch {
            try {
                val file = repository.downloadApk(release) { done, total ->
                    _state.update { it.copy(download = DownloadState.Running(done, total)) }
                }
                _state.update {
                    it.copy(
                        phase = UpdatePhase.READY,
                        apkPath = file.absolutePath,
                        download = DownloadState.Done(file.absolutePath)
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(phase = UpdatePhase.AVAILABLE, download = DownloadState.Idle, error = e.toUpdateError())
                }
            }
        }
    }

    /** Piece 3 reports back here when Android could not open the installer. */
    fun onInstallFailed() {
        _state.update { it.copy(phase = UpdatePhase.READY, error = UpdateError.INSTALL) }
    }

    /** Goes back to "update available" so the download button shows again. */
    fun resetToAvailable() {
        _state.update {
            if (it.release == null) it.copy(phase = UpdatePhase.IDLE, error = null)
            else it.copy(phase = UpdatePhase.AVAILABLE, error = null, apkPath = null, download = DownloadState.Idle)
        }
    }

    /**
     * The name decides, number by number. A tag of the old "v1.0.42" line also states the versionCode
     * (42), so that is checked too; from 1.1.0 on the tag carries no versionCode and the name is enough.
     */
    private fun isNewer(release: UpdateInfo): Boolean {
        // A tag may carry the build number after the version ("v1.1.0.512"), so installs from the old
        // 1.0.x line can compare it. The version itself is the first three numbers, and the build
        // number after them must not make the same release look newer than itself.
        if (!isNewerVersion(versionCore(release.versionName), versionCore(BuildConfig.VERSION_NAME))) return false
        val remoteCode = release.versionCode ?: return true
        return remoteCode > BuildConfig.VERSION_CODE
    }

    private fun Throwable.toUpdateError(): UpdateError =
        (this as? UpdateException)?.error ?: UpdateError.UNKNOWN

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as StudyNotesApp
                UpdaterViewModel(UpdateRepository(app))
            }
        }
    }
}
