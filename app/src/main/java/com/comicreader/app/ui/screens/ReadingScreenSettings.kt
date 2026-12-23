package com.comicreader.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.comicreader.app.ui.ScreenAwake
import com.comicreader.app.ui.viewmodels.ReadingScreenViewModel

/** Ajustes › Pantalla al leer. */
@Composable
fun ReadingScreenSection(viewModel: ReadingScreenViewModel = hiltViewModel()) {
    val keepOn by viewModel.keepScreenOn.collectAsState()
    val sleepWhenIdle by viewModel.sleepWhenIdle.collectAsState()

    Text("Pantalla al leer", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    Spacer(Modifier.height(8.dp))
    SwitchRow(
        title = "Mantener la pantalla encendida",
        description = "No se apaga sola mientras tienes abierto un cómic o un libro.",
        checked = keepOn,
        onChange = viewModel::setKeepScreenOn
    )
    Spacer(Modifier.height(12.dp))
    SwitchRow(
        title = "Apagarla si no la tocas",
        description = "Tras ${ScreenAwake.IDLE_LIMIT_MINUTES} minutos sin tocarla, para ahorrar batería.",
        checked = keepOn && sleepWhenIdle,
        enabled = keepOn,
        onChange = viewModel::setSleepWhenIdle
    )
}

@Composable
private fun SwitchRow(
    title: String,
    description: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    enabled: Boolean = true
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.5f)
            )
            Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}
