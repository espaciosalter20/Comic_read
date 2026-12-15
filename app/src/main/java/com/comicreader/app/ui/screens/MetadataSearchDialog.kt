package com.comicreader.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.comicreader.app.data.metadata.MetadataCandidate
import com.comicreader.app.data.metadata.MetadataSource
import com.comicreader.app.data.metadata.QuerySuggestion
import com.comicreader.app.ui.viewmodels.MetadataSearchState

/**
 * «Buscar datos»: el usuario elige la fuente, ajusta el texto y toca la
 * coincidencia correcta, que se guarda como confirmada.
 */
@Composable
fun MetadataSearchDialog(
    state: MetadataSearchState,
    metronConnected: Boolean,
    onSourceChange: (MetadataSource) -> Unit,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onChoose: (MetadataCandidate) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Buscar datos") },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(min = 200.dp, max = 520.dp)) {
                ScrollableTabRow(selectedTabIndex = state.source.ordinal, edgePadding = 0.dp) {
                    MetadataSource.entries.forEach { source ->
                        Tab(
                            selected = state.source == source,
                            onClick = { if (state.source != source) onSourceChange(source) },
                            text = {
                                Text(
                                    when (source) {
                                        MetadataSource.METRON -> "Cómic (Metron)"
                                        MetadataSource.GCD -> "Cómic (GCD)"
                                        MetadataSource.ANILIST -> "Manga (AniList)"
                                        MetadataSource.OPEN_LIBRARY -> "Libro (Open Library)"
                                        MetadataSource.GOOGLE_BOOKS -> "Google Books"
                                    }
                                )
                            }
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = state.query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    label = { Text(if (state.source.isBook) "Título, autor o ISBN" else "Serie o título") },
                    trailingIcon = {
                        IconButton(onClick = onSearch) { Icon(Icons.Default.Search, contentDescription = "Buscar") }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                    modifier = Modifier.fillMaxWidth()
                )
                if (state.source == MetadataSource.METRON) {
                    MetronLanguageHint(state)
                } else if (state.source == MetadataSource.GCD) {
                    Text(
                        "Grand Comics Database (comics.org) cataloga ediciones de todo el mundo, también las de México, España o Argentina. " +
                            "Busca por el nombre de la serie tal como sale en la portada. Al elegir un resultado se recuerda para toda la serie.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
                Spacer(Modifier.height(8.dp))
                when {
                    state.source == MetadataSource.METRON && !metronConnected -> Hint(
                        "Para buscar cómics conecta tu cuenta gratuita de Metron en Ajustes."
                    )
                    state.isLoading || state.isApplying -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                    state.error != null -> Hint(state.error)
                    state.searched && state.results.isEmpty() -> Hint(
                        if (state.source == MetadataSource.METRON) "Sin resultados. Prueba con el título original en inglés."
                        else "Sin resultados. Prueba con otro nombre."
                    )
                    else -> LazyColumn(Modifier.fillMaxWidth()) {
                        items(state.results, key = { it.remoteId }) { candidate ->
                            CandidateRow(candidate, onClick = { onChoose(candidate) })
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } }
    )
}

/**
 * Metron solo cataloga ediciones en inglés: explica de dónde sale el texto
 * propuesto y que la elección se recuerda para la serie.
 */
@Composable
private fun MetronLanguageHint(state: MetadataSearchState) {
    val suggestion = state.suggestion
    val typedOwn = suggestion != null && state.query.trim() != suggestion.query
    val text = when {
        suggestion == null || typedOwn ->
            "Metron cataloga las ediciones originales en inglés: si no aparece, escribe el título original (por ejemplo, «The Amazing Spider-Man»)."
        suggestion.kind == QuerySuggestion.Kind.REMEMBERED ->
            "Serie que elegiste para «${suggestion.original}»."
        suggestion.kind == QuerySuggestion.Kind.TRANSLATED ->
            "Título original de «${suggestion.original}». Metron cataloga las ediciones en inglés."
        else ->
            "Metron cataloga las ediciones originales en inglés: si no aparece, escribe el título original."
    }
    Text(
        text + " Al elegir un resultado se recuerda para toda la serie.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 6.dp)
    )
}

@Composable
private fun Hint(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 16.dp)
    )
}

@Composable
private fun CandidateRow(candidate: MetadataCandidate, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.width(44.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(4.dp))) {
            if (candidate.coverUrl != null) {
                AsyncImage(
                    model = candidate.coverUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Surface(color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxSize()) {}
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                listOfNotNull(candidate.title, candidate.number?.let { "#$it" }).joinToString(" "),
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            val sub = listOfNotNull(candidate.year?.toString(), candidate.subtitle).joinToString(" · ")
            if (sub.isNotEmpty()) {
                Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
