package com.comicreader.app.ui.screens

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import java.io.File
import coil.request.ImageRequest
import com.comicreader.app.core.library.LibrarySearch
import com.comicreader.app.core.library.SeriesGrouper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.comicreader.app.data.models.Comic
import com.comicreader.app.data.models.ComicFormat
import com.comicreader.app.data.preferences.LibraryLayout
import com.comicreader.app.data.preferences.LibrarySection
import com.comicreader.app.ui.theme.ComicVerse
import com.comicreader.app.ui.theme.GradientProgressBar
import com.comicreader.app.ui.theme.PrimaryButton
import com.comicreader.app.ui.theme.SingleLineTitle
import com.comicreader.app.ui.theme.bevel
import com.comicreader.app.ui.viewmodels.ComicReaderViewModel
import com.comicreader.app.ui.viewmodels.MetadataViewModel

/** Filtros rápidos de la biblioteca. */
private enum class LibraryFilter(val label: String) {
    ALL("Todos"),
    READING("En curso"),
    FAVORITES("Favoritos"),
    FINISHED("Terminados");

    fun matches(c: Comic): Boolean = when (this) {
        ALL -> true
        READING -> c.readFraction().let { it > 0f && it < 1f }
        FAVORITES -> c.isFavorite
        FINISHED -> c.readFraction() >= 1f
    }
}

