package com.comicreader.app.ui.viewmodels

import android.graphics.RectF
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
import com.comicreader.app.core.library.LibrarySearch
import com.comicreader.app.core.library.SeriesGrouper
import com.comicreader.app.core.reader.GuidedNavigation
import com.comicreader.app.core.readingmode.ComicInfo
import com.comicreader.app.core.readingmode.ReadingLayout
import com.comicreader.app.core.readingmode.ReadingLayoutDetector
import com.comicreader.app.data.models.*
import com.comicreader.app.data.metadata.MetadataRepository
import com.comicreader.app.data.metadata.MetadataSyncer
import com.comicreader.app.data.metadata.LookupStatus
import com.comicreader.app.data.metadata.OnlineMetadata
import com.comicreader.app.data.preferences.LibraryLayout
import com.comicreader.app.data.preferences.LibrarySection
import com.comicreader.app.data.preferences.LibraryPreferences
import com.comicreader.app.data.preferences.AppPreferences
import com.comicreader.app.data.repository.ComicRepository
import com.comicreader.app.data.repository.ImportProgress
import com.comicreader.app.data.repository.LibraryImporter
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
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
    
    // Estado de la biblioteca, alimentado por Room
    val libraryState: StateFlow<LibraryState> = combine(
        sortOrder.flatMapLatest { order -> repository.observeComics(order) },
        sortOrder,
        libraryPreferences.layout,
        libraryPreferences.section
    ) { comics, order, layout, section ->
        // El mosaico solo tiene sentido si hay portadas de proporciones distintas
        val masonryAvailable = comics.any { it.format == ComicFormat.PDF || it.format == ComicFormat.EPUB }
        LibraryState(
            layout = if (layout == LibraryLayout.MASONRY && !masonryAvailable) LibraryLayout.GRID else layout,
            masonryAvailable = masonryAvailable,
            comics = comics,
            isLoading = false,
            internalCopies = comics.count(repository::isInternalCopy),
            missingCount = comics.count { it.isMissing },
            section = section,
            ebookCount = comics.count { it.format.isEbook },
            sortOrder = order
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryState(isLoading = true))
    
    /**
     * Lo que se busca de cada título con la lupa de la biblioteca: el título,
     * el archivo, la carpeta y, si ya se encontraron en línea, serie, autores,
     * editorial, año y géneros.
     */
    val searchIndex: StateFlow<List<LibrarySearch.Entry<Comic>>> = combine(
        libraryState.map { it.comics }.distinctUntilChanged(),
        metadataRepository.observeAll()
    ) { comics, metadata ->
        val byId = metadata.associateBy { it.comicId }
        comics.map { comic -> LibrarySearch.entry(comic, searchFields(comic, byId[comic.id])) }
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private fun searchFields(comic: Comic, online: OnlineMetadata?): Map<LibrarySearch.Field, String?> {
        val file = File(comic.filePath)
        val folder = comic.folder?.let { SeriesGrouper.folderSeriesName(File(it).name) }
        val usable = online?.takeIf { it.status == LookupStatus.MATCHED || it.status == LookupStatus.CONFIRMED }
        return mapOf(
            LibrarySearch.Field.TITLE to comic.title,
            LibrarySearch.Field.FILE to file.nameWithoutExtension.takeIf { it != comic.title },
            LibrarySearch.Field.FOLDER to folder,
            LibrarySearch.Field.SERIES to listOfNotNull(usable?.series, usable?.title?.takeIf { it != comic.title })
                .distinct().joinToString(" · ").ifEmpty { null },
            LibrarySearch.Field.WRITER to usable?.writers,
            LibrarySearch.Field.ARTIST to usable?.artists,
            LibrarySearch.Field.PUBLISHER to usable?.publisher,
            LibrarySearch.Field.YEAR to usable?.year?.toString(),
            LibrarySearch.Field.GENRE to usable?.genres,
            LibrarySearch.Field.FORMAT to comic.format.name
        )
    }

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

    /** Lectura guiada: oscurecer lo que queda fuera de la viñeta actual. */
    val panelSpotlight: StateFlow<Boolean> = appPreferences.panelSpotlight
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    fun setPanelSpotlight(enabled: Boolean) {
        viewModelScope.launch { appPreferences.setPanelSpotlight(enabled) }
    }

    /** Páginas cuya detección de viñetas está en marcha. */
    private val detecting = mutableSetOf<Int>()

    /** Cambia al cambiar la dirección: descarta detecciones hechas con la anterior. */
    private var detectionGeneration = 0
    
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
        // Huella de los títulos guardados antes de la v10 (para encontrarlos si se mueven)
        viewModelScope.launch {
            repository.backfillFingerprints()
            // Si al abrir la app hay títulos que no están en su sitio, se buscan una vez en silencio
            val state = libraryState.first { !it.isLoading }
            if (state.missingCount > 0 && repository.hasAllFilesAccess()) importer.relocateMissing(quiet = true)
            // Después, se suman los archivos nuevos de las carpetas de la biblioteca
            if (appPreferences.onboardingDone.first()) importer.scanLibraryFolders()
        }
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
                .filter { !it.isLoading && !it.isVisit && it.pages.isNotEmpty() && it.comic.id != 0L }
                .map {
                    // «Última viñeta» aún sin resolver: se guarda la primera
                    val panel = if (it.currentPanel == GuidedNavigation.LAST) 0 else it.currentPanel
                    Triple(it.comic.id, it.currentPage, panel)
                }
                .distinctUntilChanged()
                .debounce(PROGRESS_DEBOUNCE_MS)
                .collect { (id, page, panel) -> repository.saveProgress(id, page, panel) }
        }
    }
    
    fun setLibraryLayout(layout: LibraryLayout) {
        viewModelScope.launch { libraryPreferences.setLayout(layout) }
    }
    
    fun setLibrarySection(section: LibrarySection) {
        viewModelScope.launch { libraryPreferences.setSection(section) }
    }

    fun setSortOrder(order: SortOrder) {
        sortOrder.value = order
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
    
    /** Varios o un solo archivo, sin abrirlo (asistente inicial). */
    fun importFilesQuietly(uris: List<Uri>) {
        if (uris.isNotEmpty()) importer.importDocuments(uris)
    }

    /** Importa Descargas (requiere acceso a todos los archivos). */
    fun importDownloads() = importer.importDownloads()
    
    /** Cambia las copias internas por sus originales y libera ese espacio. */
    fun freeInternalCopies() = importer.freeInternalCopies()
    
    fun cancelImport() = importer.cancel()

    // ---- Archivos movidos ----

    private val _missingComic = MutableStateFlow<Comic?>(null)
    /** Título que se intentó abrir y cuyo archivo no está en su sitio. */
    val missingComic: StateFlow<Comic?> = _missingComic.asStateFlow()

    fun dismissMissing() {
        _missingComic.value = null
    }

    /** Busca en todo el teléfono los títulos que se movieron. */
    fun relocateMissing() {
        _missingComic.value = null
        importer.relocateMissing()
    }

    /** Vincula el título perdido con el archivo elegido a mano y lo abre. */
    fun relinkMissing(comic: Comic, uri: Uri) {
        _missingComic.value = null
        viewModelScope.launch {
            repository.relinkFromUri(comic.id, uri)
                .onSuccess { relinked ->
                    _uiEvents.emit(UiEvent.ShowMessage("«${comic.title}» vuelve a estar en la biblioteca"))
                    openComic(relinked.copy(isMissing = false))
                }
                .onFailure { _uiEvents.emit(UiEvent.ShowError(it.message ?: "No se pudo vincular el archivo")) }
        }
    }
    
    /** Quita el título de «Seguir leyendo»; conserva su página y vuelve al leerlo otra vez. */
    fun dismissFromContinueReading(comic: Comic) {
        viewModelScope.launch { repository.dismissFromContinueReading(comic.id) }
    }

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
    fun openComic(comic: Comic) = open(comic, isVisit = false)
    
    /**
     * Abre un cómic en una viñeta del álbum. Es solo una visita: el progreso de
     * lectura guardado no cambia, aunque se pasen páginas.
     */
    fun openComicAt(comic: Comic, page: Int, panel: Int) =
        open(comic.copy(currentPage = page, currentPanel = panel), isVisit = true)
    
    private fun open(comic: Comic, isVisit: Boolean) {
        openJob?.cancel()
        openJob = viewModelScope.launch {
            val file = File(comic.filePath)
            if (!file.exists()) {
                // Se movió, se renombró o la SD no está: se ofrece buscarlo o elegirlo
                _missingComic.value = comic.copy(isMissing = true)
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
                isLoading = true,
                isVisit = isVisit
            )
            _uiEvents.emit(UiEvent.NavigateToReader)
            if (isVisit) _uiEvents.emit(UiEvent.ShowMessage("Vista desde el álbum: tu progreso no cambia"))
            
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
                        // Las viñetas se detectan después, página a página y solo
                        // en la lectura guiada (ensurePanels), para abrir rápido.
                        applyReadingLayout(comic, file, result.pages)
                        detecting.clear()
                        detectionGeneration++
                        val pages = result.pages
                        
                        if (comic.totalPages != pages.size) {
                            repository.updateTotalPages(comic.id, pages.size)
                        }
                        if (comic.coverPath == null) {
                            pages.firstOrNull()?.let { repository.saveCover(comic.id, it.imagePath) }
                        }
                        
                        val startPage = comic.currentPage.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
                        // Se ajusta al número real de viñetas cuando se detectan
                        val startPanel = comic.currentPanel.coerceAtLeast(0)
                        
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
     * Lectura guiada: detecta las viñetas de [pageIndex] y de sus vecinas si aún
     * no se han detectado, para que el paso de página no tenga que esperar.
     */
    fun ensurePanels(pageIndex: Int) {
        for (index in listOf(pageIndex, pageIndex + 1, pageIndex - 1)) detectPanelsForPage(index)
    }
    
    /**
     * Detecta las viñetas de una página (una vez). Si falla, la página cuenta
     * como una sola viñeta.
     */
    fun detectPanelsForPage(pageIndex: Int) {
        val state = _readingState.value ?: return
        if (!_readingSettings.value.autoDetectPanels) return
        val page = state.pages.getOrNull(pageIndex) ?: return
        if (page.panels.isNotEmpty() || !detecting.add(pageIndex)) return
        val generation = detectionGeneration
        val direction = _readingSettings.value.readingDirection
        
        viewModelScope.launch {
            val result = try {
                panelDetector.detect(page.imagePath, page.width, page.height, direction)
            } finally {
                detecting.remove(pageIndex)
            }
            if (generation != detectionGeneration) return@launch
            val panels = (result as? PanelDetectionResult.Success)?.panels?.takeIf { it.isNotEmpty() }
                ?: listOf(Panel(0, RectF(0f, 0f, page.width.toFloat(), page.height.toFloat()), 0, 0f))
            _readingState.update { current ->
                current ?: return@update null
                if (current.pages.getOrNull(pageIndex)?.imagePath != page.imagePath) return@update current
                val pages = current.pages.toMutableList()
                pages[pageIndex] = pages[pageIndex].copy(panels = panels)
                current.copy(
                    pages = pages,
                    currentPanel = if (current.currentPage == pageIndex) {
                        GuidedNavigation.resolve(current.currentPanel, panels.size)
                    } else current.currentPanel
                )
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
    
    /** Viñetas de una página, o null si aún no se han detectado. */
    private fun ReadingState.panelCount(page: Int): Int? =
        pages.getOrNull(page)?.panels?.size?.takeIf { it > 0 }
    
    /**
     * Navega a la siguiente viñeta (o a la primera de la página siguiente)
     */
    fun nextPanel() {
        _readingState.update { state ->
            state?.let {
                val pos = GuidedNavigation.next(
                    GuidedNavigation.Position(it.currentPage, it.currentPanel),
                    it.pages.size
                ) { page -> it.panelCount(page) }
                it.copy(currentPage = pos.page, currentPanel = pos.panel)
            }
        }
    }
    
    /**
     * Navega a la viñeta anterior (o a la última de la página anterior)
     */
    fun previousPanel() {
        _readingState.update { state ->
            state?.let {
                val pos = GuidedNavigation.previous(
                    GuidedNavigation.Position(it.currentPage, it.currentPanel)
                ) { page -> it.panelCount(page) }
                it.copy(currentPage = pos.page, currentPanel = pos.panel)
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
                // Misma página (el paginador avisa al asentarse): conserva la viñeta
                if (validIndex == it.currentPage) it
                else it.copy(currentPage = validIndex, currentPanel = 0)
            }
        }
    }
    
    /**
     * Vuelve al principio del cómic: primera página y, en lectura guiada, su
     * primera viñeta (aunque ya se esté en la primera página).
     */
    fun goToStart() {
        _readingState.update { it?.copy(currentPage = 0, currentPanel = 0) }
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
        
        // El orden de las viñetas depende de la dirección: se vuelven a detectar
        // (bajo demanda) con la nueva
        detectionGeneration++
        detecting.clear()
        _readingState.update { state ->
            state?.copy(pages = state.pages.map { it.copy(panels = emptyList()) })
        }
    }
    
    /**
     * Activa/desactiva detección automática de paneles
     */
    fun setAutoDetectPanels(enabled: Boolean) {
        _readingSettings.update { it.copy(autoDetectPanels = enabled) }
        if (!enabled) {
            // Sin detección, la lectura guiada muestra páginas enteras
            detectionGeneration++
            detecting.clear()
            _readingState.update { state ->
                state?.copy(
                    pages = state.pages.map { it.copy(panels = emptyList()) },
                    currentPanel = 0
                )
            }
        }
    }
    
    /**
     * Cierra el cómic actual
     */
    fun closeComic() {
        val state = _readingState.value
        openJob?.cancel()
        if (state != null && !state.isLoading && !state.isVisit && state.comic.id != 0L) {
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
    val sortOrder: SortOrder = SortOrder.TITLE,
    val layout: LibraryLayout = LibraryLayout.PILE,
    val masonryAvailable: Boolean = false,
    /** Títulos que aún se leen desde una copia guardada en la app. */
    val internalCopies: Int = 0,
    /** Títulos cuyo archivo no está donde se guardó. */
    val missingCount: Int = 0,
    /** Sección elegida: cómics, ebooks o todo. */
    val section: LibrarySection = LibrarySection.COMICS,
    /** Cuántos títulos de toda la biblioteca son ebooks (PDF/EPUB). */
    val ebookCount: Int = 0
) {
    val comicCount: Int get() = comics.size - ebookCount

    fun countIn(section: LibrarySection): Int = when (section) {
        LibrarySection.COMICS -> comicCount
        LibrarySection.EBOOKS -> ebookCount
        LibrarySection.ALL -> comics.size
    }
}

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
