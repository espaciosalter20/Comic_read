package com.comicreader.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import com.comicreader.app.core.library.SeriesGroup
import com.comicreader.app.data.models.Comic
import com.comicreader.app.ui.theme.ComicVerse
import com.comicreader.app.ui.theme.bevel

/**
 * Estante de series sobre «La pila»: una ficha por serie (o subcarpeta) con
 * su mini pila de portadas, el nombre y cuántos cómics tiene. Al elegir una,
 * la pila grande muestra solo esa serie.
 */
@Composable
fun SeriesShelf(
    groups: List<SeriesGroup<Comic>>,
    selectedKey: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    LaunchedEffect(selectedKey) {
        val i = groups.indexOfFirst { it.key == selectedKey }
        if (i >= 0) listState.animateScrollToItem(i)
    }
    LazyRow(
        state = listState,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(groups, key = { it.key }) { g ->
            SeriesChip(g, selected = g.key == selectedKey, onClick = { onSelect(g.key) })
        }
    }
}

@Composable
private fun SeriesChip(group: SeriesGroup<Comic>, selected: Boolean, onClick: () -> Unit) {
    val shape = bevel(8.dp)
    Row(
        Modifier
            .clip(shape)
            .background(if (selected) ComicVerse.ChipActivo else ComicVerse.Tarjeta)
            .border(1.5.dp, if (selected) ComicVerse.Fucsia else ComicVerse.Borde, shape)
            .clickable(role = Role.Tab, onClickLabel = "Ver la pila", onClick = onClick)
            .padding(start = 8.dp, end = 12.dp, top = 6.dp, bottom = 6.dp)
            .widthIn(max = 220.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        MiniStack(group.items)
        Column {
            Text(
                group.name,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) ComicVerse.Fucsia else ComicVerse.Texto,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val read = group.items.count { it.readFraction() >= 1f }
            Text(
                buildString {
                    append(if (group.items.size == 1) "1 cómic" else "${group.items.size} cómics")
                    if (read > 0) append(" · $read leídos")
                },
                style = MaterialTheme.typography.labelSmall,
                color = ComicVerse.TextoSecundario,
                maxLines = 1
            )
        }
    }
}

/** Hasta tres portadas en abanico, la primera delante. */
@Composable
private fun MiniStack(comics: List<Comic>) {
    val shown = comics.take(3)
    Box(Modifier.size(width = 40.dp, height = 48.dp), contentAlignment = Alignment.BottomCenter) {
        shown.forEachIndexed { i, comic ->
            val glow = ComicVerse.glow(comic.coverSeedColor)
            Box(
                Modifier
                    .zIndex((3 - i).toFloat())
                    .size(width = 28.dp, height = 42.dp)
                    .graphicsLayer {
                        val sign = if (i % 2 == 1) -1f else 1f
                        translationX = (sign * i * 5).dp.toPx()
                        translationY = (-i * 3).dp.toPx()
                        rotationZ = sign * i * 6f
                        alpha = 1f - i * 0.2f
                    }
                    .clip(RoundedCornerShape(2.dp))
                    .background(glow)
            ) {
                if (comic.coverPath != null) {
                    AsyncImage(
                        model = comic.coverPath,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}
