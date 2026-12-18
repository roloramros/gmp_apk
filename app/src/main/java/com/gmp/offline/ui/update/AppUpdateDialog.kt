package com.gmp.offline.ui.update

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/**
 * Aviso de "Nueva versión disponible". Va encima de toda la app (MainActivity)
 * y consulta el servidor cada vez que la app vuelve a primer plano.
 */
@Composable
fun AppUpdateGate(viewModel: AppUpdateViewModel = hiltViewModel()) {
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onResume() }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val release = state.release ?: return
    val mandatory = release.mandatory

    AlertDialog(
        onDismissRequest = { if (!mandatory && state !is AppUpdateState.Downloading) viewModel.postpone() },
        properties = DialogProperties(dismissOnBackPress = !mandatory, dismissOnClickOutside = false),
        title = { Text("Nueva versión disponible") },
        text = {
            Column(Modifier.fillMaxWidth()) {
                Text("Versión ${release.versionName}", style = MaterialTheme.typography.titleSmall)
                if (mandatory) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Esta actualización es obligatoria para seguir usando la app.",
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (release.notes.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        release.notes,
                        modifier = Modifier.heightIn(max = 200.dp).verticalScroll(rememberScrollState()),
                    )
                }
                Spacer(Modifier.height(12.dp))
                when (val s = state) {
                    is AppUpdateState.Downloading -> {
                        Text("Descargando…")
                        Spacer(Modifier.height(8.dp))
                        if (s.progress < 0f) {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                        } else {
                            LinearProgressIndicator(progress = { s.progress }, modifier = Modifier.fillMaxWidth())
                        }
                    }
                    is AppUpdateState.NeedsPermission -> Text(
                        "Para instalarla, Android necesita que permitas \"Instalar apps desconocidas\" " +
                            "para GMP. Pulsa Abrir ajustes, activa el permiso y vuelve a la app.",
                    )
                    is AppUpdateState.ReadyToInstall -> Text(
                        "Si no apareció el instalador o lo cerraste, pulsa Instalar.",
                    )
                    is AppUpdateState.Failed -> Text(s.message, color = MaterialTheme.colorScheme.error)
                    else -> Unit
                }
            }
        },
        confirmButton = {
            when (state) {
                is AppUpdateState.Available, is AppUpdateState.Failed ->
                    TextButton(onClick = viewModel::download) { Text("Descargar") }
                is AppUpdateState.NeedsPermission ->
                    TextButton(onClick = viewModel::openPermissionSettings) { Text("Abrir ajustes") }
                is AppUpdateState.ReadyToInstall ->
                    TextButton(onClick = viewModel::install) { Text("Instalar") }
                else -> Unit
            }
        },
        dismissButton = {
            if (!mandatory && state !is AppUpdateState.Downloading) {
                TextButton(onClick = viewModel::postpone) { Text("Más tarde") }
            }
        },
    )
}
