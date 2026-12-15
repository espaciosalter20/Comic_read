package com.comicreader.app.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.comicreader.app.core.opds.OpdsAcquisition
import com.comicreader.app.core.opds.OpdsEntry
import com.comicreader.app.core.opds.OpdsFiles
import com.comicreader.app.data.models.Comic
import com.comicreader.app.data.opds.DownloadState
import com.comicreader.app.ui.theme.BevelOutlinedButton
import com.comicreader.app.ui.theme.ComicVerse
import com.comicreader.app.ui.theme.GradientProgressBar
import com.comicreader.app.ui.theme.PrimaryButton
import com.comicreader.app.ui.theme.bevel
import com.comicreader.app.ui.viewmodels.OpdsPage
import com.comicreader.app.ui.viewmodels.OpdsViewModel
import kotlinx.coroutines.flow.merge

/**
 * Navegador de un catálogo OPDS: carpetas como filas, títulos como portadas,
 * búsqueda y ficha con descarga a la biblioteca.
 */
@Composable
fun OpdsBrowserScreen(
    serverId: String,
    onExit: () -> Unit,
    /** Búsqueda que lanzar al abrir (desde «Descubrir»). */
    initialQuery: String? = null,
    onOpenComic: (Comic) -> Unit,
    viewModel: OpdsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    LaunchedEffect(serverId) { viewModel.open(serverId) }
    LaunchedEffect(Unit) {
        merge(viewModel.messages, viewModel.notices).collect { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
    }
    val state by viewModel.browser.collectAsState()
    val downloads by viewModel.downloads.collectAsState()
    val page = state.current
    var searching by rememberSaveable { mutableStateOf(false) }
    // La búsqueda inicial, una sola vez y en cuanto el catálogo diga cómo se busca
    var initialSearchDone by rememberSaveable { mutableStateOf(initialQuery.isNullOrBlank()) }
    LaunchedEffect(state.search, initialSearchDone, page?.loading) {
        if (initialSearchDone || initialQuery == null) return@LaunchedEffect
        if (state.search != null) {
            initialSearchDone = true
            viewModel.search(initialQuery)
        } else if (page != null && !page.loading && page.error == null && state.stack.size == 1) {
            // La raíz ya cargó y no permite buscar
            initialSearchDone = true
            Toast.makeText(context, "Este catálogo no permite buscar", Toast.LENGTH_SHORT).show()
        }
    }
    var selected by remember { mutableStateOf<OpdsEntry?>(null) }

    BackHandler {
        when {
            searching -> searching = false
            !viewModel.back() -> onExit()
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(ComicVerse.Fondo)
            .statusBarsPadding()
    ) {
        BrowserTopBar(
            title = page?.title ?: state.server?.name.orEmpty(),
            subtitle = if (state.stack.size > 1) state.server?.name else null,
            canSearch = state.search != null,
            searching = searching,
            onBack = { if (!viewModel.back()) onExit() },
            onToggleSearch = { searching = !searching },
            onSearch = { q -> viewModel.search(q); searching = false }
        )
        when {
            page == null -> Unit
            page.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = ComicVerse.Fucsia)
            }
            page.error != null -> ErrorState(page.error, onRetry = viewModel::retry)
            page.entries.isEmpty() -> EmptyState(if (page.query != null) "Sin resultados para «${page.query}»" else "Esta sección está vacía")
            else -> FeedGrid(
                page = page,
                downloads = downloads,
                authHeader = viewModel::authHeader,
                onEntry = { entry -> if (entry.isPublication) selected = entry else viewModel.openEntry(entry) },
                onLoadMore = viewModel::loadMore
            )
        }
    }

    selected?.let { entry ->
        EntrySheet(
            entry = entry,
            downloads = downloads,
            authHeader = viewModel::authHeader,
            onDownload = { viewModel.download(entry, it) },
            onCancel = viewModel::cancelDownload,
            onRead = { comic -> selected = null; onOpenComic(comic) },
            onDismiss = { selected = null }
        )
    }
}

@Composable
private fun BrowserTopBar(
    title: String,
    subtitle: String?,
    canSearch: Boolean,
    searching: Boolean,
    onBack: () -> Unit,
    onToggleSearch: () -> Unit,
    onSearch: (String) -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver") }
        if (searching) {
            var query by rememberSaveable { mutableStateOf("") }
            val focus = remember { FocusRequester() }
            LaunchedEffect(Unit) { focus.requestFocus() }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Buscar en el catálogo") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { if (query.isNotBlank()) onSearch(query) }),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focus)
            )
            IconButton(onClick = onToggleSearch) { Icon(Icons.Default.Close, contentDescription = "Cerrar búsqueda") }
        } else {
            Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                Text(
                    title,
                    style = MaterialTheme.typography.headlineSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle != null) {
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = ComicVerse.TextoSecundario, maxLines = 1)
                }
            }
            if (canSearch) {
                IconButton(onClick = onToggleSearch) { Icon(Icons.Default.Search, contentDescription = "Buscar") }
            }
        }
    }
}