internal val SUPPORTED_MIME_TYPES = arrayOf(
    "application/pdf",
    "application/epub+zip",
    "application/x-cbr",
    "application/x-cbz",
    "application/zip",
    "application/x-rar-compressed",
    "image/*"
)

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
    var filter by rememberSaveable { mutableStateOf(LibraryFilter.ALL) }
    val searchIndex by viewModel.searchIndex.collectAsState()
    // Lupa: busca en toda la biblioteca, sin importar la pestaña ni el filtro
    var query by rememberSaveable { mutableStateOf("") }
    val searching = query.isNotBlank()
    val hits by produceState(emptyList<LibrarySearch.Hit<Comic>>(), searchIndex, query) {
        value = withContext(Dispatchers.Default) { LibrarySearch.search(searchIndex, query) { it.title } }
    }
    val importProgress by viewModel.importProgress.collectAsState()

    // Modo selección: marcar títulos para quitarlos de la biblioteca
    var selecting by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf(setOf<Long>()) }
    var formatFilter by rememberSaveable { mutableStateOf(FormatFilter.ALL) }
    var confirmRemove by remember { mutableStateOf(false) }
    val exitSelection = { selecting = false; selected = emptySet() }
    BackHandler(enabled = selecting) { exitSelection() }
    BackHandler(enabled = searching && !selecting) { query = "" }

    details?.let { d ->
        // Capa 2: la ficha se abre sobre la biblioteca
        ComicDetailsSheet(
            details = d,
            onDismiss = viewModel::hideDetails,
            onRead = {
                viewModel.hideDetails()
                viewModel.openComic(d.comic)
            },
            onToggleFavorite = { viewModel.toggleFavorite(d.comic) },
            onDelete = { viewModel.removeComic(d.comic) },
            onSearchData = { metadataViewModel.openSearch(d.comic) }
        )
    }

    val noticeContext = LocalContext.current
    LaunchedEffect(metadataViewModel) {
        metadataViewModel.notice.collect { Toast.makeText(noticeContext, it, Toast.LENGTH_LONG).show() }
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
    
    // Selector de archivos: uno se abre al instante; varios se importan en bloque
    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> -> viewModel.importFiles(uris) }
    // Con acceso a todos los archivos se leen desde su sitio; sin él, se copian
    val withFileAccess = rememberAllFilesAccess()
    val openFile = { withFileAccess { filePickerLauncher.launch(SUPPORTED_MIME_TYPES) } }

    // Selector de carpetas: importa la carpeta y todas sus subcarpetas
    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? -> uri?.let { viewModel.importFolder(it) } }
    val openFolder = { withFileAccess { folderPickerLauncher.launch(null) } }

    // Descargas: el selector no la permite, se lee con acceso a todos los archivos
    val openDownloads = { withFileAccess { granted -> if (granted) viewModel.importDownloads() } }
    val freeCopies = { withFileAccess { granted -> if (granted) viewModel.freeInternalCopies() } }

    // Títulos cuyo archivo se movió: buscarlo, elegirlo a mano o quitarlo
    val searchMoved = { withFileAccess { granted -> if (granted) viewModel.relocateMissing() } }
    MissingComicPrompt(viewModel)

    if (confirmRemove) {
        RemoveTitlesDialog(
            count = selected.size,
            onConfirm = {
                viewModel.removeComics(selected)
                confirmRemove = false
                exitSelection()
            },
            onDismiss = { confirmRemove = false }
        )
    }
    val selectable = remember(libraryState.comics, formatFilter) { libraryState.comics.filter(formatFilter::matches) }

    Scaffold(
        containerColor = ComicVerse.Fondo,
        topBar = {
            if (selecting) {
                val visibleIds = selectable.map { it.id }.toSet()
                val allSelected = visibleIds.isNotEmpty() && selected.containsAll(visibleIds)
                SelectionHeader(
                    selectedCount = selected.size,
                    visibleCount = visibleIds.size,
                    allVisibleSelected = allSelected,
                    formatFilter = formatFilter,
                    onFormatFilter = { formatFilter = it },
                    onToggleAll = { selected = if (allSelected) selected - visibleIds else selected + visibleIds },
                    onRemove = { confirmRemove = true },
                    onClose = exitSelection
                )
            } else {
                Column {
                    LibraryHeader(
                        count = libraryState.countIn(libraryState.section),
                        query = query,
                        onQuery = { query = it },
                        resultCount = hits.size,
                        section = libraryState.section,
                        sectionCounts = LibrarySection.entries.associateWith(libraryState::countIn),
                        onSection = viewModel::setLibrarySection,
                        layout = libraryState.layout,
                        masonryAvailable = libraryState.masonryAvailable,
                        filter = filter,
                        showFilters = libraryState.comics.isNotEmpty(),
                        onFilter = { filter = it },
                        onLayout = viewModel::setLibraryLayout,
                        onAddFiles = openFile,
                        onAddFolder = openFolder,
                        onAddDownloads = openDownloads,
                        onSelect = { selecting = true },
                        internalCopies = libraryState.internalCopies,
                        onFreeCopies = freeCopies,
                        missingCount = libraryState.missingCount,
                        onSearchMoved = searchMoved,
                        onClearCache = viewModel::clearCache,
                        onOpenSettings = onOpenSettings
                    )
                    importProgress?.let { ImportProgressBar(it, onCancel = viewModel::cancelImport) }
                }
            }
        }
    ) { paddingValues ->
        val section = libraryState.section
        val comics = remember(libraryState.comics, filter, section) {
            libraryState.comics.filter { section.matches(it.format) && filter.matches(it) }
        }
        if (searching && !selecting) {
            SearchResults(
                hits = hits,
                query = query,
                onOpen = { viewModel.openComic(it) },
                onDetails = viewModel::showDetails,
                onClear = { query = "" },
                modifier = Modifier.padding(paddingValues).fillMaxSize()
            )
        } else if (selecting) {
            SelectionList(
                comics = selectable,
                selected = selected,
                onToggle = { c -> selected = if (c.id in selected) selected - c.id else selected + c.id },
                modifier = Modifier.padding(paddingValues).fillMaxSize()
            )
        } else if (libraryState.comics.isEmpty()) {
            EmptyLibraryView(
                onOpenFile = openFile,
                onOpenFolder = openFolder,
                modifier = Modifier.padding(paddingValues)
            )
        } else if (comics.isEmpty()) {
            Box(Modifier.padding(paddingValues).fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    when {
                        libraryState.countIn(section) == 0 -> when (section) {
                            LibrarySection.COMICS -> "Aún no hay cómics (CBR, CBZ) en la biblioteca."
                            LibrarySection.EBOOKS -> "Aún no hay ebooks (PDF, EPUB) en la biblioteca."
                            LibrarySection.ALL -> "La biblioteca está vacía."
                        }
                        else -> "No hay ${section.noun(plural = true)} en «${filter.label}»."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = ComicVerse.TextoSecundario
                )
            }
        } else {
            val openComic: (Comic) -> Unit = { viewModel.openComic(it) } // el ViewModel elige el lector
            when (libraryState.layout) {
                LibraryLayout.PILE -> SeriesPiles(
                    comics = comics,
                    onRead = openComic,
                    onDetails = viewModel::showDetails,
                    modifier = Modifier
                        .padding(paddingValues)
                        .fillMaxSize()
                )
                LibraryLayout.GRID -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 120.dp),
                    contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                    modifier = Modifier.padding(paddingValues)
                ) {
                    items(comics, key = { it.id }) { comic ->
                        ComicCard(comic = comic, onClick = { openComic(comic) }, onLongClick = { viewModel.showDetails(comic) })
                    }
                }
                LibraryLayout.LIST -> LazyColumn(
                    contentPadding = PaddingValues(vertical = 8.dp),
                    modifier = Modifier.padding(paddingValues)
                ) {
                    listItems(comics, key = { it.id }) { comic ->
                        ComicListItem(comic = comic, onClick = { openComic(comic) }, onDetails = { viewModel.showDetails(comic) })
                    }
                }
                LibraryLayout.MASONRY -> LazyVerticalStaggeredGrid(
                    columns = StaggeredGridCells.Adaptive(minSize = 120.dp),
                    contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalItemSpacing = 18.dp,
                    modifier = Modifier.padding(paddingValues)
                ) {
                    staggeredItems(comics, key = { it.id }) { comic ->
                        ComicCard(comic = comic, onClick = { openComic(comic) }, onLongClick = { viewModel.showDetails(comic) }, naturalAspect = true)
                    }
                }
            }
        }
    }
}

