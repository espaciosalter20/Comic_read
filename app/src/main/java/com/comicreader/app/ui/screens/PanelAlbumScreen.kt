package com.comicreader.app.ui.screens

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import coil.compose.AsyncImage
import com.comicreader.app.data.panels.FavoritePanel
import com.comicreader.app.data.panels.WallpaperTarget
import com.comicreader.app.ui.theme.ComicVerse
import com.comicreader.app.ui.theme.bevel
import com.comicreader.app.ui.viewmodels.ComicReaderViewModel
import com.comicreader.app.ui.viewmodels.FavoritePanelsViewModel

private val PanelShape = bevel(10.dp)

/** Fila de Explorar con las últimas viñetas guardadas y la entrada al álbum. */
@Composable
fun SavedPanelsSection(panels: List<FavoritePanel>, onOpenAlbum: () -> Unit) {
    Column(Modifier.padding(top = 18.dp)) {
        Row(
            Modifier.padding(start = 20.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Viñetas favoritas", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            if (panels.isNotEmpty()) {
                TextButton(onClick = onOpenAlbum) { Text("Ver álbum (${panels.size})", color = ComicVerse.Fucsia) }
            }
        }
        if (panels.isEmpty()) {
            Text(
                "Toca el corazón del lector para guardar aquí las viñetas que más te gusten.",
                style = MaterialTheme.typography.bodySmall,
                color = ComicVerse.TextoSecundario,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
            )
        } else {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                items(panels.take(12), key = { it.id }) { panel ->
                    PanelThumb(
                        panel,
                        Modifier
                            .height(140.dp)
                            .aspectRatio(panel.aspectRatio.coerceIn(0.5f, 2f), matchHeightConstraintsFirst = true),
                        onClick = onOpenAlbum
                    )
                }
            }
        }
    }
}

@Composable
private fun PanelThumb(panel: FavoritePanel, modifier: Modifier, onClick: () -> Unit) {
    val glow = ComicVerse.glow(panel.seedColor)
    AsyncImage(
        model = panel.image,
        contentDescription = "Viñeta de ${panel.comicTitle}, página ${panel.page + 1}",
        contentScale = ContentScale.Crop,
        modifier = modifier
            .shadow(8.dp, PanelShape, ambientColor = glow, spotColor = glow)
            .clip(PanelShape)
            .background(ComicVerse.Tarjeta)
            .clickable(role = Role.Button, onClick = onClick)
    )
}

