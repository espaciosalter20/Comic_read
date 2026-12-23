package com.comicreader.app.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import androidx.hilt.navigation.compose.hiltViewModel
import com.comicreader.app.data.models.Comic
import com.comicreader.app.data.remote.OpdsServer
import com.comicreader.app.ui.viewmodels.FavoritePanelsViewModel
import com.comicreader.app.ui.viewmodels.OpdsViewModel
import com.comicreader.app.ui.theme.ComicVerse
import com.comicreader.app.ui.theme.GradientProgressBar
import com.comicreader.app.ui.viewmodels.ComicReaderViewModel
import com.comicreader.app.ui.viewmodels.RecommendationsViewModel
import com.comicreader.app.data.recommend.DiscoverItem

/**
 * Explorar: la biblioteca por secciones (seguir leyendo, recomendaciones,
 * recientes, favoritos), las viñetas guardadas, «Descubrir» (títulos que no tienes) y los catálogos
 * OPDS (Komga, Calibre-Web…).
 */
@Composable
fun ExploreScreen(
    viewModel: ComicReaderViewModel,
    onOpenCatalog: (OpdsServer) -> Unit,
    onSearchCatalog: (OpdsServer, String) -> Unit,
    onOpenPanels: () -> Unit,
    opdsViewModel: OpdsViewModel = hiltViewModel(),
    recommendations: RecommendationsViewModel = hiltViewModel(),
    panelsViewModel: FavoritePanelsViewModel = hiltViewModel()
) {
    val libraryState by viewModel.libraryState.collectAsState()
    val comics = libraryState.comics
    val reading = remember(comics) {
        comics.filter { it.isInContinueReading }.sortedByDescending { it.lastReadTimestamp }
    }
    val recent = remember(comics) { comics.sortedByDescending { it.addedTimestamp }.take(12) }
    val favorites = remember(comics) { comics.filter { it.isFavorite } }
    val open: (Comic) -> Unit = { viewModel.openComic(it) }
    val recRows by recommendations.libraryRows.collectAsState()
    val discover by recommendations.discover.collectAsState()
    val catalogs by opdsViewModel.servers.collectAsState()
    val savedPanels by panelsViewModel.panels.collectAsState()
    var discovered by remember { mutableStateOf<DiscoverItem?>(null) }
    MissingComicPrompt(viewModel)

    LazyColumn(
        Modifier
            .fillMaxSize()
            .background(ComicVerse.Fondo),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        item {
            Text(
                "Explorar",
                style = MaterialTheme.typography.displaySmall,
                modifier = Modifier
                    .statusBarsPadding()
                    .padding(start = 20.dp, top = 8.dp, bottom = 4.dp)
            )
        }
        if (comics.isEmpty()) {
            item {
                Text(
                    "Añade cómics desde la Biblioteca y aquí verás lo que estás leyendo, lo último que añadiste y tus favoritos.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = ComicVerse.TextoSecundario,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
                )
            }
        }
        if (reading.isNotEmpty()) item { ComicRow("Seguir leyendo", reading, open, onDismiss = viewModel::dismissFromContinueReading) }
        items(recRows) { row -> LibraryRecommendationRow(row, open) }
        if (recent.isNotEmpty()) item { ComicRow("Añadidos recientemente", recent, open) }
        if (favorites.isNotEmpty()) item { ComicRow("Favoritos", favorites, open) }
        savedPanels?.let { panels ->
            if (panels.isNotEmpty() || comics.isNotEmpty()) item { SavedPanelsSection(panels, onOpenPanels) }
        }
        if (comics.isNotEmpty()) {
            item { DiscoverSection(discover, onRefresh = recommendations::refreshDiscover, onSelect = { discovered = it }) }
        }
        item { CatalogsSection(opdsViewModel, onOpen = onOpenCatalog) }
    }

    discovered?.let { item ->
        DiscoverSheet(
            item = item,
            catalogs = catalogs,
            onSearchCatalog = { server -> discovered = null; onSearchCatalog(server, item.query) },
            onDismiss = { discovered = null }
        )
    }
}

@Composable
private fun ComicRow(
    title: String,
    comics: List<Comic>,
    onOpen: (Comic) -> Unit,
    /** Si se da, cada portada tiene un menú para quitarla de esta fila. */
    onDismiss: ((Comic) -> Unit)? = null
) {
    Column(Modifier.padding(top = 18.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(horizontal = 20.dp)
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            items(comics, key = { it.id }) { comic ->
                SmallCover(comic, onDismiss = onDismiss?.let { { it(comic) } }) { onOpen(comic) }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SmallCover(
    comic: Comic,
    caption: String? = null,
    onDismiss: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    val glow = ComicVerse.glow(comic.coverSeedColor)
    val shape = RoundedCornerShape(3.dp)
    Column(
        Modifier
            .width(112.dp)
            .combinedClickable(
                onLongClick = onDismiss?.let { { menuOpen = true } },
                onClick = onClick
            ),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .shadow(10.dp, shape, ambientColor = glow, spotColor = glow)
                .clip(shape)
                .background(ComicVerse.Tarjeta),
            contentAlignment = Alignment.Center
        ) {
            if (comic.coverPath != null) {
                AsyncImage(
                    model = comic.coverPath,
                    contentDescription = comic.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Text(
                    comic.title,
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = 18.sp, lineHeight = 20.sp),
                    maxLines = 4,
                    modifier = Modifier.padding(8.dp)
                )
            }
            if (onDismiss != null) {
                Box(Modifier.align(Alignment.TopEnd)) {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(
                            Icons.Default.MoreVert,
                            contentDescription = "Opciones de ${comic.title}",
                            tint = ComicVerse.Texto,
                            modifier = Modifier
                                .background(ComicVerse.Flotante, CircleShape)
                                .padding(4.dp)
                                .size(18.dp)
                        )
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("Quitar de «Seguir leyendo»") },
                            onClick = {
                                menuOpen = false
                                onDismiss()
                            }
                        )
                    }
                }
            }
        }
        val f = comic.readFraction()
        if (f > 0f) GradientProgressBar(f, height = 3.dp)
        Text(
            comic.title,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        caption?.let {
            Text(
                it,
                style = MaterialTheme.typography.labelSmall,
                color = ComicVerse.Fucsia,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
