package com.comicreader.app.data.recommend

import android.content.Context
import android.util.Log
import com.comicreader.app.core.library.SeriesGrouper
import com.comicreader.app.core.recommend.DiscoveryPlanner
import com.comicreader.app.core.recommend.Recommender
import com.comicreader.app.data.local.ComicTags
import com.comicreader.app.data.metadata.MetadataSource
import com.comicreader.app.data.metadata.OnlineMetadata
import com.comicreader.app.data.models.Comic
import com.comicreader.app.data.remote.AniListApi
import com.comicreader.app.data.remote.AniListQueries
import com.comicreader.app.data.remote.CredentialStore
import com.comicreader.app.data.remote.GraphQlRequest
import com.comicreader.app.data.remote.MetronApi
import com.google.gson.Gson
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** Un título que no tienes, propuesto por un servicio en línea. */
data class DiscoverItem(
    val source: MetadataSource,
    val title: String,
    /** Año, editorial o número: una línea bajo el título. */
    val subtitle: String? = null,
    /** Por qué se propone («De Tom King», «Te falta»). */
    val reason: String,
    val coverUrl: String? = null,
    val siteUrl: String? = null,
    /** Texto para buscarlo en un catálogo OPDS. */
    val query: String
)

data class DiscoverRow(val title: String, val items: List<DiscoverItem>)

data class DiscoverState(
    val rows: List<DiscoverRow> = emptyList(),
    val loading: Boolean = false,
    val fetchedAt: Long = 0,
    /** Hay algo leído con lo que buscar. */
    val hasSeeds: Boolean = false,
    val metronConnected: Boolean = false,
    val error: String? = null
)

/**
 * «Descubrir»: títulos que no tienes a partir de lo que lees.
 *
 * - Metron: los números que te faltan de las series que lees (si el cómic
 *   está identificado en Metron) y otras series de tus guionistas.
 * - AniList: lo que sus usuarios recomiendan a quien leyó tus mangas.
 *
 * El resultado se guarda en un archivo y se renueva una vez al día o cuando
 * cambia lo último que has leído.
 */
