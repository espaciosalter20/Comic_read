package com.comicreader.app.data.metadata

import com.comicreader.app.core.extractors.ComicInfoReader
import com.comicreader.app.core.metadata.FilenameParser
import com.comicreader.app.core.metadata.MatchScorer
import com.comicreader.app.core.metadata.ParsedName
import com.comicreader.app.core.readingmode.ComicInfo
import com.comicreader.app.data.models.Comic
import com.comicreader.app.data.models.ReadingDirection
import com.comicreader.app.data.models.ReadingMode
import com.comicreader.app.data.remote.AniListApi
import com.comicreader.app.data.remote.AniListMedia
import com.comicreader.app.data.remote.AniListQueries
import com.comicreader.app.data.remote.CredentialStore
import com.comicreader.app.data.remote.GraphQlRequest
import com.comicreader.app.data.remote.MetronApi
import com.comicreader.app.data.remote.MetronCredentials
import com.comicreader.app.data.remote.MetronIssueSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

sealed class MetadataError(message: String) : Exception(message) {
    object NoCredentials : MetadataError("Conecta tu cuenta de Metron en Ajustes para buscar cómics")
    object BadCredentials : MetadataError("Metron rechazó el usuario o la contraseña")
    class Http(code: Int) : MetadataError("El servicio respondió con un error ($code)")
}

/**
 * Busca datos de un cómic en Metron (cómic occidental) o AniList (manga,
 * manhwa y webtoon) y los guarda en caché en Room.
 */
