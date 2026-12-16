package com.comicreader.app.ui.screens

import android.app.Activity
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.comicreader.app.data.sync.SyncStatus
import com.comicreader.app.ui.theme.BevelButtonShape
import com.comicreader.app.ui.viewmodels.SyncViewModel

/** Sección de Ajustes: progreso de lectura sincronizado con Google Drive. */
@Composable
fun SyncSettingsSection(viewModel: SyncViewModel = hiltViewModel(), showHeader: Boolean = true) {
    val enabled by viewModel.enabled.collectAsState()
    val lastSync by viewModel.lastSync.collectAsState()
    val status by viewModel.status.collectAsState()
    val consent by viewModel.consent.collectAsState()
    val connectError by viewModel.connectError.collectAsState()
    val connecting by viewModel.connecting.collectAsState()

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) viewModel.onConsentResult(result.data)
        else viewModel.onConsentResult(null)
    }
    LaunchedEffect(consent) {
        consent?.let {
            viewModel.consentLaunched()
            launcher.launch(IntentSenderRequest.Builder(it.intentSender).build())
        }
    }

    if (showHeader) {
        Text("Sincronización", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(4.dp))
    }
    Text(
        "Guarda por dónde vas en una carpeta oculta de tu Google Drive y lo recupera en tus otros dispositivos. " +
            "Los títulos se reconocen aunque estén en otra carpeta o con otro nombre.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Spacer(Modifier.height(12.dp))

    when (enabled) {
        null -> Unit
        false -> {
            Button(shape = BevelButtonShape, onClick = viewModel::connect, enabled = !connecting) {
                if (connecting) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                else Text("Conectar Google Drive")
            }
            connectError?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
            }
        }
        true -> {
            Text(statusLine(status, lastSync), style = MaterialTheme.typography.bodyLarge)
            if (status is SyncStatus.Failed) {
                Text((status as SyncStatus.Failed).message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (status is SyncStatus.NeedsReconnect) {
                    Button(shape = BevelButtonShape, onClick = viewModel::connect) { Text("Volver a conectar") }
                } else {
                    Button(shape = BevelButtonShape, onClick = viewModel::syncNow, enabled = status !is SyncStatus.Running) {
                        if (status is SyncStatus.Running) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        else Text("Sincronizar ahora")
                    }
                }
                OutlinedButton(shape = BevelButtonShape, onClick = viewModel::disconnect) { Text("Desactivar") }
            }
        }
    }
}

private fun statusLine(status: SyncStatus, lastSync: Long?): String {
    val last = lastSync?.let {
        DateUtils.getRelativeTimeSpanString(it, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()
    }
    return when (status) {
        SyncStatus.Running -> "Sincronizando…"
        SyncStatus.NeedsReconnect -> "Google pide volver a dar permiso"
        is SyncStatus.Done -> when (status.pulled) {
            0 -> "Al día" + (last?.let { " · $it" } ?: "")
            1 -> "Al día · 1 título actualizado desde otro dispositivo"
            else -> "Al día · ${status.pulled} títulos actualizados desde otros dispositivos"
        }
        else -> if (last != null) "Activada · última vez $last" else "Activada"
    }
}
