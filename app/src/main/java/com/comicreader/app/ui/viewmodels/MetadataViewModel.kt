package com.comicreader.app.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.comicreader.app.core.extractors.BookMetadataReader
import com.comicreader.app.core.extractors.ComicInfoReader
import com.comicreader.app.core.readingmode.ComicInfo
import com.comicreader.app.data.metadata.LookupStatus
import com.comicreader.app.data.metadata.MetadataCandidate
import com.comicreader.app.data.metadata.MetadataRepository
import com.comicreader.app.data.metadata.MetadataSource
import com.comicreader.app.data.metadata.MetadataSyncer
import com.comicreader.app.data.metadata.QuerySuggestion
import com.comicreader.app.data.models.Comic
import com.comicreader.app.data.preferences.AppPreferences
import com.comicreader.app.data.remote.CredentialStore
import com.comicreader.app.data.remote.MetronCredentials
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

/** Estado del diálogo «Buscar datos». */
data class MetadataSearchState(
    val comic: Comic,
    val source: MetadataSource,
    val query: String,
    val results: List<MetadataCandidate> = emptyList(),
    val isLoading: Boolean = false,
    val isApplying: Boolean = false,
    val error: String? = null,
    val searched: Boolean = false,
    /** De dónde sale el texto propuesto (traducido, recordado…), para explicarlo. */
    val suggestion: QuerySuggestion? = null
)

sealed class ConnectResult {
    object Idle : ConnectResult()
    object Checking : ConnectResult()
    object Ok : ConnectResult()
    data class Failed(val message: String) : ConnectResult()
}

/**
 * Cuenta de Metron, preferencias de búsqueda, primer arranque y búsqueda
 * manual de metadatos.
 */
@HiltViewModel
class MetadataViewModel @Inject constructor(
    private val repository: MetadataRepository,
    private val credentials: CredentialStore,
    private val preferences: AppPreferences,
    private val syncer: MetadataSyncer
) : ViewModel() {

    /** null mientras se lee del disco. */
    val onboardingDone: StateFlow<Boolean?> = preferences.onboardingDone
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val autoMetadata: StateFlow<Boolean> = preferences.autoMetadata
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    val googleBooksKey: StateFlow<String?> = credentials.googleBooksKey

    fun saveGoogleBooksKey(key: String?) = credentials.saveGoogleBooksKey(key)

    val metronUser: StateFlow<String?> = credentials.metron
        .map { it?.username }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), credentials.metron.value?.username)

    private val _connect = MutableStateFlow<ConnectResult>(ConnectResult.Idle)
    val connect: StateFlow<ConnectResult> = _connect.asStateFlow()

    private val _search = MutableStateFlow<MetadataSearchState?>(null)
    val search: StateFlow<MetadataSearchState?> = _search.asStateFlow()
    private var searchJob: Job? = null

    /** Avisos breves para mostrar en un Snackbar o Toast. */
    private val _notice = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val notice: SharedFlow<String> = _notice.asSharedFlow()

    // --- Cuenta y preferencias -----------------------------------------

    fun connectMetron(username: String, password: String) {
        if (username.isBlank() || password.isBlank()) {
            _connect.value = ConnectResult.Failed("Escribe usuario y contraseña")
            return
        }
        _connect.value = ConnectResult.Checking
        viewModelScope.launch {
            val ok = repository.testMetron(MetronCredentials(username.trim(), password))
            _connect.value = if (ok) {
                syncer.syncPending()
                ConnectResult.Ok
            } else {
                ConnectResult.Failed("No se pudo entrar en Metron: revisa usuario y contraseña, o la conexión")
            }
        }
    }

    fun disconnectMetron() {
        credentials.clearMetron()
        _connect.value = ConnectResult.Idle
    }

    fun resetConnectState() {
        _connect.value = ConnectResult.Idle
    }

    fun setAutoMetadata(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setAutoMetadata(enabled)
            if (enabled) syncer.syncPending()
        }
    }

    fun finishOnboarding() {
        viewModelScope.launch { preferences.setOnboardingDone() }
    }

    // --- Búsqueda manual -------------------------------------------------

    fun openSearch(comic: Comic) {
        viewModelScope.launch {
            val file = File(comic.filePath)
            val info = ComicInfoReader.read(file, comic.format)?.let { ComicInfo.parse(it) }
            val existing = repository.get(comic.id)
            val source = existing?.source ?: repository.sourceFor(comic, info)
            val book = if (BookMetadataReader.handles(comic.format)) BookMetadataReader.read(file, comic.format) else null
            val suggestion = when {
                source.isBook && book != null -> null
                else -> repository.suggestedQuery(comic, source, info?.series ?: book?.title)
            }
            val query = when {
                source.isBook && book != null -> repository.bookQuery(book)
                else -> suggestion!!.query
            }
            _search.value = MetadataSearchState(comic, source, query, suggestion = suggestion)
            runSearch()
        }
    }

    fun setSource(source: MetadataSource) {
        val state = _search.value ?: return
        _search.value = state.copy(source = source, results = emptyList(), error = null, searched = false)
        // Al pasar a Metron se propone el título en inglés; al salir, el original
        val previous = state.suggestion
        if (previous != null && !source.isBook) {
            viewModelScope.launch {
                val next = repository.suggestedQuery(state.comic, source, previous.original)
                val keepTyped = state.query != previous.query
                _search.update { it?.copy(suggestion = next, query = if (keepTyped) it.query else next.query) }
                runSearch()
            }
        } else runSearch()
    }

    fun setQuery(query: String) {
        _search.update { it?.copy(query = query) }
    }

    fun runSearch() {
        val state = _search.value ?: return
        if (state.query.isBlank()) return
        searchJob?.cancel()
        _search.value = state.copy(isLoading = true, error = null)
        val job = viewModelScope.launch {
            val result = try {
                Result.success(repository.search(state.source, state.comic, state.query.trim()))
            } catch (e: CancellationException) {
                throw e // una búsqueda nueva la sustituyó: no toca el estado
            } catch (e: Exception) {
                Result.failure(e)
            }
            result
                .onSuccess { results ->
                    _search.update { it?.copy(results = results, isLoading = false, searched = true) }
                }
                .onFailure { e ->
                    _search.update { it?.copy(isLoading = false, searched = true, error = e.message ?: "Error de conexión") }
                }
        }
        searchJob = job
    }

    fun choose(candidate: MetadataCandidate) {
        val state = _search.value ?: return
        _search.value = state.copy(isApplying = true, error = null)
        viewModelScope.launch {
            runCatching { syncer.confirm(state.comic, candidate) }
                .onSuccess { others ->
                    _search.value = null
                    if (others > 0) _notice.tryEmit("Se buscarán con esta serie los otros $others números de la pila")
                }
                .onFailure { e -> _search.update { it?.copy(isApplying = false, error = e.message ?: "Error de conexión") } }
        }
    }

    /** Quita los datos en línea de un cómic (por ejemplo si la coincidencia era mala). */
    fun clearOnline(comic: Comic) {
        viewModelScope.launch { repository.clear(comic.id) }
    }

    fun closeSearch() {
        searchJob?.cancel()
        _search.value = null
    }
}
