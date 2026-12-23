package com.comicreader.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.comicreader.app.ui.viewmodels.LibraryFoldersViewModel

/** Sección de Ajustes: sumar archivos nuevos de las carpetas al abrir la app. */
@Composable
fun LibraryFoldersSection(viewModel: LibraryFoldersViewModel = hiltViewModel()) {
    val scanOnStart by viewModel.scanOnStart.collectAsState()
    val folders by viewModel.folders.collectAsState()

    Text("Carpetas de la biblioteca", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    Spacer(Modifier.height(8.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Buscar archivos nuevos al abrir", style = MaterialTheme.typography.bodyLarge)
            Text(
                "Revisa estas carpetas y suma lo que añadiste. No quita nada de la biblioteca.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = scanOnStart, onCheckedChange = viewModel::setScanOnStart)
    }
    Spacer(Modifier.height(8.dp))
    if (folders.isEmpty()) {
        Text(
            "Aún no hay carpetas. Se guardan al usar «Agregar carpeta» o «Agregar Descargas» en la biblioteca.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    } else {
        folders.forEach { folder ->
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(folder.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        folder.location,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                TextButton(onClick = { viewModel.remove(folder) }) { Text("No revisar") }
            }
        }
        Text(
            "«No revisar» solo deja de buscar ahí; sus títulos se quedan.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
