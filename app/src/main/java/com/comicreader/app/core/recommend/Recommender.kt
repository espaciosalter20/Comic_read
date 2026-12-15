package com.comicreader.app.core.recommend

import com.comicreader.app.core.library.SeriesGrouper

/**
 * Un título de la biblioteca visto por el recomendador: progreso y etiquetas
 * (guionistas, dibujantes, géneros, editorial) de ComicInfo.xml o de los
 * datos en línea.
 */
data class RecItem(
    val id: Long,
    val fileName: String,
    val folder: String?,
    val title: String,
    val isEbook: Boolean,
    /** Fracción leída, 0..1. */
    val progress: Float,
    val lastRead: Long,
    val added: Long,
    val favorite: Boolean = false,
    val writers: List<String> = emptyList(),
    val artists: List<String> = emptyList(),
    val genres: List<String> = emptyList(),
    val publisher: String? = null
) {
    val started: Boolean get() = progress > 0f
    val finished: Boolean get() = progress >= 1f
    val hasTags: Boolean get() = writers.isNotEmpty() || artists.isNotEmpty() || genres.isNotEmpty()
}

/** Un título recomendado y por qué (texto corto bajo la portada). */
data class RecPick(val id: Long, val reason: String? = null)

data class RecRow(val kind: Kind, val title: String, val picks: List<RecPick>) {
    enum class Kind {
        /** El número siguiente de una serie que vas leyendo. */
        NEXT_IN_SERIES,
        /** Parecidos a un título concreto que leíste. */
        BECAUSE_YOU_READ,
        /** Parecidos a todo lo que lees. */
        FOR_YOU,
        /** Series que aún no has empezado (sin etiquetas con las que comparar). */
        UNSTARTED
    }
}

/**
 * Recomendaciones a partir de la propia biblioteca, sin conexión.
 *
 * - «Sigue con la serie»: el número siguiente al último que terminaste en
 *   cada serie, si no hay otro a medias.
 * - «Porque leíste X»: series sin empezar con los mismos autores o géneros
 *   que lo último que leíste.
 * - «Para ti»: lo mismo contra todo lo que has leído (más peso a lo
 *   terminado y a los favoritos).
 * - «Sin empezar»: primeros números de series que no has abierto, cuando
 *   no hay etiquetas con las que comparar.
 *
 * De una serie sin empezar siempre se propone su primer número. Kotlin puro
 * para probarlo en la JVM.
 */
object Recommender {

    private const val ROW_LIMIT = 12
    private const val SEEDS = 2

    // Peso de cada coincidencia
    private const val WRITER = 3.0
    private const val ARTIST = 2.0
    private const val GENRE = 1.0
    private const val PUBLISHER = 0.5

    /** Por debajo de esto, una coincidencia (solo la editorial, p. ej.) no basta. */
    private const val MIN_SCORE = 1.0

