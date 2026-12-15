package com.comicreader.app.ui.viewmodels

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.comicreader.app.core.detection.PanelDetectionEngine
import com.comicreader.app.core.epub.EpubOpener
import com.comicreader.app.core.epub.EpubSession
import com.comicreader.app.core.extractors.ExtractorFactory
import com.comicreader.app.core.extractors.BookMetadataReader
import com.comicreader.app.core.extractors.ComicInfoReader
import com.comicreader.app.core.extractors.toComicInfo
import com.comicreader.app.core.extractors.PageCache
import com.comicreader.app.core.readingmode.ComicInfo
import com.comicreader.app.core.readingmode.ReadingLayout
import com.comicreader.app.core.readingmode.ReadingLayoutDetector
import com.comicreader.app.data.models.*
import com.comicreader.app.data.metadata.MetadataRepository
import com.comicreader.app.data.metadata.MetadataSyncer
import com.comicreader.app.data.metadata.OnlineMetadata
import com.comicreader.app.data.preferences.LibraryLayout
import com.comicreader.app.data.preferences.LibraryPreferences
import com.comicreader.app.data.preferences.AppPreferences
import com.comicreader.app.data.repository.ComicRepository
import com.comicreader.app.data.repository.ImportProgress
import com.comicreader.app.data.repository.LibraryImporter
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.readium.r2.shared.publication.Locator
import java.io.File
import javax.inject.Inject

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
@HiltViewModel
class ComicReaderViewModel @Inject constructor(
    private val repository: ComicRepository,
    private val extractorFactory: ExtractorFactory,
    private val pageCache: PageCache,
    private val panelDetector: PanelDetectionEngine,
    private val epubOpener: EpubOpener,
    private val libraryPreferences: LibraryPreferences,
    private val appPreferences: AppPreferences,
    private val metadataRepository: MetadataRepository,
    private val metadataSyncer: MetadataSyncer,
    private val importer: LibraryImporter
) : ViewModel() {
    
    private val sortOrder = MutableStateFlow(SortOrder.LAST_READ)
    private val searchQuery = MutableStateFlow("")
    
    // Estado de la biblioteca, alimentado por Room
    val libraryState: StateFlow<LibraryState> = combine(
        sortOrder.flatMapLatest { order -> repository.observeComics(order) },
        sortOrder,
        searchQuery,
        libraryPreferences.layout
    ) { comics, order, query, layout ->
        // El mosaico solo tiene sentido si hay portadas de proporciones distintas
        val masonryAvailable = comics.any { it.format == ComicFormat.PDF || it.format == ComicFormat.EPUB }
        LibraryState(
            layout = if (layout == LibraryLayout.MASONRY && !masonryAvailable) LibraryLayout.GRID else layout,
            masonryAvailable = masonryAvailable,
            comics = if (query.isBlank()) comics
                     else comics.filter { it.title.contains(query, ignoreCase = true) },
            isLoading = false,
            internalCopies = comics.count(repository::isInternalCopy),
            searchQuery = query,
            sortOrder = order
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryState(isLoading = true))
    
    // Estado de lectura
    private val _readingState = MutableStateFlow<ReadingState?>(null)
    val readingState: StateFlow<ReadingState?> = _readingState.asStateFlow()
    
    // Configuración de lectura
    private val _readingSettings = MutableStateFlow(ReadingSettings())
    val readingSettings: StateFlow<ReadingSettings> = _readingSettings.asStateFlow()
    
    /** Modo Color Script (se guarda entre sesiones). */
    val colorScript: StateFlow<Boolean> = appPreferences.colorScript
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    fun setColorScript(enabled: Boolean) {
        viewModelScope.launch { appPreferences.setColorScript(enabled) }
    }
    
    // Eventos de UI
    private val _uiEvents = MutableSharedFlow<UiEvent>()
    val uiEvents: SharedFlow<UiEvent> = _uiEvents.asSharedFlow()
    
    private var openJob: Job? = null
    
    // Ficha de metadatos (capa 2)
    private val _details = MutableStateFlow<ComicDetails?>(null)
    val details: StateFlow<ComicDetails?> = _details.asStateFlow()
    
    init {
        // Portadas guardadas antes de que existiera el color por portada
        viewModelScope.launch { repository.backfillCoverColors() }
        // Cómics que aún no se han buscado en Metron/AniList
        metadataSyncer.syncPending()
        
        // Resumen de cada importación de carpeta o de varios archivos
        viewModelScope.launch {
            importer.messages.collect { _uiEvents.emit(UiEvent.ShowMessage(it)) }
        }
        
        // Guarda el progreso de lectura (página y panel) mientras se lee
        viewModelScope.launch {
            _readingState
                .filterNotNull()
                .filter { !it.isLoading && it.pages.isNotEmpty() && it.comic.id != 0L }
                .map { Triple(it.comic.id, it.currentPage, it.currentPanel) }
                .distinctUntilChanged()
                .debounce(PROGRESS_DEBOUNCE_MS)
                .collect { (id, page, panel) -> repository.saveProgress(id, page, panel) }
        }
    }
    
    fun setLibraryLayout(layout: LibraryLayout) {
        viewModelScope.launch { libraryPreferences.setLayout(layout) }
    }
    
    fun setSortOrder(order: SortOrder) {
        sortOrder.value = order
    }
    
    fun setSearchQuery(query: String) {
        searchQuery.value = query
    }
    
    /**
     * Importa un archivo elegido con el selector del sistema y lo abre.
     */
    fun importAndOpen(uri: Uri) {
        viewModelScope.launch {
            repository.importFromUri(uri)
                .onSuccess { comic ->
                    metadataSyncer.enqueue(comic.id)
                    openComic(comic)
                }
                .onFailure { _uiEvents.emit(UiEvent.ShowError(it.message ?: "No se pudo importar")) }
        }
    }
    
    /** Avance de la importación en bloque en curso, o null. */
    val importProgress: StateFlow<ImportProgress?> = importer.progress
    
    /** Importa una carpeta con todas sus subcarpetas. */
    fun importFolder(treeUri: Uri) = importer.importTree(treeUri)
    
    /** Importa varios archivos elegidos a la vez. */
    fun importFiles(uris: List<Uri>) {
        when (uris.size) {
            0 -> Unit
            1 -> importAndOpen(uris.first())
            else -> importer.importDocuments(uris)
        }
    }
    
    /** Importa Descargas (requiere acceso a todos los archivos). */
    fun importDownloads() = importer.importDownloads()
    
    /** Cambia las copias internas por sus originales y libera ese espacio. */
    fun freeInternalCopies() = importer.freeInternalCopies()
    
    fun cancelImport() = importer.cancel()
    
    fun toggleFavorite(comic: Comic) {
        viewModelScope.launch { repository.setFavorite(comic.id, !comic.isFavorite) }
        _details.update { d -> d?.takeIf { it.comic.id == comic.id }?.copy(comic = comic.copy(isFavorite = !comic.isFavorite)) ?: d }
    }
    
    /**
     * Abre la ficha de un cómic: datos de la biblioteca al instante y, en
     * segundo plano, ComicInfo.xml y el tamaño del archivo.
     */
    private var detailsJob: Job? = null
    
    fun showDetails(comic: Comic) {
        _details.value = ComicDetails(comic = comic, isLoading = true)
        detailsJob?.cancel()
        // Datos en línea (Metron/AniList): se actualizan solos si el usuario elige otra coincidencia
        detailsJob = viewModelScope.launch {
            metadataRepository.observe(comic.id).collect { online ->
                _details.update { d -> if (d?.comic?.id == comic.id) d.copy(online = online) else d }
            }
        }
        viewModelScope.launch {
            val file = File(comic.filePath)
            // EPUB y PDF: content.opf o propiedades del documento; cómics: ComicInfo.xml
            val book = if (BookMetadataReader.handles(comic.format)) {
                BookMetadataReader.read(file, comic.format, withFileName = false)?.takeIf { !it.isEmpty || it.description != null }
            } else null
            val info = book?.toComicInfo()
                ?: ComicInfoReader.read(file, comic.format)?.let { ComicInfo.parse(it) }
            val size = runCatching { repository.fileSize(comic) }.getOrDefault(0L)
            _details.update { d ->
                if (d?.comic?.id == comic.id) d.copy(info = info, isbn = book?.isbn, fileSizeBytes = size, isLoading = false) else d
            }
        }
    }
    
    fun hideDetails() {
        detailsJob?.cancel()
        _details.value = null
    }
    
    /** Quita el título de la biblioteca (el archivo original no se borra). */
    fun removeComic(comic: Comic) {
        if (_details.value?.comic?.id == comic.id) _details.value = null
        viewModelScope.launch { repository.remove(comic) }
    }
    
    /** Quita varios títulos de una vez. */
    fun removeComics(ids: Set<Long>) {
        val toRemove = libraryState.value.comics.filter { it.id in ids }
        viewModelScope.launch {
            toRemove.forEach { repository.remove(it) }
            _uiEvents.emit(
                UiEvent.ShowMessage(
                    if (toRemove.size == 1) "1 título quitado de la biblioteca"
                    else "${toRemove.size} títulos quitados de la biblioteca"
                )
            )
        }
    }
    
    /**
     * Abre un cómic de la biblioteca y retoma donde se dejó.
     */
    fun openComic(comic: Comic) {
        openJob?.cancel()
        openJob = viewModelScope.launch {
            val file = File(comic.filePath)
            if (!file.exists()) {
                _uiEvents.emit(UiEvent.ShowError("El archivo ya no existe: ${file.name}"))
                return@launch
            }
            
            if (comic.format == ComicFormat.EPUB) {
                openEpub(comic, file)
                return@launch
            }
            
            val extractor = extractorFactory.getExtractor(comic.format)
            if (extractor == null) {
                _uiEvents.emit(UiEvent.ShowError("No se puede abrir este tipo de archivo"))
                return@launch
            }
            
            _readingState.value = ReadingState(
                comic = comic,
                isLoading = true
            )
            _uiEvents.emit(UiEvent.NavigateToReader)
            
            extractor.extract(file, pageCache.getCacheDir()).collect { result ->
                when (result) {
                    is ExtractionResult.Progress -> {
                        _readingState.update { state ->
                            state?.copy(
                                isLoading = true,
                                error = "Cargando página ${result.current} de ${result.total}"
                            )
                        }
                    }
                    is ExtractionResult.Success -> {
                        // El modo y la dirección se fijan antes de detectar viñetas,
                        // porque el orden de las viñetas depende de la dirección.
                        applyReadingLayout(comic, file, result.pages)
                        
                        val pages = if (_readingSettings.value.autoDetectPanels) {
                            detectPanelsForPages(result.pages)
                        } else {
                            result.pages
                        }
                        
                        if (comic.totalPages != pages.size) {
                            repository.updateTotalPages(comic.id, pages.size)
                        }
                        if (comic.coverPath == null) {
                            pages.firstOrNull()?.let { repository.saveCover(comic.id, it.imagePath) }
                        }
                        
                        val startPage = comic.currentPage.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
                        val startPanel = comic.currentPanel
                            .coerceIn(0, ((pages.getOrNull(startPage)?.panels?.size ?: 1) - 1).coerceAtLeast(0))
                        
                        _readingState.update { state ->
                            state?.copy(
                                isLoading = false,
                                error = null,
                                pages = pages,
                                currentPage = startPage,
                                currentPanel = startPanel,
                                comic = comic.copy(totalPages = pages.size)
                            )
                        }
                    }
                    is ExtractionResult.Error -> {
                        _readingState.update { state ->
                            state?.copy(
                                isLoading = false,
                                error = result.message
                            )
                        }
                        _uiEvents.emit(UiEvent.ShowError(result.message))
                    }
                }
            }
        }
    }
    
    /**
     * Usa el modo y la dirección que el usuario eligió para este cómic; si no
     * eligió, los deduce de ComicInfo.xml y de la forma de las páginas.
     */
    private suspend fun applyReadingLayout(comic: Comic, file: File, pages: List<ComicPage>) {
        val mode: ReadingMode
        val direction: ReadingDirection
        if (comic.readingMode != null && comic.readingDirection != null) {
            mode = comic.readingMode
            direction = comic.readingDirection
        } else {
            val detected = ReadingLayoutDetector.detect(
                comicInfoXml = ComicInfoReader.read(file, comic.format),
                pageSizes = pages.map { it.width to it.height }
            )
            mode = comic.readingMode ?: detected.mode
            direction = comic.readingDirection ?: detected.direction
            when (detected.reason) {
                ReadingLayout.Reason.COMIC_INFO_MANGA ->
                    _uiEvents.emit(UiEvent.ShowMessage("Manga detectado: lectura de derecha a izquierda"))
                ReadingLayout.Reason.COMIC_INFO_WEBTOON, ReadingLayout.Reason.TALL_PAGES ->
                    _uiEvents.emit(UiEvent.ShowMessage("Webtoon detectado: scroll vertical"))
                ReadingLayout.Reason.DEFAULT -> Unit
            }
        }
        _readingSettings.update { it.copy(readingMode = mode, readingDirection = direction) }
    }
    
    /**
     * Abre un EPUB con Readium y pide a la UI que lance el lector EPUB.
     */
    private suspend fun openEpub(comic: Comic, file: File) {
        epubOpener.open(file)
            .onSuccess { publication ->
                val locator = repository.getEpubLocator(comic.id)
                    ?.let { runCatching { Locator.fromJSON(JSONObject(it)) }.getOrNull() }
                EpubSession.set(EpubSession.Opened(comic.id, publication, locator))
                _uiEvents.emit(UiEvent.OpenEpubReader)
            }
            .onFailure {
                _uiEvents.emit(UiEvent.ShowError("No se pudo abrir el EPUB: ${it.message}"))
            }
    }
    
    /**
     * Detecta paneles para todas las páginas
     */
    private suspend fun detectPanelsForPages(pages: List<ComicPage>): List<ComicPage> {
        val direction = _readingSettings.value.readingDirection
        return pages.map { page ->
            when (val result = panelDetector.detect(page.imagePath, page.width, page.height, direction)) {
                is PanelDetectionResult.Success -> page.copy(panels = result.panels)
                else -> page
            }
        }
    }
    
    /**
     * Detecta paneles para una página específica (lazy loading)
     */
    fun detectPanelsForPage(pageIndex: Int) {
        viewModelScope.launch {
            val state = _readingState.value ?: return@launch
            val page = state.pages.getOrNull(pageIndex) ?: return@launch
            
            if (page.panels.isNotEmpty()) return@launch // Ya detectados
            
            val result = panelDetector.detect(
                page.imagePath, page.width, page.height, _readingSettings.value.readingDirection
            )
            if (result is PanelDetectionResult.Success) {
                val updatedPages = state.pages.toMutableList()
                updatedPages[pageIndex] = page.copy(panels = result.panels)
                
                _readingState.update { it?.copy(pages = updatedPages) }
            }
        }
    }
    
    /**
     * Navega a la siguiente página
     */
    fun nextPage() {
        _readingState.update { state ->
            state?.let {
                val nextPage = (it.currentPage + 1).coerceAtMost(it.pages.size - 1)
                it.copy(currentPage = nextPage, currentPanel = 0)
            }
        }
    }
    
    /**
     * Navega a la página anterior
     */
    fun previousPage() {
        _readingState.update { state ->
            state?.let {
                val prevPage = (it.currentPage - 1).coerceAtLeast(0)
                it.copy(currentPage = prevPage, currentPanel = 0)
            }
        }
    }
    
    /**
     * Navega al siguiente panel
     */
    fun nextPanel() {
        _readingState.update { state ->
            state?.let {
                val currentPage = it.pages.getOrNull(it.currentPage) ?: return@let it
                val panelCount = currentPage.panels.size
                
                if (it.currentPanel < panelCount - 1) {
                    // Siguiente panel en la misma página
                    it.copy(currentPanel = it.currentPanel + 1)
                } else if (it.currentPage < it.pages.size - 1) {
                    // Primera panel de la siguiente página
                    it.copy(currentPage = it.currentPage + 1, currentPanel = 0)
                } else {
                    it
                }
            }
        }
    }
    
    /**
     * Navega al panel anterior
     */
    fun previousPanel() {
        _readingState.update { state ->
            state?.let {
                if (it.currentPanel > 0) {
                    // Panel anterior en la misma página
                    it.copy(currentPanel = it.currentPanel - 1)
                } else if (it.currentPage > 0) {
                    // Último panel de la página anterior
                    val prevPage = it.pages.getOrNull(it.currentPage - 1)
                    val lastPanel = (prevPage?.panels?.size ?: 1) - 1
                    it.copy(currentPage = it.currentPage - 1, currentPanel = lastPanel.coerceAtLeast(0))
                } else {
                    it
                }
            }
        }
    }
    
    /**
     * Navega a una página específica
     */
    fun goToPage(pageIndex: Int) {
        _readingState.update { state ->
            state?.let {
                val validIndex = pageIndex.coerceIn(0, it.pages.size - 1)
                it.copy(currentPage = validIndex, currentPanel = 0)
            }
        }
    }
    
    /**
     * Actualiza el modo de lectura
     */
    fun setReadingMode(mode: ReadingMode) {
        _readingSettings.update { it.copy(readingMode = mode) }
        // Recordar la elección para este cómic (prevalece sobre la detección)
        _readingState.value?.comic?.id?.takeIf { it != 0L }?.let { id ->
            viewModelScope.launch { repository.setReadingMode(id, mode) }
        }
    }
    
    /**
     * Actualiza la dirección de lectura
     */
    fun setReadingDirection(direction: ReadingDirection) {
        _readingSettings.update { it.copy(readingDirection = direction) }
        _readingState.value?.comic?.id?.takeIf { it != 0L }?.let { id ->
            viewModelScope.launch { repository.setReadingDirection(id, direction) }
        }
        
        // Re-detectar paneles con nueva dirección
        viewModelScope.launch {
            val state = _readingState.value ?: return@launch
            val updatedPages = detectPanelsForPages(state.pages)
            _readingState.update { it?.copy(pages = updatedPages) }
        }
    }
    
    /**
     * Activa/desactiva detección automática de paneles
     */
    fun setAutoDetectPanels(enabled: Boolean) {
        _readingSettings.update { it.copy(autoDetectPanels = enabled) }
    }
    
    /**
     * Cierra el cómic actual
     */
    fun closeComic() {
        val state = _readingState.value
        openJob?.cancel()
        if (state != null && !state.isLoading && state.comic.id != 0L) {
            // Guardado inmediato al salir, sin esperar al debounce
            viewModelScope.launch {
                repository.saveProgress(state.comic.id, state.currentPage, state.currentPanel)
            }
        }
        _readingState.value = null
    }
    
    /**
     * Limpia la caché
     */
    fun clearCache() {
        viewModelScope.launch {
            pageCache.clearCache()
            _uiEvents.emit(UiEvent.ShowMessage("Caché limpiada"))
        }
    }
    
    private companion object {
        const val PROGRESS_DEBOUNCE_MS = 500L
    }
}
 
/**
 * Datos de la ficha de un cómic.
 */
data class ComicDetails(
    val comic: Comic,
    val info: ComicInfo? = null,
    /** ISBN incrustado en el EPUB/PDF o encontrado en sus páginas. */
    val isbn: String? = null,
    val fileSizeBytes: Long = 0,
    val isLoading: Boolean = false,
    val online: OnlineMetadata? = null
)

/**
 * Estado de la biblioteca
 */
data class LibraryState(
    val comics: List<Comic> = emptyList(),
    val isLoading: Boolean = false,
    val searchQuery: String = "",
    val sortOrder: SortOrder = SortOrder.TITLE,
    val layout: LibraryLayout = LibraryLayout.PILE,
    val masonryAvailable: Boolean = false,
    /** Títulos que aún se leen desde una copia guardada en la app. */
    val internalCopies: Int = 0
)

enum class SortOrder {
    TITLE,
    DATE_ADDED,
    LAST_READ
}

/**
 * Eventos de UI
 */
sealed class UiEvent {
    data class ShowError(val message: String) : UiEvent()
    data class ShowMessage(val message: String) : UiEvent()
    object NavigateToReader : UiEvent()
    object OpenEpubReader : UiEvent()
    object NavigateBack : UiEvent()
}
