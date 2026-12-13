package com.comicreader.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.comicreader.app.ui.viewmodels.MetadataViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(viewModel: MetadataViewModel, onBack: () -> Unit) {
    val user by viewModel.metronUser.collectAsState()
    val connect by viewModel.connect.collectAsState()
    val auto by viewModel.autoMetadata.collectAsState()

    DisposableEffect(Unit) { onDispose { viewModel.resetConnectState() } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Ajustes") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
        ) {
            Text("Metadatos en línea", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Buscar datos automáticamente", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Al añadir un archivo sin ComicInfo.xml, en segundo plano.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = auto, onCheckedChange = viewModel::setAutoMetadata)
            }
            Spacer(Modifier.height(24.dp))
            Text("Cuenta de Metron (cómics)", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(8.dp))
            MetronAccountForm(
                connectedUser = user,
                connect = connect,
                onConnect = viewModel::connectMetron,
                onDisconnect = viewModel::disconnectMetron
            )
            Spacer(Modifier.height(24.dp))
            Text("AniList (manga y webtoon)", style = MaterialTheme.typography.titleSmall)
            Text(
                "No necesita cuenta.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
