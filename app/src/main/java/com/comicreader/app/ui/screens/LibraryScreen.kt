package com.comicreader.app.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.items as listItems
import androidx.compose.foundation.lazy.staggeredgrid.items as staggeredItems
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.comicreader.app.data.models.Comic
import com.comicreader.app.data.models.ComicFormat
import com.comicreader.app.data.preferences.LibraryLayout
import com.comicreader.app.ui.theme.CoverTheme
import com.comicreader.app.ui.viewmodels.ComicReaderViewModel
import com.comicreader.app.ui.viewmodels.MetadataViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    viewModel: ComicReaderViewModel,
    metadataViewModel: MetadataViewModel,
    onNavigateToReader: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val libraryState by viewModel.libraryState.collectAsState()
    val details by viewModel.details.collectAsState()
    val search by metadataViewModel.search.collectAsState()
    val metronUser by metadataViewModel.metronUser.collectAsState()
    
    details?.let { d ->
        // Capa 2: la ficha se abre sobre la biblioteca, con los colores de la portada
        CoverTheme(d.comic.coverSeedColor) {
            ComicDetailsSheet(
                details = d,
                onDismiss = viewModel::hideDetails,
                onRead = {
                    viewModel.hideDetails()
                    viewModel.openComic(d.comic)
                },
                onToggleFavorite = { viewModel.toggleFavorite(d.comic) },
                onDelete = { viewModel.deleteComic(d.comic) },
                onSearchData = { metadataViewModel.openSearch(d.comic) }
            )
        }
    }

    search?.let { s ->
        MetadataSearchDialog(
            state = s,
            metronConnected = metronUser != null,
            onSourceChange = metadataViewModel::setSource,
            onQueryChange = metadataViewModel::setQuery,
            onSearch = metadataViewModel::runSearch,
            onChoose = metadataViewModel::choose,
            onDismiss = metadataViewModel::closeSearch
        )
    }
    
    // Selector de archivos
    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        // La importación (copia a la biblioteca interna + registro en Room) la hace
        // el ViewModel, que navega al lector cuando el cómic está listo.
        uri?.let { viewModel.importAndOpen(it) }
    }
    
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Biblioteca de Cómics") },
                actions = {
                    IconButton(onClick = {
                        // Abrir selector de archivos
                        filePickerLauncher.launch(
                            arrayOf(
                                "application/pdf",
                                "application/epub+zip",
                                "application/x-cbr",
                                "application/x-cbz",
                                "application/zip",
                                "application/x-rar-compressed",
                                "image/*"
                            )
                        )
                    }) {
                        Icon(Icons.Default.Add, contentDescription = "Añadir cómic")
                    }
                    LayoutMenu(
                        current = libraryState.layout,
                        masonryAvailable = libraryState.masonryAvailable,
                        onSelect = viewModel::setLibraryLayout
                    )
                    IconButton(onClick = { viewModel.clearCache() }) {
                        Icon(Icons.Default.Delete, contentDescription = "Limpiar caché")
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Default.Settings, contentDescription = "Ajustes")
                    }
                }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    filePickerLauncher.launch(
                        arrayOf(
                            "application/pdf",
                            "application/epub+zip",
                            "application/x-cbr",
                            "application/x-cbz",
                            "application/zip",
                            "application/x-rar-compressed",
                            "image/*"
                        )
                    )
                },
                icon = { Icon(Icons.Default.FolderOpen, contentDescription = null) },
                text = { Text("Abrir archivo") }
            )
        }
    ) { paddingValues ->
        if (libraryState.comics.isEmpty()) {
            EmptyLibraryView(
                onOpenFile = {
                    filePickerLauncher.launch(
                        arrayOf(
                            "application/pdf",
                            "application/epub+zip",
                            "application/x-cbr",
                            "application/x-cbz",
                            "application/zip",
                            "application/x-rar-compressed",
                            "image/*"
                        )
                    )
                },
                modifier = Modifier.padding(paddingValues)
            )
        } else {
            val openComic: (Comic) -> Unit = { viewModel.openComic(it) } // el ViewModel elige el lector
            when (libraryState.layout) {
                LibraryLayout.GRID -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 120.dp),
                    contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(paddingValues)
                ) {
                    items(libraryState.comics, key = { it.id }) { comic ->
                        CoverTheme(comic.coverSeedColor) {
                            ComicCard(comic = comic, onClick = { openComic(comic) }, onLongClick = { viewModel.showDetails(comic) })
                        }
                    }
                }
                LibraryLayout.LIST -> LazyColumn(
                    contentPadding = PaddingValues(vertical = 8.dp),
                    modifier = Modifier.padding(paddingValues)
                ) {
                    listItems(libraryState.comics, key = { it.id }) { comic ->
                        CoverTheme(comic.coverSeedColor) {
                            ComicListItem(comic = comic, onClick = { openComic(comic) }, onDetails = { viewModel.showDetails(comic) })
                        }
                    }
                }
                LibraryLayout.MASONRY -> LazyVerticalStaggeredGrid(
                    columns = StaggeredGridCells.Adaptive(minSize = 120.dp),
                    contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalItemSpacing = 12.dp,
                    modifier = Modifier.padding(paddingValues)
                ) {
                    staggeredItems(libraryState.comics, key = { it.id }) { comic ->
                        CoverTheme(comic.coverSeedColor) {
                            ComicCard(comic = comic, onClick = { openComic(comic) }, onLongClick = { viewModel.showDetails(comic) }, naturalAspect = true)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LayoutMenu(
    current: LibraryLayout,
    masonryAvailable: Boolean,
    onSelect: (LibraryLayout) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(
                when (current) {
                    LibraryLayout.GRID -> Icons.Default.GridView
                    LibraryLayout.LIST -> Icons.AutoMirrored.Filled.ViewList
                    LibraryLayout.MASONRY -> Icons.Default.Dashboard
                },
                contentDescription = "Cambiar vista"
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            val options = buildList {
                add(LibraryLayout.GRID to "Cuadrícula")
                add(LibraryLayout.LIST to "Lista")
                if (masonryAvailable) add(LibraryLayout.MASONRY to "Mosaico (tamaños reales)")
            }
            options.forEach { (layout, label) ->
                DropdownMenuItem(
                    text = { Text(label) },
                    onClick = {
                        onSelect(layout)
                        expanded = false
                    },
                    trailingIcon = {
                        if (layout == current) Icon(Icons.Default.Check, contentDescription = null)
                    }
                )
            }
        }
    }
}

@Composable
fun EmptyLibraryView(
    onOpenFile: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Icon(
                Icons.Default.MenuBook,
                contentDescription = null,
                modifier = Modifier.size(96.dp),
                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
            )
            
            Text(
                "Tu biblioteca está vacía",
                style = MaterialTheme.typography.headlineSmall
            )
            
            Text(
                "Abre un archivo para comenzar a leer",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
            )
            
            Spacer(modifier = Modifier.height(8.dp))
            
            Button(onClick = onOpenFile) {
                Icon(Icons.Default.FolderOpen, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Abrir archivo")
            }
            
            Spacer(modifier = Modifier.height(24.dp))
            
            Text(
                "Formatos soportados:",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
            )
            
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("CBR", "CBZ", "PDF", "EPUB", "ZIP", "RAR", "JPG").forEach { format ->
                    SuggestionChip(
                        onClick = { },
                        label = { Text(format) }
                    )
                }
            }
        }
    }
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
fun ComicCard(
    comic: Comic,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {},
    /** true en el mosaico: la portada conserva su proporción real. */
    naturalAspect: Boolean = false
) {
    val showNatural = naturalAspect && comic.coverPath != null
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (showNatural) Modifier else Modifier.aspectRatio(COVER_ASPECT))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        shape = RoundedCornerShape(12.dp)
    ) {
        Box {
            // Portada
            if (comic.coverPath != null) {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data(comic.coverPath)
                        .crossfade(true)
                        .build(),
                    contentDescription = comic.title,
                    contentScale = if (showNatural) ContentScale.FillWidth else ContentScale.Crop,
                    modifier = if (showNatural) Modifier.fillMaxWidth() else Modifier.fillMaxSize()
                )
            } else {
                // Placeholder
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        when (comic.format) {
                            ComicFormat.PDF -> Icons.Default.PictureAsPdf
                            ComicFormat.EPUB -> Icons.Default.Book
                            else -> Icons.Default.MenuBook
                        },
                        contentDescription = null,
                        modifier = Modifier.size(48.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
            
            // Información en la parte inferior
            // Franja con el color de la portada (Material You por cómic)
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.94f),
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(8.dp)
                ) {
                    Text(
                        comic.title,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            comic.format.name,
                            style = MaterialTheme.typography.labelSmall,
                            color = LocalContentColor.current.copy(alpha = 0.7f)
                        )
                        
                        if (comic.currentPage > 0) {
                            Text(
                                "${comic.currentPage + 1}/${comic.totalPages}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    
                    // Barra de progreso
                    if (comic.totalPages > 0 && comic.currentPage > 0) {
                        LinearProgressIndicator(
                            progress = { comic.currentPage.toFloat() / comic.totalPages },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp)
                                .clip(RoundedCornerShape(2.dp)),
                        )
                    }
                }
            }
            
            // Badge de favorito
            if (comic.isFavorite) {
                Icon(
                    Icons.Default.Favorite,
                    contentDescription = "Favorito",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(24.dp)
                )
            }
        }
    }
}