/**
 * «La pila» separada por series: un estante con una ficha por serie o
 * subcarpeta y, debajo, la pila de la serie elegida. Con una sola serie no
 * hay estante.
 */
@Composable
private fun SeriesPiles(
    comics: List<Comic>,
    onRead: (Comic) -> Unit,
    onDetails: (Comic) -> Unit,
    modifier: Modifier = Modifier
) {
    val groups = remember(comics) {
        SeriesGrouper.group(comics, fileName = { File(it.filePath).name }, folder = { it.folder })
    }
    var selectedKey by rememberSaveable { mutableStateOf<String?>(null) }
    val group = groups.firstOrNull { it.key == selectedKey } ?: groups.first()
    Column(modifier) {
        if (groups.size > 1) {
            SeriesShelf(groups = groups, selectedKey = group.key, onSelect = { selectedKey = it })
        }
        key(group.key) {
            ComicPile(
                comics = group.items,
                onRead = onRead,
                onDetails = onDetails,
                // Se abre en el último que se leyó de la serie
                startId = group.items.filter { it.lastReadTimestamp > 0 }.maxByOrNull { it.lastReadTimestamp }?.id,
                modifier = Modifier.weight(1f).fillMaxWidth()
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LibraryHeader(
    count: Int,
    query: String,
    onQuery: (String) -> Unit,
    resultCount: Int,
    section: LibrarySection,
    sectionCounts: Map<LibrarySection, Int>,
    onSection: (LibrarySection) -> Unit,
    layout: LibraryLayout,
    masonryAvailable: Boolean,
    filter: LibraryFilter,
    showFilters: Boolean,
    onFilter: (LibraryFilter) -> Unit,
    onLayout: (LibraryLayout) -> Unit,
    onAddFiles: () -> Unit,
    onAddFolder: () -> Unit,
    onAddDownloads: () -> Unit,
    onSelect: () -> Unit,
    internalCopies: Int,
    onFreeCopies: () -> Unit,
    missingCount: Int,
    onSearchMoved: () -> Unit,
    onClearCache: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(ComicVerse.Fondo)
            .statusBarsPadding()
            .padding(start = 20.dp, end = 8.dp, top = 8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                SingleLineTitle("Biblioteca", style = MaterialTheme.typography.displaySmall)
                if (showFilters && query.isNotBlank()) {
                    Text(
                        when (resultCount) {
                            0 -> "Sin resultados"
                            1 -> "1 resultado en toda la biblioteca"
                            else -> "$resultCount resultados en toda la biblioteca"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = ComicVerse.TextoSecundario
                    )
                } else if (showFilters) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "$count ${section.noun(plural = count != 1)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = ComicVerse.TextoSecundario
                        )
                        if (missingCount > 0) {
                            Text(
                                " · $missingCount no encontrado${if (missingCount == 1) "" else "s"}",
                                style = MaterialTheme.typography.labelMedium,
                                color = ComicVerse.Fucsia,
                                modifier = Modifier.clickable(onClick = onSearchMoved)
                            )
                        }
                    }
                }
            }
            AddMenu(onAddFiles = onAddFiles, onAddFolder = onAddFolder, onAddDownloads = onAddDownloads)
            LayoutSwitch(current = layout, onSelect = onLayout)
            OverflowMenu(
                current = layout,
                masonryAvailable = masonryAvailable,
                canSelect = showFilters,
                onLayout = onLayout,
                onSelect = onSelect,
                internalCopies = internalCopies,
                onFreeCopies = onFreeCopies,
                missingCount = missingCount,
                onSearchMoved = onSearchMoved,
                onClearCache = onClearCache,
                onOpenSettings = onOpenSettings
            )
        }
        if (showFilters) {
            LibrarySearchField(
                query = query,
                onQuery = onQuery,
                modifier = Modifier.padding(top = 10.dp, end = 12.dp)
            )
        }
        if (showFilters && query.isBlank()) {
            SectionTabs(
                current = section,
                counts = sectionCounts,
                onSelect = onSection,
                modifier = Modifier.padding(top = 10.dp, end = 12.dp)
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(top = 8.dp, bottom = 4.dp, end = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LibraryFilter.entries.forEach { f ->
                    val selected = f == filter
                    FilterChip(
                        selected = selected,
                        onClick = { onFilter(f) },
                        label = { Text(f.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = Color.Transparent,
                            labelColor = ComicVerse.TextoSecundario,
                            selectedContainerColor = ComicVerse.ChipActivo,
                            selectedLabelColor = ComicVerse.Fucsia
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selected,
                            borderColor = ComicVerse.Borde,
                            selectedBorderColor = ComicVerse.Fucsia,
                            borderWidth = 1.5.dp,
                            selectedBorderWidth = 1.5.dp
                        )
                    )
                }
            }
        }
    }
}

/** Nombre de lo que hay en cada sección, para el contador y los avisos. */
private fun LibrarySection.noun(plural: Boolean): String = when (this) {
    LibrarySection.COMICS -> if (plural) "cómics" else "cómic"
    LibrarySection.EBOOKS -> if (plural) "ebooks" else "ebook"
    LibrarySection.ALL -> if (plural) "títulos" else "título"
}

/** Pestañas Cómics / Ebooks / Todo, con cuántos títulos hay en cada una. */
@Composable
private fun SectionTabs(
    current: LibrarySection,
    counts: Map<LibrarySection, Int>,
    onSelect: (LibrarySection) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(bevel(8.dp))
            .background(ComicVerse.Tarjeta)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        LibrarySection.entries.forEach { s ->
            val selected = s == current
            Row(
                Modifier
                    .weight(1f)
                    .height(38.dp)
                    .clip(bevel(6.dp))
                    .background(if (selected) Color(0xFF2E2142) else Color.Transparent)
                    .clickable { onSelect(s) },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    when (s) {
                        LibrarySection.COMICS -> Icons.Default.AutoStories
                        LibrarySection.EBOOKS -> Icons.Default.MenuBook
                        LibrarySection.ALL -> Icons.Default.CollectionsBookmark
                    },
                    contentDescription = null,
                    tint = if (selected) ComicVerse.Fucsia else ComicVerse.TextoSecundario,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    "${s.label} ${counts[s] ?: 0}",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = if (selected) ComicVerse.Texto else ComicVerse.TextoSecundario,
                    maxLines = 1
                )
            }
        }
    }
}

