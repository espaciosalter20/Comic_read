package com.comicreader.app.ui.screens

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.comicreader.app.data.metadata.LookupStatus
import com.comicreader.app.data.models.ComicFormat
import com.comicreader.app.ui.theme.BevelButtonShape
import com.comicreader.app.ui.theme.BevelOutlinedButton
import com.comicreader.app.ui.theme.ComicVerse
import com.comicreader.app.ui.theme.GradientProgressBar
import com.comicreader.app.ui.theme.PrimaryButton
import com.comicreader.app.ui.theme.bevel
import com.comicreader.app.ui.viewmodels.ComicDetails
import java.text.DateFormat
import java.util.Date
import java.util.Locale

/**
 * Capa 2 de la navegación: ficha del cómic en un bottom sheet, sin salir de la
 * biblioteca. Cabecera con la portada difuminada y un único botón relleno.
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
    // Microanimación al marcar o desmarcar favorito
    val heart = remember { Animatable(1f) }
    var lastFavorite by remember { mutableStateOf(comic.isFavorite) }
    LaunchedEffect(comic.isFavorite) {
        if (comic.isFavorite != lastFavorite) {
            lastFavorite = comic.isFavorite
            heart.snapTo(1f)
            heart.animateTo(1.35f, tween(140))
            heart.animateTo(1f, spring(dampingRatio = 0.35f, stiffness = 500f))
        }
    }
    val heartScale = heart.value

    val glow = ComicVerse.glow(comic.coverSeedColor)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = ComicVerse.Fondo,
        shape = bevel(20.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp)
        ) {
            // Cabecera: la portada difuminada de fondo, y encima la portada nítida
            Box(Modifier.fillMaxWidth().height(250.dp)) {
                if (comic.coverPath != null) {
                    AsyncImage(
                        model = comic.coverPath,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .matchParentSize()
                            .blur(28.dp)
                            .alpha(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) 0.7f else 0.3f)
                    )
                } else {
                    Box(
                        Modifier
                            .matchParentSize()
                            .background(Brush.verticalGradient(listOf(glow.copy(alpha = 0.45f), Color.Transparent)))
                    )
                }
                Box(
                    Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                0f to ComicVerse.Fondo.copy(alpha = 0.15f),
                                0.55f to ComicVerse.Fondo.copy(alpha = 0.55f),
                                1f to ComicVerse.Fondo
                            )
                        )
                )
                Row(
                    Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    val coverShape = RoundedCornerShape(3.dp)
                    Box(
                        modifier = Modifier
                            .width(120.dp)
                            .aspectRatio(2f / 3f)
                            .shadow(22.dp, coverShape, ambientColor = glow, spotColor = glow)
                            .clip(coverShape)
                            .background(ComicVerse.Tarjeta)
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
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f).padding(bottom = 4.dp)) {
                        series?.let { s ->
                            Text(
                                listOfNotNull(s, number?.let { "#$it" }).joinToString(" · ").uppercase(),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.5.sp,
                                color = ComicVerse.Fucsia,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            title,
                            style = MaterialTheme.typography.headlineLarge,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                        val byline = listOfNotNull(
                            writer?.let { "Guion: $it" },
                            artist?.takeIf { it != writer }?.let { "Dibujo: $it" }
                        )
                        byline.forEach {
                            Text(
                                it,
                                style = MaterialTheme.typography.bodySmall,
                                color = ComicVerse.TextoSecundario,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            Column(Modifier.padding(horizontal = 20.dp)) {
            Spacer(Modifier.height(12.dp))
            val fraction = comic.readFraction()
            if (comic.totalPages > 0) {
                Row(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                    Text(
                        comic.readingStatus(),
                        style = MaterialTheme.typography.labelMedium,
                        color = ComicVerse.TextoSecundario,
                        modifier = Modifier.weight(1f)
                    )
                    if (fraction > 0f) {
                        Text(
                            "${(fraction * 100).toInt()} %",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = ComicVerse.Fucsia
                        )
                    }
                }
                GradientProgressBar(fraction)
                Spacer(Modifier.height(18.dp))
            }

            PrimaryButton(onClick = onRead, modifier = Modifier.fillMaxWidth(), height = 52.dp) {
                Icon(Icons.Default.PlayArrow, contentDescription = null)
                Text(
                    when {
                        fraction <= 0f -> "Empezar a leer"
                        fraction >= 1f -> "Releer"
                        comic.format == ComicFormat.EPUB -> "Continuar"
                        else -> "Continuar · pág. ${comic.currentPage + 1}"
                    }
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!details.isLoading) {
                    BevelOutlinedButton(onClick = onSearchData, modifier = Modifier.weight(1f), height = 44.dp) {
                        Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(if (online != null) "Cambiar datos" else "Buscar datos")
                    }
                } else {
                    Spacer(Modifier.weight(1f))
                }
                IconButton(
                    onClick = onToggleFavorite,
                    modifier = Modifier.border(1.5.dp, ComicVerse.Borde, BevelButtonShape).size(44.dp)
                ) {
                    Icon(
                        if (comic.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = if (comic.isFavorite) "Quitar de favoritos" else "Añadir a favoritos",
                        tint = if (comic.isFavorite) ComicVerse.Fucsia else ComicVerse.Texto,
                        modifier = Modifier.scale(heartScale)
                    )
                }
                IconButton(
                    onClick = { confirmDelete = true },
                    modifier = Modifier.border(1.5.dp, ComicVerse.Borde, BevelButtonShape).size(44.dp)
                ) {
                    Icon(Icons.Default.RemoveCircleOutline, contentDescription = "Quitar de la biblioteca", tint = ComicVerse.Texto)
                }
            }

            val chips = listOfNotNull(
                (info?.genre ?: online?.genres)?.split(',')?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() },
                comic.format.name,
                "Manga".takeIf { info?.isManga == true },
                "Webtoon".takeIf { info?.isWebtoon == true },
                online?.source?.label
            )
            Spacer(Modifier.height(18.dp))
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                chips.forEach {
                    Text(
                        it,
                        style = MaterialTheme.typography.labelMedium,
                        color = ComicVerse.Texto,
                        modifier = Modifier
                            .clip(bevel(6.dp))
                            .background(ComicVerse.Tarjeta)
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            summary?.let {
                Spacer(Modifier.height(20.dp))
                SectionLabel("Sinopsis")
                Spacer(Modifier.height(6.dp))
                Text(it, style = MaterialTheme.typography.bodyMedium, color = Color(0xFFDCD4E6))
            }

            Spacer(Modifier.height(20.dp))
            SectionLabel("Detalles")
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
                    Text(label, style = MaterialTheme.typography.bodyMedium, color = ComicVerse.TextoSecundario, modifier = Modifier.width(120.dp))
                    Text(value, style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (details.isLoading) {
                LinearProgressIndicator(
                    Modifier.fillMaxWidth().padding(top = 8.dp),
                    color = ComicVerse.Fucsia,
                    trackColor = ComicVerse.Pista
                )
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
                        color = ComicVerse.TextoSecundario,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
                if (online?.siteUrl != null) {
                    val uriHandler = LocalUriHandler.current
                    TextButton(onClick = { uriHandler.openUri(online.siteUrl) }, contentPadding = PaddingValues(0.dp)) {
                        Text("Ver en ${online.source.label}")
                    }
                }
            }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("¿Quitar de la biblioteca?") },
            text = { Text("Se quita \"${comic.title}\" de la biblioteca junto con su progreso. El archivo original no se borra.") },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onDelete() }) { Text("Quitar") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Cancelar") }
            }
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.5.sp,
        color = ComicVerse.TextoSecundario
    )
}

private fun formatSize(bytes: Long): String = when {
    bytes >= 1L shl 30 -> String.format(Locale.getDefault(), "%.1f GB", bytes / (1L shl 30).toDouble())
    bytes >= 1L shl 20 -> String.format(Locale.getDefault(), "%.1f MB", bytes / (1L shl 20).toDouble())
    else -> String.format(Locale.getDefault(), "%d KB", bytes / 1024)
}
