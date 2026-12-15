package com.comicreader.app.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.comicreader.app.core.library.SeriesGrouper
import com.comicreader.app.core.recommend.DiscoveryPlanner
import com.comicreader.app.core.recommend.RecItem
import com.comicreader.app.core.recommend.RecRow
import com.comicreader.app.core.recommend.Recommender
import com.comicreader.app.data.local.ComicTags
import com.comicreader.app.data.local.ComicTagsDao
import com.comicreader.app.data.metadata.MetadataSource
import com.comicreader.app.data.metadata.OnlineMetadata
import com.comicreader.app.data.metadata.OnlineMetadataDao
import com.comicreader.app.data.models.Comic
import com.comicreader.app.data.preferences.AppPreferences
import com.comicreader.app.data.recommend.ComicTagIndexer
import com.comicreader.app.data.recommend.DiscoverState
import com.comicreader.app.data.recommend.DiscoveryRepository
import com.comicreader.app.data.repository.ComicRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

/** Fila de recomendaciones de la biblioteca, lista para pintar. */
data class LibraryRecRow(val kind: RecRow.Kind, val title: String, val items: List<Pair<Comic, String?>>)

/** Lo que el recomendador necesita de la biblioteca en un momento dado. */
private class Snapshot(
    val comics: List<Comic>,
    val online: Map<Long, OnlineMetadata>,
    val tags: Map<Long, ComicTags>
)

@OptIn(FlowPreview::class)
@HiltViewModel
class RecommendationsViewModel @Inject constructor(
    repository: ComicRepository,
    tagsDao: ComicTagsDao,
    onlineDao: OnlineMetadataDao,
    indexer: ComicTagIndexer,
    private val discovery: DiscoveryRepository,
    private val preferences: AppPreferences
) : ViewModel() {

    private val snapshot: StateFlow<Snapshot?> = combine(
        repository.observeComics(SortOrder.LAST_READ),
        onlineDao.observeAccepted(),
        tagsDao.observeAll()
    ) { comics, online, tags ->
        Snapshot(comics, online.associateBy { it.comicId }, tags.associateBy { it.comicId })
    }
        // Al leer se guarda el progreso a menudo: no hace falta recalcular a cada página
        .debounce(300)
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Filas de la propia biblioteca (sin conexión). */
    val libraryRows: StateFlow<List<LibraryRecRow>> = snapshot
        .filterNotNull()
        .map(::libraryRowsOf)
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val discover: StateFlow<DiscoverState> = discovery.state

    init {
        indexer.start()
        // Descubrir se renueva solo (una vez al día) si están activas las búsquedas en línea
        viewModelScope.launch {
            discovery.loadCached()
            val s = snapshot.filterNotNull().first()
            if (preferences.autoMetadata.first()) refresh(s, force = false)
        }
    }

    /** Renovar «Descubrir» a mano. */
    fun refreshDiscover() {
        val s = snapshot.value ?: return
        viewModelScope.launch { refresh(s, force = true) }
    }

    private suspend fun refresh(s: Snapshot, force: Boolean) {
        val started = s.comics.filter { it.readFraction() > 0f }.sortedByDescending { it.lastReadTimestamp }
        val seeds = started.map { DiscoveryRepository.Seed(it, s.online[it.id], s.tags[it.id]) }

        val owned = buildSet {
            s.comics.forEach { c ->
                SeriesGrouper.fileSeriesName(File(c.filePath).name)?.let { add(DiscoveryPlanner.seriesKey(it)) }
                c.folder?.let { add(DiscoveryPlanner.seriesKey(it)) }
            }
            s.online.values.forEach { m -> m.series?.let { add(DiscoveryPlanner.seriesKey(it)) } }
            s.tags.values.forEach { t -> t.series?.let { add(DiscoveryPlanner.seriesKey(it)) } }
        }.filter { it.isNotEmpty() }.toSet()

        val ownedAniList = s.online.values
            .filter { it.source == MetadataSource.ANILIST }
            .mapNotNull { it.remoteId }
            .toSet()

        val ownedNumbers = s.online.values
            .filter { it.source == MetadataSource.METRON && it.series != null && it.number != null }
            .groupBy({ DiscoveryPlanner.seriesKey(it.series!!) }, { it.number!! })
            .mapValues { it.value.toSet() }

        runCatching { discovery.refresh(seeds, owned, ownedAniList, ownedNumbers, force) }
    }

    private fun libraryRowsOf(s: Snapshot): List<LibraryRecRow> {
        val byId = s.comics.associateBy { it.id }
        val items = s.comics.filter { !it.isMissing }.map { c ->
            val online = s.online[c.id]
            val tags = s.tags[c.id]
            RecItem(
                id = c.id,
                fileName = File(c.filePath).name,
                folder = c.folder,
                title = c.title,
                isEbook = c.format.isEbook,
                progress = c.readFraction(),
                lastRead = c.lastReadTimestamp,
                added = c.addedTimestamp,
                favorite = c.isFavorite,
                writers = Recommender.splitNames(listOfNotNull(tags?.writers, online?.writers).joinToString(", ")),
                artists = Recommender.splitNames(listOfNotNull(tags?.artists, online?.artists).joinToString(", ")),
                genres = Recommender.splitNames(listOfNotNull(tags?.genres, online?.genres).joinToString(", ")),
                publisher = tags?.publisher ?: online?.publisher
            )
        }
        return Recommender.recommend(items).map { row ->
            LibraryRecRow(row.kind, row.title, row.picks.mapNotNull { p -> byId[p.id]?.let { it to p.reason } })
        }
    }
}
