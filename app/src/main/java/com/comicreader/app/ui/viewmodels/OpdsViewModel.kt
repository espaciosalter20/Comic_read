package com.comicreader.app.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.comicreader.app.core.opds.OpdsAcquisition
import com.comicreader.app.core.opds.OpdsEntry
import com.comicreader.app.core.opds.OpdsFeed
import com.comicreader.app.core.opds.OpdsSearch
import com.comicreader.app.data.opds.DownloadState
import com.comicreader.app.data.opds.OpdsClient
import com.comicreader.app.data.opds.OpdsDownloader
import com.comicreader.app.data.opds.OpdsException
import com.comicreader.app.data.remote.CredentialStore
import com.comicreader.app.data.remote.OpdsServer
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

/** Una pantalla del catálogo: un feed con todas las páginas cargadas hasta ahora. */
data class OpdsPage(
    val url: String,
    val title: String,
    val feed: OpdsFeed? = null,
    val entries: List<OpdsEntry> = emptyList(),
    val loading: Boolean = true,
    val loadingMore: Boolean = false,
    val error: String? = null,
    /** Búsqueda hecha (para el título «Resultados de…»). */
    val query: String? = null
)

/** Estado del navegador de un catálogo. */
data class OpdsBrowserState(
    val server: OpdsServer? = null,
    /** Pila de pantallas: la última es la visible. */
    val stack: List<OpdsPage> = emptyList(),
    val search: OpdsSearch? = null
) {
    val current: OpdsPage? get() = stack.lastOrNull()
}

/** Estado del diálogo de añadir o editar un catálogo. */
data class ServerFormState(
    val editing: OpdsServer? = null,
    val checking: Boolean = false,
    val error: String? = null
)