@Singleton
class DiscoveryRepository @Inject constructor(
    @ApplicationContext context: Context,
    private val metron: MetronApi,
    private val aniList: AniListApi,
    private val credentials: CredentialStore
) {
    private val cacheFile = File(context.filesDir, "discover.json")
    private val gson = Gson()
    private val mutex = Mutex()

    private val _state = MutableStateFlow(DiscoverState())
    val state: StateFlow<DiscoverState> = _state.asStateFlow()

    private var cache: Cache? = null
    private var loaded = false

    private data class Cache(val fetchedAt: Long, val signature: String, val rows: List<DiscoverRow>)

    /** Lo leído, de lo más reciente a lo más antiguo, con sus datos. */
    class Seed(val comic: Comic, val online: OnlineMetadata?, val tags: ComicTags?) {
        val writers: List<String>
            get() = (Recommender.splitNames(online?.writers) + Recommender.splitNames(tags?.writers))
                .distinctBy(SeriesGrouper::normalize)
    }

    /**
     * Renueva si hace falta (o siempre con [force]).
     * @param ownedSeries claves ([DiscoveryPlanner.seriesKey]) de las series que ya tienes.
     */
    suspend fun refresh(
        seeds: List<Seed>,
        ownedSeries: Set<String>,
        ownedAniList: Set<Long>,
        ownedMetronNumbers: Map<String, Set<String>>,
        force: Boolean
    ) = mutex.withLock {
        withContext(Dispatchers.IO) { loadCache() }
        val metronOn = credentials.metron.value != null
        val signature = seeds.take(5).joinToString(",") { it.comic.id.toString() } + "|m=$metronOn"
        _state.update { it.copy(hasSeeds = seeds.isNotEmpty(), metronConnected = metronOn) }
        val current = cache
        val fresh = current != null && System.currentTimeMillis() - current.fetchedAt < MAX_AGE_MS &&
            current.signature == signature
        if (seeds.isEmpty() || (fresh && !force)) return@withLock

        _state.update { it.copy(loading = true, error = null) }
        val rows = mutableListOf<DiscoverRow>()
        var failures = 0
        var attempts = 0
        suspend fun <T> attempt(block: suspend () -> T?): T? {
            attempts++
            return try {
                block()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                Log.w(TAG, "Descubrir: fallo al consultar", e)
                failures++
                null
            }
        }

        withContext(Dispatchers.IO) {
            if (metronOn) {
                attempt { missingIssues(seeds, ownedMetronNumbers) }?.let { if (it.items.isNotEmpty()) rows += it }
            }
            attempt { aniListRows(seeds, ownedAniList) }?.let { rows += it }
            if (metronOn) {
                attempt { creatorRows(seeds, ownedSeries) }?.let { rows += it }
            }
        }

        val allFailed = attempts > 0 && failures == attempts
        if (allFailed && current != null) {
            // Sin conexión: se queda lo de la última vez
            _state.update { it.copy(loading = false, error = "No se pudo conectar. Se muestra lo de la última vez.") }
            return@withLock
        }
        val updated = Cache(System.currentTimeMillis(), signature, rows)
        cache = updated
        runCatching { cacheFile.writeText(gson.toJson(updated)) }
        _state.update {
            it.copy(
                rows = rows,
                loading = false,
                fetchedAt = updated.fetchedAt,
                error = if (allFailed) "No se pudo conectar con Metron ni AniList" else null
            )
        }
    }

    /** Muestra lo guardado la última vez, sin consultar nada. */
    suspend fun loadCached() = mutex.withLock { withContext(Dispatchers.IO) { loadCache() } }

    private fun loadCache() {
        if (loaded) return
        loaded = true
        cache = runCatching {
            val c = gson.fromJson(cacheFile.readText(), Cache::class.java)
            // Gson puede dejar a null lo que Kotlin cree no nulo si el archivo es de otra versión
            c.rows.forEach { r -> r.title.length; r.items.forEach { it.title.length; it.reason.length; it.query.length } }
            c.signature.length
            c
        }.getOrNull()
        cache?.let { c -> _state.update { it.copy(rows = c.rows, fetchedAt = c.fetchedAt) } }
    }

    // ---- Metron: números que faltan ----

    private suspend fun missingIssues(seeds: List<Seed>, owned: Map<String, Set<String>>): DiscoverRow {
        val items = mutableListOf<DiscoverItem>()
        val seen = mutableSetOf<String>()
        for (seed in seeds) {
            val meta = seed.online ?: continue
            if (meta.source != MetadataSource.METRON) continue
            val issueId = meta.remoteId ?: continue
            val seriesName = meta.series ?: continue
            val key = DiscoveryPlanner.seriesKey(seriesName)
            if (!seen.add(key)) continue
            if (seen.size > MISSING_SERIES) break

            val issue = metron.issue(issueId).body() ?: continue
            val seriesId = issue.series?.id ?: continue
            val all = metron.searchIssues(seriesId = seriesId).body()?.results.orEmpty()
            val missing = DiscoveryPlanner.missingIssues(all, { it.number }, owned[key].orEmpty(), limit = 4)
            items += missing.map { m ->
                val name = m.series?.name ?: seriesName
                DiscoverItem(
                    source = MetadataSource.METRON,
                    title = "$name #${m.number}",
                    subtitle = m.coverDate?.take(4),
                    reason = "Te falta",
                    coverUrl = m.image,
                    query = "$name ${m.number}"
                )
            }
        }
        return DiscoverRow("Te faltan", items)
    }

    // ---- Metron: otras series de tus guionistas ----

    private suspend fun creatorRows(seeds: List<Seed>, ownedSeries: Set<String>): List<DiscoverRow> {
        val creators = DiscoveryPlanner.topCreators(seeds.take(10).map { it.writers }, limit = CREATORS)
        val rows = mutableListOf<DiscoverRow>()
        for (name in creators) {
            val wanted = SeriesGrouper.normalize(name)
            val creator = metron.searchCreators(name).body()?.results.orEmpty()
                .firstOrNull { it.name != null && SeriesGrouper.normalize(it.name) == wanted } ?: continue
            val series = metron.seriesByCreator(creator.id ?: continue).body()?.results.orEmpty()
                .filter { s -> !DiscoveryPlanner.isOwned(s.series, ownedSeries) }
                .sortedByDescending { it.issueCount ?: 0 }
                .take(SERIES_PER_CREATOR)
            val items = series.mapNotNull { s ->
                val title = s.series ?: return@mapNotNull null
                // La portada del primer número
                val first = runCatching {
                    metron.searchIssues(seriesId = s.id, number = "1").body()?.results?.firstOrNull()
                }.getOrNull()
                DiscoverItem(
                    source = MetadataSource.METRON,
                    title = SeriesGrouper.folderSeriesName(title),
                    subtitle = listOfNotNull(s.yearBegan?.toString(), s.issueCount?.let { "$it números" }).joinToString(" · ").ifEmpty { null },
                    reason = "De ${creator.name}",
                    coverUrl = first?.image,
                    query = SeriesGrouper.folderSeriesName(title)
                )
            }
            if (items.isNotEmpty()) rows += DiscoverRow("Más de ${creator.name}", items)
        }
        return rows
    }

    // ---- AniList: recomendaciones de la comunidad ----

    private suspend fun aniListRows(seeds: List<Seed>, owned: Set<Long>): List<DiscoverRow> {
        val rows = mutableListOf<DiscoverRow>()
        val shown = mutableSetOf<Long>()
        val aniSeeds = seeds
            .filter { seed -> seed.online?.let { it.source == MetadataSource.ANILIST && it.remoteId != null } == true }
            .distinctBy { it.online!!.remoteId }
            .take(ANILIST_SEEDS)
        for (seed in aniSeeds) {
            val meta = seed.online!!
            val response = aniList.query(GraphQlRequest(AniListQueries.RECOMMENDATIONS, mapOf("id" to meta.remoteId)))
            if (!response.isSuccessful) throw java.io.IOException("AniList ${response.code()}")
            val recs = response.body()?.data?.Media?.recommendations?.nodes.orEmpty()
                .filter { (it.rating ?: 0) > 0 }
                .mapNotNull { it.mediaRecommendation }
                .filter { it.isAdult != true && it.id !in owned && shown.add(it.id) }
                .take(10)
            val seedTitle = meta.series ?: meta.title ?: seed.comic.title
            val items = recs.map { m ->
                val title = m.title?.english ?: m.title?.romaji ?: m.title?.native ?: "Sin título"
                DiscoverItem(
                    source = MetadataSource.ANILIST,
                    title = title,
                    subtitle = listOfNotNull(m.startDate?.year?.toString(), m.genres?.take(2)?.joinToString(", ")).joinToString(" · ").ifEmpty { null },
                    reason = "Como «$seedTitle»",
                    coverUrl = m.coverImage?.large ?: m.coverImage?.medium,
                    siteUrl = m.siteUrl,
                    query = m.title?.romaji ?: title
                )
            }
            if (items.isNotEmpty()) rows += DiscoverRow("Si te gustó «$seedTitle»", items)
        }
        return rows
    }

    private companion object {
        const val TAG = "DiscoveryRepository"
        const val MAX_AGE_MS = 24L * 60 * 60 * 1000
        const val MISSING_SERIES = 3
        const val CREATORS = 2
        const val SERIES_PER_CREATOR = 6
        const val ANILIST_SEEDS = 2
    }
}
