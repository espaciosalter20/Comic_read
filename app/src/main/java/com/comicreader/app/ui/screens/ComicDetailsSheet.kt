package com.comicreader.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.comicreader.app.data.metadata.LookupStatus
import com.comicreader.app.data.models.ComicFormat
import com.comicreader.app.ui.viewmodels.ComicDetails
import java.text.DateFormat
import java.util.Date
import java.util.Locale

/**
 * Capa 2 de la navegación: ficha del cómic en un bottom sheet, sin salir de la
 * biblioteca. Usa los colores de la portada (lo aplica quien la llama).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ComicDetailsSheet(
    details: ComicDetails,
    onDismiss: () -> Unit,
    onRead: () -> Unit,
    onToggleFavorite: () -> Unit,
    onDelete: () -> Unit,
    onSearchData: () -> Unit
) {
    val comic = details.comic
    val info = details.info
    // ComicInfo.xml manda; lo encontrado en línea solo rellena huecos
    val online = details.online?.takeIf { it.status == LookupStatus.MATCHED || it.status == LookupStatus.CONFIRMED }
    val series = info?.series ?: online?.series
    val number = info?.number ?: online?.number
    val title = info?.title ?: online?.title?.takeIf { it != online?.series } ?: comic.title
    val writer = info?.writer ?: online?.writers
    val artist = info?.penciller ?: online?.artists
    val summary = info?.summary ?: online?.summary
    var confirmDelete by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Box(
                    modifier = Modifier
                        .width(108.dp)
                        .aspectRatio(2f / 3f)
                        .clip(RoundedCornerShape(8.dp))
                ) {
                    if (comic.coverPath != null) {
                        AsyncImage(
                            model = comic.coverPath,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Surface(color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxSize()) {}
                    }
                }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    series?.let { s ->
                        Text(
                            listOfNotNull(s, number?.let { "#$it" }).joinToString(" "),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Text(
                        title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                    val byline = listOfNotNull(writer, artist).distinct().joinToString(" · ")
                    if (byline.isNotEmpty()) {
                        Text(byline, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AssistChip(onClick = {}, label = { Text(comic.format.name) })
                        if (info?.isManga == true) AssistChip(onClick = {}, label = { Text("Manga") })
                        if (info?.isWebtoon == true) AssistChip(onClick = {}, label = { Text("Webtoon") })
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            if (comic.totalPages > 0) {
                val read = if (comic.format == ComicFormat.EPUB) comic.currentPage else comic.currentPage + 1
                val fraction = read.toFloat() / comic.totalPages
                val label = if (comic.format == ComicFormat.EPUB) "${comic.currentPage}% leído"
                            else "Página ${comic.currentPage + 1} de ${comic.totalPages}"
                Text(label, style = MaterialTheme.typography.labelMedium)
                LinearProgressIndicator(
                    progress = { fraction.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp).clip(RoundedCornerShape(2.dp))
                )
                Spacer(Modifier.height(16.dp))
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onRead, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (comic.lastReadTimestamp > 0) "Continuar" else "Leer")
                }
                FilledTonalIconButton(onClick = onToggleFavorite) {
                    Icon(
                        if (comic.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = if (comic.isFavorite) "Quitar de favoritos" else "Añadir a favoritos"
                    )
                }
                OutlinedIconButton(onClick = { confirmDelete = true }) {
                    Icon(Icons.Default.Delete, contentDescription = "Eliminar de la biblioteca")
                }
            }

            summary?.let {
                Spacer(Modifier.height(20.dp))
                Text("Sinopsis", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(4.dp))
                Text(it, style = MaterialTheme.typography.bodyMedium)
            }

            Spacer(Modifier.height(20.dp))
            Text("Detalles", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(4.dp))
            val dateFormat = remember { DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.getDefault()) }
            val rows = listOfNotNull(
                (info?.publisher ?: online?.publisher)?.let { "Editorial" to it },
                (info?.year ?: online?.year?.toString())?.let { "Año" to it },
                info?.volume?.let { "Volumen" to it },
                info?.inker?.let { "Entintado" to it },
                info?.colorist?.let { "Color" to it },
                (info?.genre ?: online?.genres)?.let { "Género" to it },
                (info?.language ?: online?.language)?.let { "Idioma" to it },
                (details.isbn ?: online?.isbn)?.let { "ISBN" to it },
                ("Páginas" to comic.totalPages.toString()).takeIf { comic.totalPages > 0 && comic.format != ComicFormat.EPUB }
                    ?: online?.pageCount?.let { "Páginas" to it.toString() },
                ("Tamaño" to formatSize(details.fileSizeBytes)).takeIf { details.fileSizeBytes > 0 },
                "Añadido" to dateFormat.format(Date(comic.addedTimestamp)),
                ("Última lectura" to dateFormat.format(Date(comic.lastReadTimestamp))).takeIf { comic.lastReadTimestamp > 0 }
            )
            rows.forEach { (label, value) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(120.dp))
                    Text(value, style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (details.isLoading) {
                LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
            } else {
                val note = when {
                    online != null -> "Datos de ${online.source.label}" +
                        if (online.status == LookupStatus.MATCHED) " (coincidencia automática)" else ""
                    details.online?.status == LookupStatus.NEEDS_REVIEW -> "Hay posibles coincidencias en ${details.online.source.label}: elige la correcta."
                    details.online?.status == LookupStatus.NOT_FOUND -> "No se encontraron datos en ${details.online.source.label}."
                    info == null && (comic.format == ComicFormat.CBZ || comic.format == ComicFormat.CBR) -> "Este archivo no incluye ComicInfo.xml."
                    else -> null
                }
                note?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
                if (online?.siteUrl != null) {
                    val uriHandler = LocalUriHandler.current
                    TextButton(onClick = { uriHandler.openUri(online.siteUrl) }, contentPadding = PaddingValues(0.dp)) {
                        Text("Ver en ${online.source.label}")
                    }
                }
                OutlinedButton(onClick = onSearchData, modifier = Modifier.padding(top = 8.dp)) {
                    Icon(Icons.Default.Search, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (online != null) "Cambiar datos" else "Buscar datos")
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("¿Eliminar de la biblioteca?") },
            text = { Text("Se borrará la copia de \"${comic.title}\" guardada en la app y su progreso.") },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onDelete() }) { Text("Eliminar") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Cancelar") }
            }
        )
    }
}

private fun formatSize(bytes: Long): String = when {
    bytes >= 1L shl 30 -> String.format(Locale.getDefault(), "%.1f GB", bytes / (1L shl 30).toDouble())
    bytes >= 1L shl 20 -> String.format(Locale.getDefault(), "%.1f MB", bytes / (1L shl 20).toDouble())
    else -> String.format(Locale.getDefault(), "%d KB", bytes / 1024)
}