@Singleton
class MetadataRepository @Inject constructor(
    private val metron: MetronApi,
    private val aniList: AniListApi,
    private val credentials: CredentialStore,
    private val dao: OnlineMetadataDao
) {
    fun observe(comicId: Long): Flow<OnlineMetadata?> = dao.observe(comicId)

    suspend fun get(comicId: Long): OnlineMetadata? = dao.get(comicId)

    /** Lo que se deduce del nombre del archivo, para rellenar la búsqueda. */
    fun parse(comic: Comic): ParsedName = FilenameParser.parse(File(comic.filePath).name)

    /**
     * Fuente para un cómic: AniList si es manga o webtoon (por elección del
     * usuario, ComicInfo.xml o pistas del nombre); Metron en otro caso.
     */
    fun sourceFor(comic: Comic, info: ComicInfo?): MetadataSource {
        val mangaLike = comic.readingMode == ReadingMode.WEBTOON ||
            comic.readingDirection == ReadingDirection.RIGHT_TO_LEFT ||
            info?.isManga == true || info?.isWebtoon == true ||
            MANGA_HINTS.containsMatchIn(File(comic.filePath).name)
        return if (mangaLike) MetadataSource.ANILIST else MetadataSource.METRON
    }

    suspend fun search(source: MetadataSource, parsed: ParsedName, query: String): List<MetadataCandidate> =
        withContext(Dispatchers.IO) {
            when (source) {
                MetadataSource.METRON -> searchMetron(parsed, query)
                MetadataSource.ANILIST -> searchAniList(parsed, query)
            }.sortedByDescending { it.score }
        }

    /** Descarga el detalle del candidato y lo guarda. */
    suspend fun apply(comicId: Long, candidate: MetadataCandidate, status: LookupStatus): OnlineMetadata =
        withContext(Dispatchers.IO) {
            val metadata = when (candidate.source) {
                MetadataSource.METRON -> metronDetail(comicId, candidate.remoteId, status)
                MetadataSource.ANILIST -> aniListDetail(comicId, candidate.remoteId, status)
            }
            dao.upsert(metadata)
            metadata
        }

    suspend fun clear(comicId: Long) = dao.delete(comicId)

    suspend fun comicsWithoutLookup(): List<Long> = dao.comicsWithoutLookup()

    /**
     * Búsqueda automática (en segundo plano). No hace nada si el archivo ya
     * trae ComicInfo.xml con serie o título, o si el usuario ya eligió.
     * @return true si llegó a consultar el servicio.
     */
    suspend fun autoLookup(comic: Comic): Boolean {
        val existing = dao.get(comic.id)
        if (existing?.status == LookupStatus.CONFIRMED || existing?.status == LookupStatus.MATCHED) return false

        val info = ComicInfoReader.read(File(comic.filePath), comic.format)?.let { ComicInfo.parse(it) }
        if (info?.series != null || info?.title != null) return false

        val source = sourceFor(comic, info)
        if (source == MetadataSource.METRON && credentials.metron.value == null) return false

        val parsed = parse(comic)
        val results = try {
            search(source, parsed, parsed.series)
        } catch (e: MetadataError) {
            return false
        }
        val best = results.firstOrNull()
        when {
            best != null && best.score >= MatchScorer.AUTO_ACCEPT -> apply(comic.id, best, LookupStatus.MATCHED)
            best != null -> dao.upsert(OnlineMetadata(comic.id, source, LookupStatus.NEEDS_REVIEW))
            else -> dao.upsert(OnlineMetadata(comic.id, source, LookupStatus.NOT_FOUND))
        }
        return true
    }

    /** Comprueba unas credenciales de Metron sin guardarlas. */
    suspend fun testMetron(candidate: MetronCredentials): Boolean = withContext(Dispatchers.IO) {
        val previous = credentials.metron.value
        credentials.saveMetron(candidate)
        val ok = runCatching { metron.ping().isSuccessful }.getOrDefault(false)
        if (!ok) {
            if (previous != null) credentials.saveMetron(previous) else credentials.clearMetron()
        }
        ok
    }

    // --- Metron ---------------------------------------------------------

    private suspend fun searchMetron(parsed: ParsedName, query: String): List<MetadataCandidate> {
        if (credentials.metron.value == null) throw MetadataError.NoCredentials
        val number = parsed.number?.takeIf { query.equals(parsed.series, ignoreCase = true) }
        val response = metron.searchIssues(seriesName = query, number = number)
        if (response.code() == 401) throw MetadataError.BadCredentials
        if (!response.isSuccessful) throw MetadataError.Http(response.code())
        var results = response.body()?.results.orEmpty()
        // Si con número no hay nada, se prueba solo con la serie
        if (results.isEmpty() && number != null) {
            results = metron.searchIssues(seriesName = query).body()?.results.orEmpty()
        }
        return results.take(20).map { it.toCandidate(parsed) }
    }

    private fun MetronIssueSummary.toCandidate(parsed: ParsedName): MetadataCandidate {
        val seriesName = series?.name ?: issueName ?: "#$id"
        val year = coverDate?.take(4)?.toIntOrNull() ?: series?.yearBegan
        return MetadataCandidate(
            source = MetadataSource.METRON,
            remoteId = id,
            title = issueName ?: listOfNotNull(seriesName, number?.let { "#$it" }).joinToString(" "),
            subtitle = listOfNotNull(series?.yearBegan?.let { "Serie de $it" }, coverDate).joinToString(" · ").ifEmpty { null },
            number = number,
            year = year,
            coverUrl = image,
            score = MatchScorer.score(parsed, listOf(seriesName), number, year)
        )
    }

    private suspend fun metronDetail(comicId: Long, id: Long, status: LookupStatus): OnlineMetadata {
        val response = metron.issue(id)
        if (response.code() == 401) throw MetadataError.BadCredentials
        val issue = response.body() ?: throw MetadataError.Http(response.code())
        fun creditsWith(vararg roles: String) = issue.credits.orEmpty()
            .filter { c -> c.role.orEmpty().any { r -> roles.any { r.name.equals(it, ignoreCase = true) } } }
            .mapNotNull { it.creator }.distinct().joinToString(", ").ifEmpty { null }
        return OnlineMetadata(
            comicId = comicId,
            source = MetadataSource.METRON,
            status = status,
            remoteId = issue.id,
            title = issue.storyTitles?.firstOrNull(),
            series = issue.series?.name,
            number = issue.number,
            year = issue.coverDate?.take(4)?.toIntOrNull(),
            writers = creditsWith("Writer", "Story", "Script"),
            artists = creditsWith("Artist", "Penciller", "Illustrator"),
            publisher = issue.publisher?.name,
            summary = issue.desc,
            genres = issue.series?.genres?.mapNotNull { it.name }?.joinToString(", ")?.ifEmpty { null },
            coverUrl = issue.image,
            siteUrl = issue.resourceUrl,
            pageCount = issue.pageCount
        )
    }

    // --- AniList --------------------------------------------------------

    private suspend fun searchAniList(parsed: ParsedName, query: String): List<MetadataCandidate> {
        val response = aniList.query(GraphQlRequest(AniListQueries.SEARCH, mapOf("search" to query)))
        if (!response.isSuccessful) throw MetadataError.Http(response.code())
        return response.body()?.data?.Page?.media.orEmpty().map { m ->
            val titles = listOfNotNull(m.title?.english, m.title?.romaji, m.title?.native) + m.synonyms.orEmpty()
            MetadataCandidate(
                source = MetadataSource.ANILIST,
                remoteId = m.id,
                title = m.displayTitle(),
                subtitle = listOfNotNull(
                    m.title?.romaji?.takeIf { it != m.displayTitle() },
                    m.format?.let(::formatLabel),
                    m.countryOfOrigin?.let(::countryLabel)
                ).joinToString(" · ").ifEmpty { null },
                number = null,
                year = m.startDate?.year,
                coverUrl = m.coverImage?.medium ?: m.coverImage?.large,
                score = MatchScorer.score(parsed.copy(number = null), titles, null, m.startDate?.year)
            )
        }
    }

    private suspend fun aniListDetail(comicId: Long, id: Long, status: LookupStatus): OnlineMetadata {
        val response = aniList.query(GraphQlRequest(AniListQueries.DETAIL, mapOf("id" to id)))
        val m = response.body()?.data?.Media ?: throw MetadataError.Http(response.code())
        fun staffWith(vararg roles: String) = m.staff?.edges.orEmpty()
            .filter { e -> roles.any { e.role?.contains(it, ignoreCase = true) == true } }
            .mapNotNull { it.node?.name?.full }.distinct().joinToString(", ").ifEmpty { null }
        return OnlineMetadata(
            comicId = comicId,
            source = MetadataSource.ANILIST,
            status = status,
            remoteId = m.id,
            title = m.title?.native?.takeIf { it != m.displayTitle() },
            series = m.displayTitle(),
            year = m.startDate?.year,
            writers = staffWith("Story"),
            artists = staffWith("Art"),
            summary = m.description?.let(::stripHtml),
            genres = m.genres?.joinToString(", ")?.ifEmpty { null },
            coverUrl = m.coverImage?.large,
            siteUrl = m.siteUrl
        )
    }

    private fun AniListMedia.displayTitle() = title?.english ?: title?.romaji ?: title?.native ?: "#$id"

    private fun formatLabel(format: String) = when (format) {
        "MANGA" -> "Manga"
        "NOVEL" -> "Novela"
        "ONE_SHOT" -> "One-shot"
        else -> format
    }

    private fun countryLabel(country: String) = when (country) {
        "JP" -> "Japón"
        "KR" -> "Corea (manhwa)"
        "CN" -> "China (manhua)"
        "TW" -> "Taiwán"
        else -> country
    }

    private fun stripHtml(s: String) = s
        .replace(Regex("(?i)<br\\s*/?>"), "\n")
        .replace(Regex("<[^>]+>"), "")
        .replace("&quot;", "\"").replace("&amp;", "&").replace("&#039;", "'")
        .trim()

    private companion object {
        /** Pistas de manga en el nombre: capítulos, tomos, "manga", grupos de scan. */
        val MANGA_HINTS = Regex("""(?i)\b(c|ch|chapter|cap[ií]tulo)\.?\s*\d|\btomo\b|\bmanga\b|\bmanhwa\b|\bwebtoon\b""")
    }
}