/** Proporción estándar de portada de cómic (ancho:alto = 2:3). */
private const val COVER_ASPECT = 2f / 3f

@Composable
@OptIn(ExperimentalFoundationApi::class)
fun ComicListItem(
    comic: Comic,
    onClick: () -> Unit,
    onDetails: () -> Unit = {}
) {
    ListItem(
        modifier = Modifier.combinedClickable(onClick = onClick, onLongClick = onDetails),
        leadingContent = {
            Box(
                modifier = Modifier
                    .width(48.dp)
                    .aspectRatio(COVER_ASPECT)
                    .clip(RoundedCornerShape(4.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (comic.coverPath != null) {
                    AsyncImage(
                        model = comic.coverPath,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        if (comic.format == ComicFormat.PDF) Icons.Default.PictureAsPdf else Icons.Default.Book,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        },
        headlineContent = {
            Text(comic.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
        },
        supportingContent = {
            Column {
                Text(
                    if (comic.totalPages > 0 && comic.currentPage > 0)
                        "${comic.format.name} · ${comic.currentPage + 1}/${comic.totalPages}"
                    else comic.format.name,
                    style = MaterialTheme.typography.labelSmall
                )
                if (comic.totalPages > 0 && comic.currentPage > 0) {
                    LinearProgressIndicator(
                        progress = { comic.currentPage.toFloat() / comic.totalPages },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp)
                            .clip(RoundedCornerShape(2.dp))
                    )
                }
            }
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (comic.isFavorite) {
                    Icon(Icons.Default.Favorite, contentDescription = "Favorito", tint = MaterialTheme.colorScheme.error)
                }
                IconButton(onClick = onDetails) {
                    Icon(Icons.Default.Info, contentDescription = "Detalles")
                }
            }
        }
    )
}