    fun recommend(items: List<RecItem>): List<RecRow> {
        if (items.isEmpty()) return emptyList()
        val byRecency = items.sortedByDescending { it.lastRead }
        val groups = SeriesGrouper.group(byRecency, { it.fileName }, { it.folder })
        // Cada suelto es su propia serie
        val series: List<List<RecItem>> = groups.flatMap { g ->
            if (g.key.startsWith("~")) g.items.map { listOf(it) } else listOf(g.items)
        }
        val seriesOf = HashMap<Long, List<RecItem>>()
        series.forEach { s -> s.forEach { seriesOf[it.id] = s } }
        val seriesName = HashMap<Long, String>()
        groups.filterNot { it.key.startsWith("~") }.forEach { g -> g.items.forEach { seriesName[it.id] = g.name } }

        val rows = mutableListOf<RecRow>()
        val used = mutableSetOf<Long>()

        // 1. Siguiente número de cada serie empezada
        val next = series
            .filter { s -> s.any { it.started } && s.none { it.started && !it.finished } }
            .sortedByDescending { s -> s.maxOf { it.lastRead } }
            .mapNotNull { s ->
                val lastDone = s.indexOfLast { it.finished }
                s.drop(lastDone + 1).firstOrNull { !it.started }
            }
            .take(ROW_LIMIT)
        if (next.isNotEmpty()) {
            rows += RecRow(RecRow.Kind.NEXT_IN_SERIES, "Sigue con la serie", next.map { RecPick(it.id, "Siguiente") })
            used += next.map { it.id }
        }

        // Candidatos: la entrada (primer número) de cada serie sin empezar
        val candidates = series
            .filter { s -> s.none { it.started } }
            .map { it.first() }
            .filter { it.id !in used }

        // 2. «Porque leíste…», con lo último leído que tenga etiquetas
        val seeds = byRecency
            .filter { it.started && it.hasTags }
            .distinctBy { seriesOf[it.id]?.first()?.id ?: it.id }
            .take(SEEDS)
        for (seed in seeds) {
            val profile = Profile().apply { add(seed, 1.0) }
            val picks = candidates
                .filter { it.id !in used && it.isEbook == seed.isEbook }
                .mapNotNull { c -> profile.score(c)?.let { c to it } }
                .sortedWith(compareByDescending<Pair<RecItem, Scored>> { it.second.score }.thenByDescending { it.first.added })
                .take(ROW_LIMIT)
            if (picks.isNotEmpty()) {
                rows += RecRow(
                    RecRow.Kind.BECAUSE_YOU_READ,
                    "Porque leíste «${seriesName[seed.id] ?: seed.title}»",
                    picks.map { RecPick(it.first.id, it.second.reason) }
                )
                used += picks.map { it.first.id }
            }
        }

        // 3. «Para ti»: contra todo lo leído
        val profile = Profile()
        items.filter { it.started }.forEach { item ->
            profile.add(item, 1.0 + (if (item.finished) 1.0 else 0.0) + (if (item.favorite) 2.0 else 0.0))
        }
        items.filter { it.favorite && !it.started }.forEach { profile.add(it, 2.0) }
        if (!profile.isEmpty) {
            val picks = candidates
                .filter { it.id !in used }
                .mapNotNull { c -> profile.score(c)?.let { c to it } }
                .sortedWith(compareByDescending<Pair<RecItem, Scored>> { it.second.score }.thenByDescending { it.first.added })
                .take(ROW_LIMIT)
            if (picks.isNotEmpty()) {
                rows += RecRow(RecRow.Kind.FOR_YOU, "Para ti", picks.map { RecPick(it.first.id, it.second.reason) })
                used += picks.map { it.first.id }
            }
        }

        // 4. Series sin empezar: favoritos primero, luego lo último añadido,
        // del tipo (cómic o ebook) que más lees
        val readsEbooks = items.count { it.started && it.isEbook } > items.count { it.started && !it.isEbook }
        val unstarted = candidates
            .filter { it.id !in used }
            .sortedWith(
                compareByDescending<RecItem> { it.favorite }
                    .thenByDescending { it.isEbook == readsEbooks }
                    .thenByDescending { it.added }
            )
            .take(ROW_LIMIT)
        // Solo si dice algo nuevo: con una única serie sin empezar ya basta la biblioteca
        if (unstarted.size >= 2 || (unstarted.isNotEmpty() && rows.isEmpty())) {
            rows += RecRow(
                RecRow.Kind.UNSTARTED,
                "Aún sin empezar",
                unstarted.map { c -> RecPick(c.id, seriesOf[c.id]?.size?.takeIf { it > 1 }?.let { "$it números" }) }
            )
        }
        return rows
    }

    /** Lista de autores o géneros escrita a mano: «A, B & C», «A; B», «A / B». */
    fun splitNames(raw: String?): List<String> =
        raw.orEmpty()
            .split(',', ';', '/', '|', '&')
            .flatMap { it.split(Regex("""\s+(?:y|and)\s+""")) }
            .map { it.trim() }
            .filter { it.length > 1 }
            .distinctBy { key(it) }

    private fun key(name: String) = SeriesGrouper.normalize(name)

    private class Scored(val score: Double, val reason: String?)

    /** Pesos acumulados por autor, dibujante, género y editorial. */
    private class Profile {
        val writers = HashMap<String, Pair<String, Double>>()
        val artists = HashMap<String, Pair<String, Double>>()
        val genres = HashMap<String, Pair<String, Double>>()
        val publishers = HashMap<String, Double>()

        val isEmpty get() = writers.isEmpty() && artists.isEmpty() && genres.isEmpty()

        fun add(item: RecItem, weight: Double) {
            fun put(map: HashMap<String, Pair<String, Double>>, names: List<String>) = names.forEach { n ->
                val k = key(n)
                if (k.isEmpty()) return@forEach
                map[k] = n to ((map[k]?.second ?: 0.0) + weight)
            }
            put(writers, item.writers)
            put(artists, item.artists)
            put(genres, item.genres)
            item.publisher?.let(::key)?.takeIf { it.isNotEmpty() }?.let { publishers[it] = (publishers[it] ?: 0.0) + weight }
        }

        /** Puntuación de un candidato y la coincidencia que más pesa; null si no se parece. */
        fun score(c: RecItem): Scored? {
            var total = 0.0
            var best: Pair<String, Double>? = null
            fun match(map: HashMap<String, Pair<String, Double>>, names: List<String>, factor: Double, label: (String) -> String) {
                names.map(::key).distinct().forEach { k ->
                    val (name, w) = map[k] ?: return@forEach
                    val s = w * factor
                    total += s
                    if (best == null || s > best!!.second) best = label(name) to s
                }
            }
            match(writers, c.writers, WRITER) { "De $it" }
            match(artists, c.artists, ARTIST) { "Dibujo de $it" }
            match(genres, c.genres, GENRE) { it.replaceFirstChar(Char::uppercaseChar) }
            c.publisher?.let(::key)?.let { publishers[it] }?.let { total += it * PUBLISHER }
            // La puntuación se compara con el peso de una coincidencia normal
            val maxWeight = (writers.values + artists.values + genres.values).maxOfOrNull { it.second } ?: 1.0
            if (total / maxWeight < MIN_SCORE) return null
            return Scored(total, best?.first)
        }
    }
}
