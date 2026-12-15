package com.comicreader.app.data.metadata

import com.comicreader.app.core.extractors.BookMetadataReader
import com.comicreader.app.core.extractors.ComicInfoReader
import com.comicreader.app.core.metadata.BookMetadata
import com.comicreader.app.core.metadata.Isbn
import com.comicreader.app.core.metadata.FilenameParser
import com.comicreader.app.core.metadata.MatchScorer
import com.comicreader.app.core.metadata.ParsedName
import com.comicreader.app.core.metadata.SpanishTitles
import com.comicreader.app.core.metadata.GcdText
import com.comicreader.app.data.remote.GcdApi
import com.comicreader.app.data.remote.GcdIssueSummary
import com.comicreader.app.data.remote.GcdSeries
import com.comicreader.app.data.remote.GcdStory
import com.comicreader.app.core.library.SeriesGrouper
import com.comicreader.app.core.readingmode.ComicInfo
import com.comicreader.app.data.models.Comic
import com.comicreader.app.data.models.ReadingDirection
import com.comicreader.app.data.models.ReadingMode
import com.comicreader.app.data.remote.AniListApi
import com.comicreader.app.data.remote.AniListMedia
import com.comicreader.app.data.remote.AniListQueries
import com.comicreader.app.data.remote.CredentialStore
import com.comicreader.app.data.remote.GoogleBooksApi
import com.comicreader.app.data.remote.GoogleVolumeInfo
import com.comicreader.app.data.remote.GraphQlRequest
import com.comicreader.app.data.remote.OpenLibraryApi
import com.comicreader.app.data.remote.OpenLibrarySearch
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
    object GoogleQuota : MetadataError("Google Books agotó la cuota gratuita de hoy. Puedes añadir tu propia clave en Ajustes")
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
    private val dao: OnlineMetadataDao,
    private val openLibrary: OpenLibraryApi,
    private val googleBooks: GoogleBooksApi,
    private val aliases: SeriesAliasDao,
    private val gcd: GcdApi
) {
    fun observe(comicId: Long): Flow<OnlineMetadata?> = dao.observe(comicId)

    fun observeAll(): Flow<List<OnlineMetadata>> = dao.observeAll()

    suspend fun get(comicId: Long): OnlineMetadata? = dao.get(comicId)

    /** Lo que se deduce del nombre del archivo, para rellenar la búsqueda. */
    fun parse(comic: Comic): ParsedName = FilenameParser.parse(File(comic.filePath).name)

    /**
     * Fuente para un cómic: AniList si es manga o webtoon (por elección del
     * usuario, ComicInfo.xml o pistas del nombre); Grand Comics Database si el
     * cómic parece una edición en español o no hay cuenta de Metron; Metron en
     * otro caso.
     */
    fun sourceFor(comic: Comic, info: ComicInfo?): MetadataSource {
        val mangaLike = comic.readingMode == ReadingMode.WEBTOON ||
            comic.readingDirection == ReadingDirection.RIGHT_TO_LEFT ||
            info?.isManga == true || info?.isWebtoon == true ||
            MANGA_HINTS.containsMatchIn(File(comic.filePath).name)
        return when {
            mangaLike -> MetadataSource.ANILIST
            BookMetadataReader.handles(comic.format) -> MetadataSource.OPEN_LIBRARY
            credentials.metron.value == null -> MetadataSource.GCD
            GcdText.looksSpanish(info?.series ?: seriesName(comic), info?.language) -> MetadataSource.GCD
            else -> MetadataSource.METRON
        }
    }

    /** Fuente de respaldo para cómics occidentales: la otra de las dos. */
    private fun fallbackFor(source: MetadataSource): MetadataSource? = when (source) {
        MetadataSource.GCD -> MetadataSource.METRON.takeIf { credentials.metron.value != null }
        MetadataSource.METRON -> MetadataSource.GCD
        else -> null
    }

    /**
     * Clave de la serie de un cómic para recordar equivalencias: la serie que
     * dice el nombre del archivo o, si solo trae el número («01.cbz»), su carpeta.
     */
    fun seriesKey(comic: Comic): String? {
        val name = SeriesGrouper.fileSeriesName(File(comic.filePath).name)
            ?: comic.folder?.let(SeriesGrouper::folderSeriesName)
        return name?.let(SeriesGrouper::normalize)?.takeIf { it.isNotEmpty() }
    }

    /** Nombre de la serie para buscar: el del archivo o, si no tiene letras, el de la carpeta. */
    private fun seriesName(comic: Comic): String {
        val parsed = parse(comic)
        return SeriesGrouper.fileSeriesName(File(comic.filePath).name)
            ?: comic.folder?.let(SeriesGrouper::folderSeriesName)
            ?: parsed.series
    }

    /** Equivalencia guardada para la serie de este cómic, si el usuario eligió una. */
    suspend fun aliasFor(comic: Comic, source: MetadataSource): SeriesAlias? =
        seriesKey(comic)?.let { aliases.get(it, source) }

    /**
     * Qué escribir en la búsqueda: la serie que el usuario eligió antes para
     * esta serie; en Metron, además, el título original en inglés si es un
     * título español conocido; si no, el nombre del archivo.
     */
    suspend fun suggestedQuery(comic: Comic, source: MetadataSource, fileSeries: String? = null): QuerySuggestion {
        val original = fileSeries ?: seriesName(comic)
        if (source != MetadataSource.METRON && source != MetadataSource.GCD) {
            return QuerySuggestion(original, original, QuerySuggestion.Kind.FILE)
        }
        aliasFor(comic, source)?.let { return QuerySuggestion(it.remoteName, original, QuerySuggestion.Kind.REMEMBERED) }
        if (source == MetadataSource.GCD) return QuerySuggestion(original, original, QuerySuggestion.Kind.FILE)
        SpanishTitles.toEnglish(original)?.let { return QuerySuggestion(it, original, QuerySuggestion.Kind.TRANSLATED) }
        return QuerySuggestion(original, original, QuerySuggestion.Kind.FILE)
    }

    /** Texto con el que abrir «Buscar datos» para un libro. */
    fun bookQuery(book: BookMetadata): String =
        book.isbn?.let { "isbn:$it" }
            ?: listOfNotNull(book.title, book.authors.firstOrNull()).joinToString(" ")

    suspend fun search(source: MetadataSource, comic: Comic, query: String): List<MetadataCandidate> =
        withContext(Dispatchers.IO) {
            val parsed = parse(comic)
            when (source) {
                MetadataSource.METRON -> searchMetron(comic, parsed, query)
                MetadataSource.GCD -> searchGcd(comic, parsed, query)
                MetadataSource.ANILIST -> searchAniList(parsed, query)
                MetadataSource.OPEN_LIBRARY, MetadataSource.GOOGLE_BOOKS -> {
                    val isbn = Isbn.fromQuery(query)
                    searchBooks(source, BookMetadata(isbn = isbn, title = query.takeIf { isbn == null }), freeText = true)
                }
            }.sortedByDescending { it.score }
        }

    /**
     * Guarda la elección del usuario y la recuerda para el resto de la serie
     * (Metron y Grand Comics Database). Devuelve los otros cómics de la misma serie que aún no
     * tienen datos confirmados, para volver a buscarlos con la equivalencia.
     */
    suspend fun confirm(comic: Comic, candidate: MetadataCandidate, library: List<Comic>): List<Comic> {
        apply(comic.id, candidate, LookupStatus.CONFIRMED)
        if (candidate.source != MetadataSource.METRON && candidate.source != MetadataSource.GCD) return emptyList()
        val remoteName = candidate.seriesName ?: return emptyList()
        val key = seriesKey(comic) ?: return emptyList()
        val previous = aliases.get(key, candidate.source)
        aliases.upsert(SeriesAlias(key, candidate.source, candidate.seriesId, remoteName))
        if (previous?.remoteSeriesId != null && previous.remoteSeriesId == candidate.seriesId) return emptyList()
        return library.filter { other ->
            other.id != comic.id && seriesKey(other) == key &&
                !BookMetadataReader.handles(other.format) &&
                dao.get(other.id)?.status != LookupStatus.CONFIRMED
        }
    }

    /** Vuelve a buscar un cómic usando la equivalencia de su serie (tras [confirm]). */
    suspend fun relookup(comic: Comic): Boolean {
        val existing = dao.get(comic.id)
        if (existing?.status == LookupStatus.CONFIRMED) return false
        if (existing != null) dao.delete(comic.id)
        return autoLookup(comic)
    }

    /** Descarga el detalle del candidato y lo guarda. */
    suspend fun apply(comicId: Long, candidate: MetadataCandidate, status: LookupStatus): OnlineMetadata =
        withContext(Dispatchers.IO) {
            val metadata = when (candidate.source) {
                MetadataSource.METRON -> metronDetail(comicId, candidate.remoteId.toLong(), status)
                MetadataSource.GCD -> gcdDetail(comicId, candidate, status)
                MetadataSource.ANILIST -> aniListDetail(comicId, candidate.remoteId.toLong(), status)
                MetadataSource.OPEN_LIBRARY -> openLibraryDetail(comicId, candidate, status)
                MetadataSource.GOOGLE_BOOKS -> googleDetail(comicId, candidate, status)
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
        if (sourceFor(comic, null) == MetadataSource.OPEN_LIBRARY) return autoLookupBook(comic)

        val info = ComicInfoReader.read(File(comic.filePath), comic.format)?.let { ComicInfo.parse(it) }
        if (info?.series != null || info?.title != null) return false

        val primary = sourceFor(comic, info)
        // Cómic occidental: la fuente principal y, sin coincidencia clara, la otra
        val sources = listOfNotNull(primary, fallbackFor(primary))
        var best: MetadataCandidate? = null
        var answered = false
        for (source in sources) {
            val query = suggestedQuery(comic, source, parse(comic).series).query
            val results = try {
                search(source, comic, query)
            } catch (e: MetadataError) {
                continue
            } catch (e: java.io.IOException) {
                continue
            }
            answered = true
            val top = results.firstOrNull()
            if (top != null && (best == null || top.score > best.score)) best = top
            if ((best?.score ?: 0.0) >= MatchScorer.AUTO_ACCEPT) break
        }
        if (!answered) return false // sin conexión o sin servicio: se reintenta en el próximo arranque
        val chosen = best
        when {
            chosen != null && chosen.score >= MatchScorer.AUTO_ACCEPT -> apply(comic.id, chosen, LookupStatus.MATCHED)
            chosen != null -> dao.upsert(OnlineMetadata(comic.id, chosen.source, LookupStatus.NEEDS_REVIEW))
            else -> dao.upsert(OnlineMetadata(comic.id, primary, LookupStatus.NOT_FOUND))
        }
        return true
    }

    /**
     * Libros (EPUB/PDF): metadatos incrustados o del nombre, luego Open Library
     * y, si allí no hay una coincidencia clara, Google Books. Se busca aunque el
     * archivo traiga datos, para completar sinopsis, portada o ISBN.
     */
    private suspend fun autoLookupBook(comic: Comic): Boolean {
        val book = BookMetadataReader.read(File(comic.filePath), comic.format) ?: return false
        if (book.isEmpty) return false
        var best: MetadataCandidate? = null
        var anyAnswered = false
        for (source in listOf(MetadataSource.OPEN_LIBRARY, MetadataSource.GOOGLE_BOOKS)) {
            val results = try {
                withContext(Dispatchers.IO) { searchBooks(source, book, freeText = false) }
            } catch (e: Exception) {
                continue
            }
            anyAnswered = true
            val top = results.maxByOrNull { it.score }
            if (top != null && (best == null || top.score > best.score)) best = top
            if ((best?.score ?: 0.0) >= MatchScorer.AUTO_ACCEPT) break
        }
        if (!anyAnswered) return false // sin conexión: se reintenta en el próximo arranque
        val chosen = best
        when {
            chosen != null && chosen.score >= MatchScorer.AUTO_ACCEPT -> apply(comic.id, chosen, LookupStatus.MATCHED)
            chosen != null -> dao.upsert(OnlineMetadata(comic.id, chosen.source, LookupStatus.NEEDS_REVIEW))
            else -> dao.upsert(OnlineMetadata(comic.id, MetadataSource.OPEN_LIBRARY, LookupStatus.NOT_FOUND))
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

    /**
     * Metron cataloga las ediciones estadounidenses en inglés. Se busca por la
     * serie recordada (por id, lo más fiable), por lo que escribió el usuario
     * y, si no hay nada, por su traducción al inglés si es un título español
     * conocido. El número del archivo se usa primero y, sin resultados, se
     * prueba solo con la serie.
     */
    private suspend fun searchMetron(comic: Comic, parsed: ParsedName, query: String): List<MetadataCandidate> {
        if (credentials.metron.value == null) throw MetadataError.NoCredentials
        val alias = aliasFor(comic, MetadataSource.METRON)
        // Al puntuar, la serie buscada sustituye a la del archivo; el año del
        // archivo es el de la edición española y no se compara si se tradujo.
        fun scoring(q: String) = parsed.copy(series = q, year = parsed.year.takeIf { q.equals(parsed.series, ignoreCase = true) })

        if (alias?.remoteSeriesId != null && query.equals(alias.remoteName, ignoreCase = true)) {
            val bySeries = metronIssues(seriesId = alias.remoteSeriesId, number = parsed.number)
            if (bySeries.isNotEmpty()) return bySeries.map { it.toCandidate(scoring(alias.remoteName)) }
        }
        val attempts = listOfNotNull(query, SpanishTitles.toEnglish(query)).distinctBy { it.lowercase() }
        for (q in attempts) {
            val results = metronIssues(seriesName = q, number = parsed.number)
            if (results.isNotEmpty()) return results.map { it.toCandidate(scoring(q)) }
        }
        return emptyList()
    }

    private suspend fun metronIssues(seriesName: String? = null, seriesId: Long? = null, number: String?): List<MetronIssueSummary> {
        val response = metron.searchIssues(seriesName = seriesName, seriesId = seriesId, number = number)
        if (response.code() == 401) throw MetadataError.BadCredentials
        if (!response.isSuccessful) throw MetadataError.Http(response.code())
        var results = response.body()?.results.orEmpty()
        // Si con número no hay nada, se prueba solo con la serie
        if (results.isEmpty() && number != null) {
            results = metron.searchIssues(seriesName = seriesName, seriesId = seriesId).body()?.results.orEmpty()
        }
        return results.take(20)
    }

    private fun MetronIssueSummary.toCandidate(parsed: ParsedName): MetadataCandidate {
        val seriesName = series?.name ?: issueName ?: "#$id"
        val year = coverDate?.take(4)?.toIntOrNull() ?: series?.yearBegan
        return MetadataCandidate(
            source = MetadataSource.METRON,
            remoteId = id.toString(),
            title = issueName ?: listOfNotNull(seriesName, number?.let { "#$it" }).joinToString(" "),
            subtitle = listOfNotNull(series?.yearBegan?.let { "Serie de $it" }, coverDate).joinToString(" · ").ifEmpty { null },
            number = number,
            year = year,
            coverUrl = image,
            score = MatchScorer.score(parsed, listOf(seriesName), number, year),
            seriesId = series?.id,
            seriesName = series?.name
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

    // --- Grand Comics Database ------------------------------------------

    /**
     * Grand Comics Database busca por nombre de serie («contiene», sin
     * acentos) y número. Con una serie recordada se busca el número dentro de
     * ella. Sin número, o si con número no hay nada, se ofrecen series: al
     * elegir una se toma el número del archivo o, si no está, el primero.
     */
    private suspend fun searchGcd(comic: Comic, parsed: ParsedName, query: String): List<MetadataCandidate> {
        val name = query.replace('/', ' ').replace(Regex("""\s+"""), " ").trim()
        if (name.isEmpty()) return emptyList()
        val scoring = parsed.copy(series = name)

        val alias = aliasFor(comic, MetadataSource.GCD)
        if (alias?.remoteSeriesId != null && name.equals(alias.remoteName, ignoreCase = true)) {
            val series = gcdCall { gcd.series(alias.remoteSeriesId) }
            if (series != null) {
                val inSeries = gcdIssuesOf(series, alias.remoteSeriesId, parsed)
                if (inSeries.isNotEmpty()) return inSeries
            }
        }

        val number = parsed.number
        if (number != null) {
            var issues = parsed.year?.let { y -> gcdCall { gcd.issuesByNameAndYear(name, number, y) }?.results }.orEmpty()
            if (issues.isEmpty()) issues = gcdCall { gcd.issuesByName(name, number) }?.results.orEmpty()
            val candidates = issues.filter { it.variantOf == null }.mapNotNull { it.toCandidate(scoring) }
            if (candidates.isNotEmpty()) return candidates.sortedByDescending { it.score }.take(25)
        }
        val series = gcdCall { gcd.seriesByName(name) }?.results.orEmpty()
        return series.mapNotNull { it.toCandidate(scoring) }.sortedByDescending { it.score }.take(25)
    }

    /**
     * Ejemplares de una serie recordada: el del número del archivo si está (se
     * acepta solo, porque la serie ya la eligió el usuario); si no, los
     * primeros para elegir.
     */
    private fun gcdIssuesOf(series: GcdSeries, seriesId: Long, parsed: ParsedName): List<MetadataCandidate> {
        val (name, year) = GcdText.splitSeriesName(series.name.orEmpty())
        val pairs = series.issueDescriptors.orEmpty().zip(series.activeIssues.orEmpty())
        val wanted = parsed.number?.let { n -> pairs.filter { MatchScorer.sameNumber(n, it.first.substringBefore(' ')) } }
        val found = !wanted.isNullOrEmpty()
        return (if (found) wanted!! else pairs.take(25)).mapNotNull { (descriptor, url) ->
            val id = GcdText.idFromUrl(url) ?: return@mapNotNull null
            MetadataCandidate(
                source = MetadataSource.GCD,
                remoteId = id.toString(),
                title = name.ifEmpty { "#$id" },
                subtitle = gcdSubtitle(series.yearBegan ?: year, series.country, series.language),
                number = descriptor.substringBefore(' ').ifEmpty { null },
                year = series.yearBegan ?: year,
                coverUrl = null,
                score = if (found) 1.0 else 0.5,
                seriesId = seriesId,
                seriesName = series.name
            )
        }
    }

    private fun GcdIssueSummary.toCandidate(parsed: ParsedName): MetadataCandidate? {
        val id = GcdText.idFromUrl(apiUrl) ?: return null
        val (name, year) = GcdText.splitSeriesName(seriesName.orEmpty())
        val number = descriptor?.substringBefore(' ')?.ifEmpty { null }
        return MetadataCandidate(
            source = MetadataSource.GCD,
            remoteId = id.toString(),
            title = name.ifEmpty { "#$id" },
            subtitle = listOfNotNull(year?.let { "Serie de $it" }, publicationDate?.ifBlank { null })
                .joinToString(" · ").ifEmpty { null },
            number = number,
            year = year,
            coverUrl = null,
            score = MatchScorer.score(parsed, GcdText.nameVariants(name), number, year),
            seriesId = GcdText.idFromUrl(series),
            seriesName = name.takeIf { it.isNotEmpty() }
        )
    }

    /** Una serie como resultado: al elegirla se toma el número del archivo. */
    private fun GcdSeries.toCandidate(parsed: ParsedName): MetadataCandidate? {
        val id = GcdText.idFromUrl(apiUrl) ?: return null
        val seriesName = name ?: return null
        val issues = activeIssues.orEmpty().size
        return MetadataCandidate(
            source = MetadataSource.GCD,
            remoteId = "$SERIES_PREFIX$id",
            title = seriesName,
            subtitle = listOfNotNull(gcdSubtitle(yearBegan, country, language), "$issues números").joinToString(" · "),
            number = null,
            year = yearBegan,
            coverUrl = null,
            // Sin el número no se sabe qué ejemplar es: nunca se acepta solo
            score = MatchScorer.score(parsed.copy(number = null), GcdText.nameVariants(seriesName), null, yearBegan) * 0.8,
            seriesId = id,
            seriesName = seriesName,
            fileNumber = parsed.number
        )
    }

    private fun gcdSubtitle(year: Int?, country: String?, language: String?): String? =
        listOfNotNull(
            year?.let { "Serie de $it" },
            country?.uppercase()?.ifEmpty { null },
            language?.takeIf { it.isNotEmpty() && it != "es" }?.uppercase()
        ).joinToString(" · ").ifEmpty { null }

    private suspend fun <T> gcdCall(call: suspend () -> retrofit2.Response<T>): T? {
        val response = call()
        if (response.code() == 404) return null
        if (!response.isSuccessful) throw MetadataError.Http(response.code())
        return response.body()
    }

    private suspend fun gcdDetail(comicId: Long, c: MetadataCandidate, status: LookupStatus): OnlineMetadata {
        // Si se eligió una serie, el ejemplar es el del número del archivo o el primero
        val issueId = if (c.remoteId.startsWith(SERIES_PREFIX)) {
            val seriesId = c.remoteId.removePrefix(SERIES_PREFIX).toLong()
            val series = gcdCall { gcd.series(seriesId) } ?: throw MetadataError.Http(404)
            val pairs = series.issueDescriptors.orEmpty().zip(series.activeIssues.orEmpty())
            val pick = c.fileNumber?.let { n -> pairs.firstOrNull { MatchScorer.sameNumber(n, it.first.substringBefore(' ')) } }
                ?: pairs.firstOrNull()
            pick?.second?.let(GcdText::idFromUrl) ?: throw MetadataError.Http(404)
        } else c.remoteId.toLong()

        val issue = gcdCall { gcd.issue(issueId) } ?: throw MetadataError.Http(404)
        // Serie y editorial son extras: si fallan se guarda lo demás
        val series = GcdText.idFromUrl(issue.series)?.let { id -> runCatching { gcdCall { gcd.series(id) } }.getOrNull() }
        val publisher = GcdText.idFromUrl(series?.publisher)?.let { id -> runCatching { gcdCall { gcd.publisher(id) } }.getOrNull() }
        val stories = issue.stories.orEmpty()
        val tales = stories.filter { it.type.equals("comic story", ignoreCase = true) }.ifEmpty { stories }
        fun people(pick: (GcdStory) -> String?) =
            tales.flatMap { GcdText.credits(pick(it)) }.distinct().joinToString(", ").ifEmpty { null }
        val (seriesName, seriesYear) = GcdText.splitSeriesName(issue.seriesName ?: series?.name.orEmpty())
        val summary = tales.mapNotNull { it.synopsis?.trim()?.ifEmpty { null } }.joinToString("\n\n").ifEmpty { null }
            ?: issue.notes?.trim()?.ifEmpty { null }
        return OnlineMetadata(
            comicId = comicId,
            source = MetadataSource.GCD,
            status = status,
            remoteId = issueId,
            title = issue.title?.ifBlank { null } ?: tales.firstNotNullOfOrNull { it.title?.ifBlank { null } },
            series = seriesName.ifEmpty { null },
            number = issue.number?.ifBlank { null } ?: issue.descriptor,
            year = issue.keyDate?.take(4)?.toIntOrNull() ?: seriesYear,
            writers = people { it.script },
            artists = people { it.pencils },
            publisher = publisher?.name,
            summary = summary,
            genres = tales.flatMap { it.genre.orEmpty().split(';') }.map { it.trim() }.filter { it.isNotEmpty() }
                .distinct().joinToString(", ").ifEmpty { null },
            coverUrl = issue.cover,
            siteUrl = "https://www.comics.org/issue/$issueId/",
            pageCount = GcdText.pageCount(issue.pageCount),
            isbn = issue.isbn?.let(Isbn::normalize),
            language = series?.language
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
                remoteId = m.id.toString(),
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

    // --- Libros: Open Library y Google Books ----------------------------

    /**
     * Por ISBN si lo hay (coincidencia exacta); si no, por título y autor. Con
     * [freeText] el título es lo que escribió el usuario y va tal cual.
     */
    private suspend fun searchBooks(source: MetadataSource, book: BookMetadata, freeText: Boolean): List<MetadataCandidate> {
        book.isbn?.let { isbn ->
            val byIsbn = when (source) {
                MetadataSource.GOOGLE_BOOKS -> googleSearch("isbn:$isbn", book, isbn)
                else -> openLibrarySearch(book, isbn) { openLibrary.search(q = "isbn:$isbn") }
            }
            if (byIsbn.isNotEmpty() || book.title == null) return byIsbn
        }
        val title = book.title ?: return emptyList()
        val author = book.authors.firstOrNull()
        return when (source) {
            MetadataSource.GOOGLE_BOOKS -> googleSearch(
                if (freeText || author == null) title else "intitle:$title inauthor:$author", book, null
            )
            else -> openLibrarySearch(book, null) {
                if (freeText || author == null) openLibrary.search(q = title)
                else openLibrary.search(title = title, author = author)
            }
        }
    }

    /** Parecido de título (y autor, si el archivo lo trae); 1 si llegó por ISBN. */
    private fun bookScore(book: BookMetadata, title: String, authors: List<String>, byIsbn: Boolean): Double {
        if (byIsbn) return 1.0
        val wanted = book.title ?: return 0.0
        val parsed = ParsedName(series = wanted)
        val author = authors.firstOrNull()
        val variants = listOfNotNull(title, author?.let { "$it - $title" }, author?.let { "$title - $it" }, author?.let { "$title $it" })
        var score = MatchScorer.score(parsed, variants)
        if (book.authors.isNotEmpty() && authors.isNotEmpty() && !sameAuthor(book.authors, authors)) score *= 0.8
        return score
    }

    private fun sameAuthor(a: List<String>, b: List<String>): Boolean {
        fun surnames(list: List<String>) = list.flatMap { MatchScorer.normalize(it).split(' ') }.filter { it.length > 2 }.toSet()
        return surnames(a).intersect(surnames(b)).isNotEmpty()
    }

    private suspend fun openLibrarySearch(
        book: BookMetadata,
        isbn: String?,
        call: suspend () -> retrofit2.Response<OpenLibrarySearch>
    ): List<MetadataCandidate> {
        val response = call()
        if (!response.isSuccessful) throw MetadataError.Http(response.code())
        return response.body()?.docs.orEmpty().filter { it.key != null && it.title != null }.take(10).map { d ->
            val authors = d.authorName.orEmpty()
            val title = listOfNotNull(d.title, d.subtitle).joinToString(": ")
            MetadataCandidate(
                source = MetadataSource.OPEN_LIBRARY,
                remoteId = d.key!!.removePrefix("/works/"),
                title = title,
                subtitle = listOfNotNull(authors.take(2).joinToString(", ").ifEmpty { null }, d.publisher?.firstOrNull())
                    .joinToString(" · ").ifEmpty { null },
                number = null,
                year = d.firstPublishYear,
                coverUrl = d.coverId?.let { "https://covers.openlibrary.org/b/id/$it-M.jpg" },
                score = bookScore(book, d.title!!, authors, byIsbn = isbn != null),
                authors = authors.joinToString(", ").ifEmpty { null },
                publisher = d.publisher?.firstOrNull(),
                isbn = isbn ?: d.isbn.orEmpty().firstNotNullOfOrNull { Isbn.normalize(it) },
                pageCount = d.pages,
                genres = d.subject.orEmpty().take(5).joinToString(", ").ifEmpty { null },
                language = d.language?.firstOrNull()
            )
        }
    }

    private suspend fun openLibraryDetail(comicId: Long, c: MetadataCandidate, status: LookupStatus): OnlineMetadata {
        // La sinopsis está en la obra; si falla se guarda lo que ya había en el resultado
        val work = runCatching { openLibrary.work(c.remoteId).body() }.getOrNull()
        val description = work?.description?.let { d ->
            when {
                d.isJsonPrimitive -> d.asString
                d.isJsonObject -> d.asJsonObject.get("value")?.takeIf { it.isJsonPrimitive }?.asString
                else -> null
            }
        }?.let(::stripMarkdown)
        return c.toBookMetadata(comicId, status, summary = description ?: c.summary,
            siteUrl = "https://openlibrary.org/works/${c.remoteId}")
    }

    private suspend fun googleSearch(q: String, book: BookMetadata, isbn: String?): List<MetadataCandidate> {
        val response = googleBooks.search(q)
        if (response.code() == 429) throw MetadataError.GoogleQuota
        if (!response.isSuccessful) throw MetadataError.Http(response.code())
        return response.body()?.items.orEmpty().mapNotNull { v ->
            val id = v.id ?: return@mapNotNull null
            val info = v.volumeInfo ?: return@mapNotNull null
            val title = info.title ?: return@mapNotNull null
            val authors = info.authors.orEmpty()
            val volumeIsbn = info.isbn()
            MetadataCandidate(
                source = MetadataSource.GOOGLE_BOOKS,
                remoteId = id,
                title = listOfNotNull(title, info.subtitle).joinToString(": "),
                subtitle = listOfNotNull(authors.take(2).joinToString(", ").ifEmpty { null }, info.publisher)
                    .joinToString(" · ").ifEmpty { null },
                number = null,
                year = BookMetadata.yearOf(info.publishedDate),
                coverUrl = info.cover(),
                score = bookScore(book, title, authors, byIsbn = isbn != null && volumeIsbn == isbn),
                authors = authors.joinToString(", ").ifEmpty { null },
                publisher = info.publisher,
                isbn = volumeIsbn,
                pageCount = info.pageCount,
                summary = info.description?.let(::stripHtml),
                genres = info.categories?.joinToString(", ")?.ifEmpty { null },
                language = info.language
            )
        }
    }

    private suspend fun googleDetail(comicId: Long, c: MetadataCandidate, status: LookupStatus): OnlineMetadata {
        val response = runCatching { googleBooks.volume(c.remoteId) }.getOrNull()
        val info = response?.body()?.volumeInfo
        return c.toBookMetadata(
            comicId, status,
            summary = info?.description?.let(::stripHtml) ?: c.summary,
            siteUrl = info?.canonicalVolumeLink ?: info?.infoLink,
            coverUrl = info?.cover() ?: c.coverUrl
        )
    }

    private fun GoogleVolumeInfo.isbn(): String? {
        val ids = industryIdentifiers.orEmpty()
        return (ids.filter { it.type == "ISBN_13" } + ids.filter { it.type == "ISBN_10" })
            .firstNotNullOfOrNull { it.identifier?.let(Isbn::normalize) }
    }

    private fun GoogleVolumeInfo.cover(): String? =
        (imageLinks?.thumbnail ?: imageLinks?.smallThumbnail)?.replace("http://", "https://")

    private fun MetadataCandidate.toBookMetadata(
        comicId: Long,
        status: LookupStatus,
        summary: String?,
        siteUrl: String?,
        coverUrl: String? = this.coverUrl
    ) = OnlineMetadata(
        comicId = comicId,
        source = source,
        status = status,
        remoteKey = remoteId,
        title = title,
        year = year,
        writers = authors,
        publisher = publisher,
        summary = summary,
        genres = genres,
        coverUrl = coverUrl,
        siteUrl = siteUrl,
        pageCount = pageCount,
        isbn = isbn,
        language = language
    )

    /** Las sinopsis de Open Library traen a veces enlaces en Markdown. */
    private fun stripMarkdown(s: String) = s
        .replace(Regex("""\[([^\]]+)]\([^)]+\)"""), "$1")
        .replace(Regex("""(?m)^-{3,}.*"""), "")
        .replace("\r\n", "\n")
        .trim()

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
        /** remoteId de un resultado que es una serie de GCD, no un ejemplar. */
        const val SERIES_PREFIX = "s"

        /** Pistas de manga en el nombre: capítulos, tomos, "manga", grupos de scan. */
        val MANGA_HINTS = Regex("""(?i)\b(c|ch|chapter|cap[ií]tulo)\.?\s*\d|\btomo\b|\bmanga\b|\bmanhwa\b|\bwebtoon\b""")
    }
}