/** Selector Pila / Cuadrícula / Lista, siempre a la vista. */
@Composable
private fun LayoutSwitch(current: LibraryLayout, onSelect: (LibraryLayout) -> Unit) {
    Row(
        Modifier
            .clip(bevel(8.dp))
            .background(ComicVerse.Tarjeta)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        listOf(
            Triple(LibraryLayout.PILE, Icons.Default.Layers, "Vista pila"),
            Triple(LibraryLayout.GRID, Icons.Default.GridView, "Vista cuadrícula"),
            Triple(LibraryLayout.LIST, Icons.AutoMirrored.Filled.ViewList, "Vista lista")
        ).forEach { (layout, icon, label) ->
            val selected = current == layout || (layout == LibraryLayout.GRID && current == LibraryLayout.MASONRY)
            IconButton(
                onClick = { onSelect(layout) },
                modifier = Modifier
                    .size(40.dp)
                    .clip(bevel(6.dp))
                    .background(if (selected) Color(0xFF2E2142) else Color.Transparent)
            ) {
                Icon(
                    icon,
                    contentDescription = label,
                    tint = if (selected) ComicVerse.Fucsia else ComicVerse.TextoSecundario,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun OverflowMenu(
    current: LibraryLayout,
    masonryAvailable: Boolean,
    canSelect: Boolean,
    onLayout: (LibraryLayout) -> Unit,
    onSelect: () -> Unit,
    internalCopies: Int,
    onFreeCopies: () -> Unit,
    missingCount: Int,
    onSearchMoved: () -> Unit,
    onClearCache: () -> Unit,
    onOpenSettings: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(Icons.Default.MoreVert, contentDescription = "Más opciones")
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            if (canSelect) {
                DropdownMenuItem(
                    text = { Text("Seleccionar y quitar títulos") },
                    leadingIcon = { Icon(Icons.Default.Checklist, contentDescription = null) },
                    onClick = { onSelect(); expanded = false }
                )
            }
            if (internalCopies > 0) {
                DropdownMenuItem(
                    text = { Text("Liberar copias internas ($internalCopies)") },
                    leadingIcon = { Icon(Icons.Default.CleaningServices, contentDescription = null) },
                    onClick = { onFreeCopies(); expanded = false }
                )
            }
            if (missingCount > 0) {
                DropdownMenuItem(
                    text = { Text("Buscar títulos movidos ($missingCount)") },
                    leadingIcon = { Icon(Icons.Default.ManageSearch, contentDescription = null) },
                    onClick = { onSearchMoved(); expanded = false }
                )
            }
            if (masonryAvailable) {
                DropdownMenuItem(
                    text = { Text("Mosaico (tamaños reales)") },
                    leadingIcon = { Icon(Icons.Default.Dashboard, contentDescription = null) },
                    trailingIcon = {
                        if (current == LibraryLayout.MASONRY) Icon(Icons.Default.Check, contentDescription = null)
                    },
                    onClick = { onLayout(LibraryLayout.MASONRY); expanded = false }
                )
            }
            DropdownMenuItem(
                text = { Text("Limpiar caché") },
                leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null) },
                onClick = { onClearCache(); expanded = false }
            )
        }
    }
}

@Composable
fun EmptyLibraryView(
    onOpenFile: () -> Unit,
    onOpenFolder: () -> Unit,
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
                tint = ComicVerse.Fucsia.copy(alpha = 0.6f)
            )
            
            Text(
                "Tu biblioteca está vacía",
                style = MaterialTheme.typography.headlineMedium
            )
            
            Text(
                "Abre archivos o agrega una carpeta para comenzar a leer",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
            )
            
            Spacer(modifier = Modifier.height(8.dp))
            
            EmptyLibraryActions(onAddFiles = onOpenFile, onAddFolder = onOpenFolder)
            
            Spacer(modifier = Modifier.height(24.dp))
            
            Text(
                "Formatos soportados:",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
            )
            
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("CBR", "CBZ", "PDF", "EPUB", "ZIP", "RAR", "JPG").forEach { format ->
                    Text(
                        format,
                        style = MaterialTheme.typography.labelMedium,
                        color = ComicVerse.Texto,
                        modifier = Modifier
                            .clip(bevel(6.dp))
                            .background(ComicVerse.Tarjeta)
                            .padding(horizontal = 8.dp, vertical = 5.dp)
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
    val glow = ComicVerse.glow(comic.coverSeedColor)
    val coverShape = RoundedCornerShape(4.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Portada sin bordes, con una sombra del color de la propia portada
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (showNatural) Modifier else Modifier.aspectRatio(COVER_ASPECT))
                .shadow(14.dp, coverShape, ambientColor = glow, spotColor = glow)
                .clip(coverShape)
                .background(ComicVerse.Tarjeta)
        ) {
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
                Box(
                    modifier = Modifier.fillMaxSize().padding(16.dp),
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
                        tint = glow
                    )
                }
            }
            if (comic.isFavorite) {
                Icon(
                    Icons.Default.Favorite,
                    contentDescription = "Favorito",
                    tint = ComicVerse.Fucsia,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(20.dp)
                )
            }
            MissingOverlay(comic)
        }

        val fraction = comic.readFraction()
        if (fraction > 0f) GradientProgressBar(fraction, height = 3.dp)
        Text(
            comic.title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            if (fraction > 0f && fraction < 1f && comic.format != ComicFormat.EPUB)
                "${comic.format.name} · ${comic.currentPage + 1}/${comic.totalPages}"
            else comic.format.name,
            style = MaterialTheme.typography.labelSmall,
            color = ComicVerse.TextoSecundario
        )
    }
}