@HiltViewModel
class OpdsViewModel @Inject constructor(
    private val credentials: CredentialStore,
    private val client: OpdsClient,
    private val downloader: OpdsDownloader
) : ViewModel() {

    val servers: StateFlow<List<OpdsServer>> = credentials.opdsServers
    val downloads: StateFlow<Map<String, DownloadState>> = downloader.states
    val messages: SharedFlow<String> = downloader.messages

    private val _browser = MutableStateFlow(OpdsBrowserState())
    val browser: StateFlow<OpdsBrowserState> = _browser.asStateFlow()

    private val _form = MutableStateFlow<ServerFormState?>(null)
    /** null = diálogo cerrado. */
    val form: StateFlow<ServerFormState?> = _form.asStateFlow()

    private var loadJob: Job? = null

    // ---- Servidores ----

    fun startAdding() { _form.value = ServerFormState() }

    fun startEditing(server: OpdsServer) { _form.value = ServerFormState(editing = server) }

    fun dismissForm() { _form.value = null }

    /** Comprueba el servidor y, si responde un catálogo, lo guarda. */
    fun saveServer(name: String, url: String, username: String, password: String) {
        val previous = _form.value?.editing
        val draft = OpdsServer(
            id = previous?.id ?: UUID.randomUUID().toString(),
            name = name.trim(),
            url = url.trim(),
            username = username.trim().takeIf { it.isNotEmpty() },
            password = password.takeIf { username.isNotBlank() && it.isNotEmpty() }
        )
        _form.update { it?.copy(checking = true, error = null) }
        viewModelScope.launch {
            try {
                val (workingUrl, feed) = client.probe(draft)
                val server = draft.copy(url = workingUrl, name = draft.name.ifEmpty { feed.title })
                credentials.saveOpdsServer(server)
                _form.value = null
            } catch (e: OpdsException) {
                _form.update { it?.copy(checking = false, error = e.message) }
            }
        }
    }

    fun removeServer(server: OpdsServer) {
        credentials.removeOpdsServer(server.id)
        _form.value = null
    }

    // ---- Navegación ----

    /** Abre la raíz de un catálogo (si no estaba ya abierto). */
    fun open(serverId: String) {
        val server = servers.value.firstOrNull { it.id == serverId } ?: return
        if (_browser.value.server?.id == serverId && _browser.value.stack.isNotEmpty()) return
        _browser.value = OpdsBrowserState(server = server)
        push(server.url, server.name)
    }

    fun openEntry(entry: OpdsEntry) {
        val url = entry.navigationUrl ?: return
        push(url, entry.title)
    }

    /** Vuelve a la pantalla anterior; false si ya estaba en la raíz. */
    fun back(): Boolean {
        val stack = _browser.value.stack
        if (stack.size <= 1) return false
        loadJob?.cancel()
        _browser.update { it.copy(stack = stack.dropLast(1)) }
        return true
    }

    fun retry() {
        val page = _browser.value.current ?: return
        load(page.url, append = false)
    }

    fun loadMore() {
        val page = _browser.value.current ?: return
        val next = page.feed?.nextUrl ?: return
        if (page.loading || page.loadingMore || page.error != null) return
        load(next, append = true)
    }

    fun search(query: String) {
        val q = query.trim()
        val state = _browser.value
        val server = state.server ?: return
        val search = state.search ?: return
        if (q.isEmpty()) return
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val template = client.searchTemplate(server, search)
            if (template == null) {
                downloaderMessage("Este catálogo no permite buscar")
                return@launch
            }
            // Las búsquedas seguidas se sustituyen en vez de apilarse
            _browser.update { s ->
                val base = if (s.current?.query != null) s.stack.dropLast(1) else s.stack
                s.copy(stack = base + OpdsPage(url = template.urlFor(q), title = "«$q»", query = q))
            }
            fetchInto(template.urlFor(q), append = false)
        }
    }

    private fun push(url: String, title: String) {
        loadJob?.cancel()
        _browser.update { it.copy(stack = it.stack + OpdsPage(url = url, title = title)) }
        load(url, append = false)
    }

    private fun load(url: String, append: Boolean) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch { fetchInto(url, append) }
    }

    /** Descarga un feed y lo pone en la pantalla visible. */
    private suspend fun fetchInto(url: String, append: Boolean) {
        val server = _browser.value.server ?: return
        // Si el usuario cambió de pantalla mientras cargaba, la respuesta se descarta
        val target = _browser.value.current?.url ?: return
        fun update(change: (OpdsPage) -> OpdsPage) = updateCurrent(target, change)
        update { if (append) it.copy(loadingMore = true) else it.copy(loading = true, error = null) }
        try {
            val feed = client.feed(server, url)
            update { page ->
                page.copy(
                    feed = feed,
                    // La raíz se titula con el nombre que eligió el usuario
                    title = if (_browser.value.stack.size == 1 || page.query != null) page.title else feed.title.ifBlank { page.title },
                    entries = if (append) (page.entries + feed.entries).distinctBy { it.id } else feed.entries,
                    loading = false,
                    loadingMore = false,
                    error = null
                )
            }
            // La búsqueda de la raíz vale para todo el catálogo; un feed puede traer la suya
            if (feed.search != null && (_browser.value.search == null || _browser.value.stack.size == 1)) {
                _browser.update { it.copy(search = feed.search) }
            }
        } catch (e: OpdsException) {
            update {
                if (append) it.copy(loadingMore = false, feed = it.feed?.copy(nextUrl = null))
                else it.copy(loading = false, error = e.message)
            }
            if (append) downloaderMessage(e.message ?: "No se pudieron cargar más")
        }
    }

    private fun updateCurrent(url: String, change: (OpdsPage) -> OpdsPage) = _browser.update { s ->
        val page = s.current?.takeIf { it.url == url } ?: return@update s
        s.copy(stack = s.stack.dropLast(1) + change(page))
    }

    // ---- Descargas ----

    fun download(entry: OpdsEntry, acquisition: OpdsAcquisition) {
        val server = _browser.value.server ?: return
        downloader.download(server, entry, acquisition)
    }

    fun cancelDownload(acquisition: OpdsAcquisition) = downloader.cancel(acquisition)

    /** Cabecera para pedir portadas protegidas con usuario y contraseña. */
    fun authHeader(url: String): String? = _browser.value.server?.let { client.authHeader(it, url) }

    private val _notices = kotlinx.coroutines.flow.MutableSharedFlow<String>(extraBufferCapacity = 2)
    val notices: SharedFlow<String> = _notices

    private fun downloaderMessage(text: String) { _notices.tryEmit(text) }
}
