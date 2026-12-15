package com.comicreader.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.comicreader.app.data.metadata.MetadataSource
import com.comicreader.app.data.models.Comic
import com.comicreader.app.data.recommend.DiscoverItem
import com.comicreader.app.data.recommend.DiscoverState
import com.comicreader.app.data.remote.OpdsServer
import com.comicreader.app.ui.theme.BevelOutlinedButton
import com.comicreader.app.ui.theme.ComicVerse
import com.comicreader.app.ui.theme.PrimaryButton
import com.comicreader.app.ui.theme.bevel
import com.comicreader.app.ui.viewmodels.LibraryRecRow
import java.net.URLEncoder

/** Una fila de recomendaciones de la biblioteca, con el motivo bajo cada portada. */
@Composable
fun LibraryRecommendationRow(row: LibraryRecRow, onOpen: (Comic) -> Unit) {
    Column(Modifier.padding(top = 18.dp)) {
        Text(
            row.title,
            style = MaterialTheme.typography.headlineSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 20.dp)
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            items(row.items, key = { it.first.id }) { (comic, reason) ->
                SmallCover(comic, caption = reason) { onOpen(comic) }
            }
        }
    }
}

/**
 * «Descubrir»: títulos que no tienes, de Metron y AniList, con su estado
 * (cargando, sin cuenta de Metron, sin conexión).
 */
@Composable
fun DiscoverSection(
    state: DiscoverState,
    onRefresh: () -> Unit,
    onSelect: (DiscoverItem) -> Unit
) {
    Column(Modifier.padding(top = 22.dp)) {
        Row(
            Modifier.padding(start = 20.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Descubrir", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            if (state.loading) {
                CircularProgressIndicator(color = ComicVerse.Fucsia, strokeWidth = 2.dp, modifier = Modifier.size(20.dp).padding(end = 4.dp))
                Spacer(Modifier.width(12.dp))
            } else if (state.hasSeeds) {
                IconButton(onClick = onRefresh) {
                    Icon(Icons.Default.Refresh, contentDescription = "Buscar de nuevo", tint = ComicVerse.TextoSecundario)
                }
            }
        }
        val hint = when {
            !state.hasSeeds -> "Cuando leas algo, aquí aparecerán títulos que no tienes: números que te faltan, otras series de tus autores y recomendaciones para tus mangas."
            state.loading && state.rows.isEmpty() -> "Buscando títulos para ti…"
            state.error != null -> state.error
            state.rows.isEmpty() && state.fetchedAt > 0 ->
                "No hay sugerencias todavía. Funcionan con los cómics identificados con «Buscar datos» (Metron) y los mangas de AniList."
            else -> null
        }
        hint?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = ComicVerse.TextoSecundario,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
            )
        }
        if (state.hasSeeds && !state.metronConnected) {
            Text(
                "Conecta tu cuenta de Metron en Ajustes para ver los números que te faltan y más series de tus guionistas.",
                style = MaterialTheme.typography.bodySmall,
                color = ComicVerse.TextoSecundario,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
            )
        }
        state.rows.forEach { row ->
            Text(
                row.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp)
            )
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                items(row.items) { item ->
                    RemoteCover(item) { onSelect(item) }
                }
            }
        }
    }
}

@Composable
private fun RemoteCover(item: DiscoverItem, onClick: () -> Unit) {
    val shape = RoundedCornerShape(3.dp)
    Column(
        Modifier
            .width(112.dp)
            .clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        CoverBox(item, shape, Modifier.fillMaxWidth())
        Text(
            item.title,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            item.reason,
            style = MaterialTheme.typography.labelSmall,
            color = ComicVerse.Fucsia,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun CoverBox(item: DiscoverItem, shape: RoundedCornerShape, modifier: Modifier) {
    Box(
        modifier
            .aspectRatio(2f / 3f)
            .shadow(10.dp, shape, ambientColor = ComicVerse.Morado, spotColor = ComicVerse.Morado)
            .clip(shape)
            .background(ComicVerse.Tarjeta),
        contentAlignment = Alignment.Center
    ) {
        if (item.coverUrl != null) {
            AsyncImage(
                model = item.coverUrl,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                item.title,
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 18.sp, lineHeight = 20.sp),
                maxLines = 4,
                modifier = Modifier.padding(8.dp)
            )
        }
    }
}

/** Ficha de un título descubierto: buscarlo en tus catálogos o verlo en la web. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoverSheet(
    item: DiscoverItem,
    catalogs: List<OpdsServer>,
    onSearchCatalog: (OpdsServer) -> Unit,
    onDismiss: () -> Unit
) {
    val uriHandler = LocalUriHandler.current
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = ComicVerse.Fondo, shape = bevel(20.dp)) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                CoverBox(item, RoundedCornerShape(3.dp), Modifier.width(120.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(item.title, style = MaterialTheme.typography.headlineSmall)
                    item.subtitle?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = ComicVerse.TextoSecundario) }
                    Text(item.reason, style = MaterialTheme.typography.bodyMedium, color = ComicVerse.Fucsia)
                    Text(
                        "Según ${item.source.label}",
                        style = MaterialTheme.typography.bodySmall,
                        color = ComicVerse.TextoSecundario
                    )
                }
            }

            if (catalogs.isEmpty()) {
                Text(
                    "Añade un catálogo OPDS (Komga, Kavita, Calibre-Web…) en Explorar para buscarlo y descargarlo desde aquí.",
                    style = MaterialTheme.typography.bodySmall,
                    color = ComicVerse.TextoSecundario
                )
            }
            catalogs.forEachIndexed { i, server ->
                val label = "Buscar en ${server.name}"
                if (i == 0) {
                    PrimaryButton(onClick = { onSearchCatalog(server) }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(20.dp))
                        Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                } else {
                    BevelOutlinedButton(onClick = { onSearchCatalog(server) }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(20.dp))
                        Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            val web = item.siteUrl
                ?: "https://www.google.com/search?q=" + URLEncoder.encode(
                    item.query + if (item.source == MetadataSource.ANILIST) " manga" else " comic", "UTF-8"
                )
            BevelOutlinedButton(onClick = { uriHandler.openUri(web) }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(20.dp))
                Text(if (item.siteUrl != null) "Ver en ${item.source.label}" else "Buscar en internet")
            }
        }
    }
}