/** Álbum de viñetas favoritas: mosaico y, al tocar una, la viñeta a pantalla completa. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PanelAlbumScreen(
    viewModel: ComicReaderViewModel,
    onBack: () -> Unit,
    album: FavoritePanelsViewModel = hiltViewModel()
) {
    val loaded by album.panels.collectAsState()
    var openId by rememberSaveable { mutableStateOf<Long?>(null) }
    val panels = loaded ?: return

    PanelMessages(album)
    MissingComicPrompt(viewModel)

    val openIndex = panels.indexOfFirst { it.id == openId }
    if (openIndex >= 0) {
        PanelViewer(
            panels = panels,
            initialIndex = openIndex,
            viewModel = viewModel,
            album = album,
            onShown = { openId = it },
            onClose = { openId = null }
        )
        return
    }

    Scaffold(
        containerColor = ComicVerse.Fondo,
        topBar = {
            TopAppBar(
                title = { Text("Viñetas favoritas") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = ComicVerse.Fondo)
            )
        }
    ) { padding ->
        if (panels.isEmpty()) {
            Text(
                "Todavía no hay viñetas. Toca el corazón del lector para guardar la que estás viendo.",
                style = MaterialTheme.typography.bodyMedium,
                color = ComicVerse.TextoSecundario,
                modifier = Modifier.padding(padding).padding(20.dp)
            )
        } else {
            LazyVerticalStaggeredGrid(
                columns = StaggeredGridCells.Adaptive(160.dp),
                modifier = Modifier.padding(padding).fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalItemSpacing = 12.dp
            ) {
                items(panels, key = { it.id }) { panel ->
                    PanelThumb(
                        panel,
                        Modifier.fillMaxWidth().aspectRatio(panel.aspectRatio.coerceIn(0.4f, 3f)),
                        onClick = { openId = panel.id }
                    )
                }
            }
        }
    }
}

@Composable
private fun PanelViewer(
    panels: List<FavoritePanel>,
    initialIndex: Int,
    viewModel: ComicReaderViewModel,
    album: FavoritePanelsViewModel,
    onShown: (Long) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val currentPanels by rememberUpdatedState(panels)
    val pager = rememberPagerState(initialPage = initialIndex) { currentPanels.size }
    var confirmRemove by remember { mutableStateOf(false) }
    var choosingWallpaper by remember { mutableStateOf(false) }
    val library by viewModel.libraryState.collectAsState()

    BackHandler(onBack = onClose)
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.collect { i -> currentPanels.getOrNull(i)?.let { onShown(it.id) } }
    }

    val panel = panels.getOrNull(pager.currentPage.coerceIn(0, panels.lastIndex)) ?: return
    val glow = ComicVerse.glow(panel.seedColor)
    val comic = library.comics.firstOrNull { it.id == panel.comicId }

    Column(
        Modifier
            .fillMaxSize()
            .background(ComicVerse.Fondo)
            .drawBehind {
                listOf(0f, size.height).forEach { y ->
                    drawRect(
                        Brush.radialGradient(
                            listOf(glow.copy(alpha = 0.45f), Color.Transparent),
                            center = Offset(size.width / 2f, y),
                            radius = size.maxDimension * 0.6f
                        )
                    )
                }
            }
            .safeDrawingPadding()
            .padding(12.dp)
    ) {
        Row(
            Modifier.fillMaxWidth().floatingPanel().padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver al álbum", tint = ComicVerse.Texto)
            }
            Column(Modifier.weight(1f)) {
                Text(
                    panel.comicTitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = ComicVerse.Texto,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "Pág. ${panel.page + 1}" + if (comic == null) " · ya no está en la biblioteca" else "",
                    style = MaterialTheme.typography.labelMedium,
                    color = ComicVerse.TextoSecundario
                )
            }
        }
        HorizontalPager(
            state = pager,
            key = { currentPanels.getOrNull(it)?.id ?: it },
            pageSpacing = 16.dp,
            modifier = Modifier.weight(1f).padding(vertical = 12.dp)
        ) { index ->
            currentPanels.getOrNull(index)?.let {
                ZoomableImage(
                    imagePath = it.image.path,
                    contentDescription = "Viñeta de ${it.comicTitle}, página ${it.page + 1}"
                )
            }
        }
        Row(Modifier.fillMaxWidth().floatingPanel().padding(horizontal = 8.dp, vertical = 4.dp)) {
            ControlButton(Icons.Default.Share, "Compartir", { sharePanel(context, panel) }, Modifier.weight(1f))
            ControlButton(Icons.Default.Wallpaper, "Fondo", { choosingWallpaper = true }, Modifier.weight(1f))
            if (comic != null) {
                ControlButton(
                    Icons.AutoMirrored.Filled.MenuBook,
                    "Ver en el cómic",
                    { viewModel.openComicAt(comic, panel.page, panel.panel) },
                    Modifier.weight(1f)
                )
            }
            ControlButton(Icons.Default.DeleteOutline, "Quitar", { confirmRemove = true }, Modifier.weight(1f))
        }
    }

    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text("¿Quitar esta viñeta?") },
            text = { Text("Se borra del álbum. El cómic no cambia.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmRemove = false
                    // Al borrarla se muestra la vecina; si era la única, se vuelve al álbum
                    val next = panels.getOrNull(pager.currentPage + 1) ?: panels.getOrNull(pager.currentPage - 1)
                    if (next == null) onClose() else onShown(next.id)
                    album.remove(panel)
                }) { Text("Quitar") }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text("Cancelar") } }
        )
    }
    if (choosingWallpaper) {
        WallpaperDialog(panel, glow.toArgb(), album, onDismiss = { choosingWallpaper = false })
    }
}

@Composable
private fun WallpaperDialog(
    panel: FavoritePanel,
    glow: Int,
    album: FavoritePanelsViewModel,
    onDismiss: () -> Unit
) {
    var fill by remember { mutableStateOf(false) }
    var target by remember { mutableStateOf(WallpaperTarget.HOME) }
    val preview by produceState<Bitmap?>(null, panel.id, fill) {
        value = album.wallpaperPreview(panel, fill, glow)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Fondo de pantalla") },
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(Modifier.height(260.dp), contentAlignment = Alignment.Center) {
                    val bitmap = preview
                    if (bitmap == null) {
                        CircularProgressIndicator(color = ComicVerse.Fucsia)
                    } else {
                        Image(
                            bitmap.asImageBitmap(),
                            contentDescription = "Vista previa del fondo de pantalla",
                            modifier = Modifier.fillMaxHeight().clip(PanelShape)
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !fill, onClick = { fill = false }, label = { Text("Entera") })
                    FilterChip(selected = fill, onClick = { fill = true }, label = { Text("Llenar pantalla") })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WallpaperTarget.entries.forEach { option ->
                        FilterChip(
                            selected = target == option,
                            onClick = { target = option },
                            label = { Text(option.label) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                album.setWallpaper(panel, fill, glow, target)
                onDismiss()
            }) { Text("Usar de fondo") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

private fun sharePanel(context: Context, panel: FavoritePanel) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", panel.image)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "image/jpeg"
        putExtra(Intent.EXTRA_STREAM, uri)
        // Con ClipData el menú de compartir enseña la miniatura y hereda el permiso de lectura
        clipData = ClipData.newRawUri(null, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, "Compartir viñeta"))
}