/** Proporción estándar de portada de cómic (ancho:alto = 2:3). */
private const val COVER_ASPECT = 2f / 3f

@Composable
@OptIn(ExperimentalFoundationApi::class)
fun ComicListItem(
    comic: Comic,
    onClick: () -> Unit,
    onDetails: () -> Unit = {},
    /** Línea extra bajo el título; en la búsqueda dice dónde coincidió. */
    note: String? = null
) {
    ListItem(
        modifier = Modifier.combinedClickable(onClick = onClick, onLongClick = onDetails),
        colors = ListItemDefaults.colors(containerColor = ComicVerse.Fondo),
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
                        tint = ComicVerse.Fucsia
                    )
                }
                MissingOverlay(comic, compact = true)
            }
        },
        headlineContent = {
            Text(comic.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
        },
        supportingContent = {
            Column {
                note?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.labelMedium,
                        color = ComicVerse.Fucsia,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(bottom = 2.dp)
                    )
                }
                Text(
                    if (comic.totalPages > 0 && comic.currentPage > 0)
                        "${comic.format.name} · ${comic.currentPage + 1}/${comic.totalPages}"
                    else comic.format.name,
                    style = MaterialTheme.typography.labelSmall
                )
                if (comic.readFraction() > 0f) {
                    GradientProgressBar(comic.readFraction(), Modifier.padding(top = 6.dp), height = 3.dp)
                }
            }
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (comic.isFavorite) {
                    Icon(Icons.Default.Favorite, contentDescription = "Favorito", tint = ComicVerse.Fucsia)
                }
                IconButton(onClick = onDetails) {
                    Icon(Icons.Default.Info, contentDescription = "Detalles")
                }
            }
        }
    )
}
