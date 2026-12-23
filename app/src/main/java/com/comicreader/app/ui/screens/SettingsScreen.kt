package com.comicreader.app.ui.screens

import com.comicreader.app.ui.theme.BevelButtonShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.comicreader.app.ui.viewmodels.MetadataViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(viewModel: MetadataViewModel, onBack: (() -> Unit)?, onOpenSetup: (() -> Unit)? = null) {
    val user by viewModel.metronUser.collectAsState()
    val connect by viewModel.connect.collectAsState()
    val auto by viewModel.autoMetadata.collectAsState()
    val googleKey by viewModel.googleBooksKey.collectAsState()

    DisposableEffect(Unit) { onDispose { viewModel.resetConnectState() } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Ajustes") },
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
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
            if (onOpenSetup != null) {
                Text("Asistente de configuración", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Recorre paso a paso carpetas, cuentas, catálogos, sincronización y lectura.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(shape = BevelButtonShape, onClick = onOpenSetup) { Text("Abrir el asistente") }
                Spacer(Modifier.height(32.dp))
            }
            LibraryFoldersSection()
            Spacer(Modifier.height(32.dp))
            ReadingScreenSection()
            Spacer(Modifier.height(32.dp))
            SyncSettingsSection()
            Spacer(Modifier.height(32.dp))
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
            Spacer(Modifier.height(24.dp))
            Text("Libros (EPUB y PDF)", style = MaterialTheme.typography.titleSmall)
            Text(
                "Se usan los datos del propio archivo y se completan con Open Library, sin cuenta. Google Books es el respaldo: funciona sin clave, pero con una clave gratuita de Google Cloud la cuota diaria es solo tuya.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            GoogleBooksKeyField(
                saved = googleKey,
                onSave = viewModel::saveGoogleBooksKey
            )
        }
    }
}

@Composable
internal fun GoogleBooksKeyField(saved: String?, onSave: (String?) -> Unit) {
    if (saved != null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Clave de Google Books guardada", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            OutlinedButton(shape = BevelButtonShape, onClick = { onSave(null) }) { Text("Quitar") }
        }
        return
    }
    var key by remember { mutableStateOf("") }
    OutlinedTextField(
        value = key,
        onValueChange = { key = it },
        label = { Text("Clave de API de Google Books (opcional)") },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        modifier = Modifier.fillMaxWidth()
    )
    Spacer(Modifier.height(8.dp))
    Button(shape = BevelButtonShape, onClick = { onSave(key) }, enabled = key.isNotBlank()) { Text("Guardar clave") }
}
