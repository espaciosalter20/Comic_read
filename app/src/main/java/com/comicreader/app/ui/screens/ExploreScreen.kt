package com.comicreader.app.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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
import com.comicreader.app.data.models.Comic
import com.comicreader.app.ui.theme.ComicVerse
import com.comicreader.app.ui.theme.GradientProgressBar
import com.comicreader.app.ui.theme.bevel
import com.comicreader.app.ui.viewmodels.ComicReaderViewModel

/**
 * Explorar: la biblioteca por secciones (seguir leyendo, recientes, favoritos).
 * Aquí irán también los catálogos OPDS (Komga, Calibre) cuando existan.
 */
@Composable
fun ExploreScreen(viewModel: ComicReaderViewModel) {
    val libraryState by viewModel.libraryState.collectAsState()
    val comics = libraryState.comics
    val reading = remember(comics) {
        comics.filter { it.readFraction().let { f -> f > 0f && f < 1f } }.sortedByDescending { it.lastReadTimestamp }
    }
    val recent = remember(comics) { comics.sortedByDescending { it.addedTimestamp }.take(12) }
    val favorites = remember(comics) { comics.filter { it.isFavorite } }
    val open: (Comic) -> Unit = { viewModel.openComic(it) }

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
        if (reading.isNotEmpty()) item { ComicRow("Seguir leyendo", reading, open) }
        if (recent.isNotEmpty()) item { ComicRow("Añadidos recientemente", recent, open) }
        if (favorites.isNotEmpty()) item { ComicRow("Favoritos", favorites, open) }
        item { CatalogsCard() }
    }
}

@Composable
private fun ComicRow(title: String, comics: List<Comic>, onOpen: (Comic) -> Unit) {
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
            items(comics, key = { it.id }) { comic -> SmallCover(comic) { onOpen(comic) } }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SmallCover(comic: Comic, onClick: () -> Unit) {
    val glow = ComicVerse.glow(comic.coverSeedColor)
    val shape = RoundedCornerShape(3.dp)
    Column(
        Modifier
            .width(112.dp)
            .combinedClickable(onClick = onClick),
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
    }
}

/** Hueco reservado para los catálogos OPDS, lo siguiente en la hoja de ruta. */
@Composable
private fun CatalogsCard() {
    val shape = bevel(16.dp)
    Row(
        Modifier
            .padding(horizontal = 20.dp, vertical = 24.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(ComicVerse.Tarjeta)
            .border(1.dp, ComicVerse.Borde, shape)
            .padding(18.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Default.Cloud, contentDescription = null, tint = ComicVerse.Fucsia, modifier = Modifier.size(28.dp))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Catálogos OPDS", style = MaterialTheme.typography.titleMedium)
            Text(
                "Próximamente: conecta tu servidor Komga o Calibre y explora su catálogo desde aquí.",
                style = MaterialTheme.typography.bodySmall,
                color = ComicVerse.TextoSecundario
            )
        }
    }
}
