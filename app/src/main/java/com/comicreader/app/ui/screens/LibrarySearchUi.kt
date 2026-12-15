package com.comicreader.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.comicreader.app.core.library.LibrarySearch
import com.comicreader.app.data.models.Comic
import com.comicreader.app.ui.theme.ComicVerse
import com.comicreader.app.ui.theme.bevel

/**
 * Píldora de búsqueda que flota sobre la barra inferior al pulsar la lupa.
 * Se abre con el teclado listo, filtra mientras se escribe y sube con el
 * teclado. La X (o Atrás) la cierra y vuelve a la biblioteca.
 */
@Composable
internal fun SearchPill(
    query: String,
    onQuery: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val focus = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    val shape = bevel(12.dp)
    Box(
        modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(54.dp)
                .shadow(12.dp, shape)
                .clip(shape)
                .background(ComicVerse.Tarjeta)
                .border(1.5.dp, Brush.horizontalGradient(listOf(ComicVerse.Morado, ComicVerse.Fucsia)), shape)
                .padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.Search, contentDescription = null, tint = ComicVerse.Fucsia, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(12.dp))
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) {
                    Text(
                        "Título, serie o autor",
                        style = MaterialTheme.typography.bodyLarge,
                        color = ComicVerse.TextoSecundario,
                        maxLines = 1
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQuery,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = ComicVerse.Texto),
                    cursorBrush = SolidColor(ComicVerse.Fucsia),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        imeAction = ImeAction.Search
                    ),
                    // Los resultados ya están: «Buscar» solo baja el teclado
                    keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                )
            }
            IconButton(onClick = { focus.clearFocus(); onClose() }) {
                Icon(Icons.Default.Close, contentDescription = "Cerrar búsqueda", tint = ComicVerse.TextoSecundario)
            }
        }
    }
}

/**
 * Resultados de la búsqueda, el más parecido primero. Si un título aparece
 * por un dato que no es su nombre (autor, serie, carpeta…), se dice cuál.
 */
@Composable
internal fun SearchResults(
    hits: List<LibrarySearch.Hit<Comic>>,
    query: String,
    onOpen: (Comic) -> Unit,
    onDetails: (Comic) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    val focus = LocalFocusManager.current
    if (hits.isEmpty()) {
        Column(
            modifier.padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                Icons.Default.SearchOff,
                contentDescription = null,
                tint = ComicVerse.TextoSecundario,
                modifier = Modifier.size(48.dp)
            )
            Spacer(Modifier.height(12.dp))
            Text(
                "Nada coincide con «${query.trim()}»",
                style = MaterialTheme.typography.titleMedium,
                color = ComicVerse.Texto,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "Prueba con menos palabras o solo con el principio de una.",
                style = MaterialTheme.typography.bodyMedium,
                color = ComicVerse.TextoSecundario,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(16.dp))
            TextButton(onClick = onClear) { Text("Borrar búsqueda", color = ComicVerse.Fucsia) }
        }
        return
    }
    val listState = rememberLazyListState()
    // Al cambiar lo buscado, volver arriba: el mejor resultado es el primero
    LaunchedEffect(query) { listState.scrollToItem(0) }
    // Al desplazar la lista, el teclado se aparta
    LaunchedEffect(listState.isScrollInProgress) { if (listState.isScrollInProgress) focus.clearFocus() }
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(vertical = 8.dp),
        modifier = modifier
    ) {
        items(hits, key = { it.item.id }) { hit ->
            ComicListItem(
                comic = hit.item,
                onClick = { focus.clearFocus(); onOpen(hit.item) },
                onDetails = { focus.clearFocus(); onDetails(hit.item) },
                note = hit.matchedIn?.let { field -> "${field.label}: ${hit.matchedText}" }
            )
        }
    }
}