@Composable
private fun FeedGrid(
    page: OpdsPage,
    downloads: Map<String, DownloadState>,
    authHeader: (String) -> String?,
    onEntry: (OpdsEntry) -> Unit,
    onLoadMore: () -> Unit
) {
    val gridState = rememberLazyGridState()
    // Siguiente página al acercarse al final
    val nearEnd by remember(page.url) {
        derivedStateOf {
            val info = gridState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount > 0 && last >= info.totalItemsCount - 6
        }
    }
    LaunchedEffect(nearEnd, page.entries.size) { if (nearEnd) onLoadMore() }

    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Adaptive(108.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        items(
            page.entries,
            key = { it.id },
            span = { if (it.isPublication) GridItemSpan(1) else GridItemSpan(maxLineSpan) }
        ) { entry ->
            if (entry.isPublication) {
                PublicationCell(entry, downloadStatus(entry, downloads), authHeader) { onEntry(entry) }
            } else {
                NavigationRow(entry, authHeader) { onEntry(entry) }
            }
        }
        if (page.loadingMore) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(28.dp), color = ComicVerse.Fucsia, strokeWidth = 3.dp)
                }
            }
        }
    }
}

/** Resumen de las descargas de un título, para marcar su portada. */
private fun downloadStatus(entry: OpdsEntry, downloads: Map<String, DownloadState>): DownloadState? {
    val states = entry.acquisitions.mapNotNull { downloads[it.url] }
    return states.firstOrNull { it is DownloadState.Done }
        ?: states.firstOrNull { it is DownloadState.Running }
        ?: states.firstOrNull()
}

