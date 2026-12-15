package com.comicreader.app.data.metadata

import android.util.Log
import com.comicreader.app.data.models.Comic
import com.comicreader.app.ui.viewmodels.SortOrder
import com.comicreader.app.data.preferences.AppPreferences
import com.comicreader.app.data.repository.ComicRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Cola de búsquedas automáticas en segundo plano. Procesa un cómic cada vez;
 * los límites de cada servicio los aplica el cliente HTTP.
 */
@Singleton
class MetadataSyncer @Inject constructor(
    private val metadata: MetadataRepository,
    private val comics: ComicRepository,
    private val preferences: AppPreferences
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queue = Channel<Long>(Channel.UNLIMITED)
    private val queued = mutableSetOf<Long>()

    init {
        scope.launch {
            for (id in queue) {
                synchronized(queued) { queued.remove(id) }
                if (!preferences.autoMetadata.first()) continue
                val comic = comics.getComic(id) ?: continue
                runCatching { metadata.autoLookup(comic) }
                    .onFailure { Log.w(TAG, "Búsqueda de metadatos fallida para ${comic.title}", it) }
            }
        }
    }

    fun enqueue(comicId: Long) {
        val added = synchronized(queued) { queued.add(comicId) }
        if (added) queue.trySend(comicId)
    }

    /** Encola todos los cómics que aún no se han buscado (al arrancar o al conectar Metron). */
    fun syncPending() {
        scope.launch { metadata.comicsWithoutLookup().forEach(::enqueue) }
    }

    /**
     * Confirma la elección del usuario y, si es de Metron, vuelve a buscar en
     * segundo plano el resto de números de la serie con esa equivalencia.
     * @return cuántos cómics de la serie se van a volver a buscar.
     */
    suspend fun confirm(comic: Comic, candidate: MetadataCandidate): Int {
        val library = comics.observeComics(SortOrder.TITLE).first()
        val others = metadata.confirm(comic, candidate, library)
        if (others.isNotEmpty()) {
            scope.launch {
                others.forEach { other ->
                    runCatching { metadata.relookup(other) }
                        .onFailure { Log.w(TAG, "Búsqueda de metadatos fallida para ${other.title}", it) }
                }
            }
        }
        return others.size
    }

    private companion object { const val TAG = "MetadataSyncer" }
}
