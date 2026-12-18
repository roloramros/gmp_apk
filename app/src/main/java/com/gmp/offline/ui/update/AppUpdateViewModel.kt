package com.gmp.offline.ui.update

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gmp.offline.data.update.AppRelease
import com.gmp.offline.data.update.AppUpdateRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

sealed interface AppUpdateState {
    data object None : AppUpdateState
    data class Available(val release: AppRelease) : AppUpdateState
    data class Downloading(val release: AppRelease, val progress: Float) : AppUpdateState
    /** Falta el permiso de "instalar apps desconocidas". */
    data class NeedsPermission(val release: AppRelease, val apk: File) : AppUpdateState
    /** Se abrió el instalador; si el usuario lo cancela puede volver a intentarlo. */
    data class ReadyToInstall(val release: AppRelease, val apk: File) : AppUpdateState
    data class Failed(val release: AppRelease, val message: String) : AppUpdateState
}

val AppUpdateState.release: AppRelease?
    get() = when (this) {
        AppUpdateState.None -> null
        is AppUpdateState.Available -> release
        is AppUpdateState.Downloading -> release
        is AppUpdateState.NeedsPermission -> release
        is AppUpdateState.ReadyToInstall -> release
        is AppUpdateState.Failed -> release
    }

@HiltViewModel
class AppUpdateViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: AppUpdateRepository,
) : ViewModel() {

    private val _state = MutableStateFlow<AppUpdateState>(AppUpdateState.None)
    val state: StateFlow<AppUpdateState> = _state.asStateFlow()

    private var lastCheckAt = 0L
    private var checking = false
    /** Versión que el usuario dejó para "más tarde" en esta sesión de la app. */
    private var postponedVersion = 0

    /** Se llama cada vez que la app pasa a primer plano. */
    fun onResume() {
        when (val current = _state.value) {
            is AppUpdateState.NeedsPermission ->
                if (repository.canInstallPackages()) installApk(current.release, current.apk)
            AppUpdateState.None -> {
                val now = SystemClock.elapsedRealtime()
                if (lastCheckAt == 0L || now - lastCheckAt > RECHECK_INTERVAL_MS) check()
            }
            else -> Unit
        }
    }

    private fun check() {
        if (checking) return
        checking = true
        viewModelScope.launch {
            val release = repository.checkForUpdate()
            lastCheckAt = SystemClock.elapsedRealtime()
            checking = false
            if (release != null && _state.value == AppUpdateState.None &&
                (release.mandatory || release.versionCode != postponedVersion)
            ) {
                _state.value = AppUpdateState.Available(release)
            }
        }
    }

    fun download() {
        val release = _state.value.release ?: return
        if (_state.value is AppUpdateState.Downloading) return
        _state.value = AppUpdateState.Downloading(release, 0f)
        viewModelScope.launch {
            try {
                val apk = repository.download(release) { progress ->
                    _state.value = AppUpdateState.Downloading(release, progress)
                }
                installApk(release, apk)
            } catch (e: Exception) {
                _state.value = AppUpdateState.Failed(release, "No se pudo descargar la actualización. Revisa la conexión e inténtalo de nuevo.")
            }
        }
    }

    fun install() {
        when (val current = _state.value) {
            is AppUpdateState.NeedsPermission -> installApk(current.release, current.apk)
            is AppUpdateState.ReadyToInstall -> installApk(current.release, current.apk)
            else -> Unit
        }
    }

    private fun installApk(release: AppRelease, apk: File) {
        if (!repository.canInstallPackages()) {
            _state.value = AppUpdateState.NeedsPermission(release, apk)
            return
        }
        _state.value = AppUpdateState.ReadyToInstall(release, apk)
        start(repository.installIntent(apk))
    }

    fun openPermissionSettings() {
        start(repository.unknownSourcesSettingsIntent())
    }

    fun postpone() {
        val release = _state.value.release ?: return
        if (release.mandatory) return
        postponedVersion = release.versionCode
        _state.value = AppUpdateState.None
    }

    private fun start(intent: Intent) {
        try {
            context.startActivity(intent)
        } catch (e: Exception) {
            _state.value.release?.let {
                _state.value = AppUpdateState.Failed(it, "No se pudo abrir el instalador de Android.")
            }
        }
    }

    private companion object {
        const val RECHECK_INTERVAL_MS = 30 * 60 * 1000L
    }
}