@Composable
private fun NavigationRow(entry: OpdsEntry, authHeader: (String) -> String?, onClick: () -> Unit) {
    val shape = bevel(12.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(ComicVerse.Tarjeta)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        val cover = entry.coverUrl
        if (cover != null) {
            CoverImage(cover, authHeader, Modifier.width(36.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(2.dp)))
        } else {
            Icon(Icons.Default.Folder, contentDescription = null, tint = ComicVerse.Morado, modifier = Modifier.size(26.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(entry.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val detail = entry.author ?: entry.summary
            if (detail != null) {
                Text(detail, style = MaterialTheme.typography.bodySmall, color = ComicVerse.TextoSecundario, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Icon(Icons.Default.ChevronRight, contentDescription = null, tint = ComicVerse.TextoSecundario)
    }
}

@Composable
private fun PublicationCell(
    entry: OpdsEntry,
    status: DownloadState?,
    authHeader: (String) -> String?,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(3.dp)
    Column(Modifier.clickable(onClick = onClick), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .shadow(8.dp, shape, ambientColor = ComicVerse.Fucsia, spotColor = ComicVerse.Fucsia)
                .clip(shape)
                .background(ComicVerse.Tarjeta),
            contentAlignment = Alignment.Center
        ) {
            Text(
                entry.title,
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 16.sp, lineHeight = 18.sp),
                maxLines = 4,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(8.dp)
            )
            entry.coverUrl?.let { CoverImage(it, authHeader, Modifier.fillMaxSize()) }
            when (status) {
                is DownloadState.Done -> StatusBadge(Modifier.align(Alignment.TopEnd)) {
                    Icon(Icons.Default.CheckCircle, contentDescription = "Descargado", tint = ComicVerse.Fucsia, modifier = Modifier.size(20.dp))
                }
                is DownloadState.Running -> Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(6.dp)) {
                    GradientProgressBar(status.fraction ?: 0.05f, height = 4.dp)
                }
                else -> Unit
            }
        }
        Text(
            entry.title,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun StatusBadge(modifier: Modifier, content: @Composable () -> Unit) {
    Box(
        modifier
            .padding(5.dp)
            .clip(CircleShape)
            .background(ComicVerse.Fondo.copy(alpha = 0.8f))
            .padding(3.dp)
    ) { content() }
}

/** Portada con la cabecera de autenticación del servidor, si hace falta. */
@Composable
private fun CoverImage(url: String, authHeader: (String) -> String?, modifier: Modifier) {
    val context = LocalContext.current
    val request = remember(url) {
        ImageRequest.Builder(context)
            .data(url)
            .apply { authHeader(url)?.let { addHeader("Authorization", it) } }
            .crossfade(true)
            .build()
    }
    AsyncImage(model = request, contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier)
}

@Composable
private fun ErrorState(message: String, onRetry: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(message, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        BevelOutlinedButton(onClick = onRetry) { Text("Reintentar") }
    }
}

@Composable
private fun EmptyState(message: String) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(message, style = MaterialTheme.typography.bodyLarge, color = ComicVerse.TextoSecundario, textAlign = TextAlign.Center)
    }
}

/** Ficha de un título del catálogo: portada, datos y descarga por formato. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EntrySheet(
    entry: OpdsEntry,
    downloads: Map<String, DownloadState>,
    authHeader: (String) -> String?,
    onDownload: (OpdsAcquisition) -> Unit,
    onCancel: (OpdsAcquisition) -> Unit,
    onRead: (Comic) -> Unit,
    onDismiss: () -> Unit
) {
    val formats = remember(entry) { OpdsFiles.sorted(entry.acquisitions) }
    val readable = formats.filter(OpdsFiles::isSupported)
    val others = formats - readable.toSet()
    val done = readable.firstNotNullOfOrNull { (downloads[it.url] as? DownloadState.Done)?.comic }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = ComicVerse.Fondo, shape = bevel(20.dp)) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                val shape = RoundedCornerShape(3.dp)
                Box(
                    Modifier
                        .width(120.dp)
                        .aspectRatio(2f / 3f)
                        .shadow(14.dp, shape, ambientColor = ComicVerse.Fucsia, spotColor = ComicVerse.Fucsia)
                        .clip(shape)
                        .background(ComicVerse.Tarjeta)
                ) {
                    (entry.imageUrl ?: entry.thumbnailUrl)?.let { CoverImage(it, authHeader, Modifier.fillMaxSize()) }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(entry.title, style = MaterialTheme.typography.headlineSmall)
                    entry.author?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = ComicVerse.TextoSecundario) }
                    if (formats.isNotEmpty()) {
                        Text(
                            formats.joinToString(" · ") { a -> a.label + (a.length?.let { " ${formatSize(it)}" } ?: "") },
                            style = MaterialTheme.typography.bodySmall,
                            color = ComicVerse.TextoSecundario
                        )
                    }
                }
            }

            if (done != null) {
                PrimaryButton(onClick = { onRead(done) }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, modifier = Modifier.size(20.dp))
                    Text("Leer ahora")
                }
            }
            readable.forEachIndexed { i, acquisition ->
                FormatAction(
                    acquisition = acquisition,
                    state = downloads[acquisition.url],
                    primary = done == null && i == 0,
                    onDownload = { onDownload(acquisition) },
                    onCancel = { onCancel(acquisition) }
                )
            }
            if (readable.isEmpty()) {
                Text(
                    if (others.isEmpty()) "Este título no tiene archivos para descargar."
                    else "Solo está en ${others.joinToString { it.label }}, un formato que ComicVerse aún no abre.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = ComicVerse.TextoSecundario
                )
            }

            entry.summary?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun FormatAction(
    acquisition: OpdsAcquisition,
    state: DownloadState?,
    primary: Boolean,
    onDownload: () -> Unit,
    onCancel: () -> Unit
) {
    val label = "Descargar ${acquisition.label}" + (acquisition.length?.let { " · ${formatSize(it)}" } ?: "")
    when (state) {
        is DownloadState.Running -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Descargando ${acquisition.label}… " +
                        (state.fraction?.let { "${(it * 100).toInt()} %" } ?: formatSize(state.bytes)),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onCancel) { Text("Cancelar") }
            }
            if (state.fraction != null) GradientProgressBar(state.fraction)
            else LinearProgressIndicator(Modifier.fillMaxWidth(), color = ComicVerse.Fucsia, trackColor = ComicVerse.Pista)
        }
        is DownloadState.Done -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = ComicVerse.Fucsia, modifier = Modifier.size(18.dp))
            Text("${acquisition.label} en tu biblioteca", style = MaterialTheme.typography.bodyMedium)
        }
        else -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (state is DownloadState.Failed) {
                Text(state.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            val text = if (state is DownloadState.Failed) "Reintentar ${acquisition.label}" else label
            if (primary) {
                PrimaryButton(onClick = onDownload, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(20.dp))
                    Text(text)
                }
            } else {
                BevelOutlinedButton(onClick = onDownload, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(20.dp))
                    Text(text)
                }
            }
        }
    }
}

private fun formatSize(bytes: Long): String = when {
    bytes >= 1L shl 30 -> String.format(java.util.Locale.getDefault(), "%.1f GB", bytes / (1L shl 30).toDouble())
    bytes >= 1L shl 20 -> String.format(java.util.Locale.getDefault(), "%.1f MB", bytes / (1L shl 20).toDouble())
    else -> "${bytes / 1024} KB"
}
