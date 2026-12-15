package com.comicreader.app.core.recommend

import com.comicreader.app.core.library.NaturalOrder
import com.comicreader.app.core.library.SeriesGrouper

/**
 * Decisiones de «Descubrir» que no dependen de la red: qué números faltan de
 * una serie, qué autores seguir y qué series ya tienes. Kotlin puro.
 */
object DiscoveryPlanner {

    /** Clave de un número: «001» = «1», «1.5» se queda igual. */
    fun numberKey(number: String?): String? =
        number?.trim()?.lowercase()?.removePrefix("#")?.trimStart('0')?.ifEmpty { "0" }
            ?.takeIf { number.isNotBlank() }

    /**
     * Números de la serie que no tienes: primero los huecos, luego los
     * siguientes al último que tienes. Cada par es (algo, número).
     */
    fun <T> missingIssues(issues: List<T>, number: (T) -> String?, owned: Set<String>, limit: Int = 4): List<T> {
        val ownedKeys = owned.mapNotNull(::numberKey).toSet()
        if (ownedKeys.isEmpty()) return emptyList()
        return issues
            .filter { numberKey(number(it)).let { k -> k != null && k !in ownedKeys } }
            .distinctBy { numberKey(number(it)) }
            .sortedWith { a, b -> NaturalOrder.compare(number(a).orEmpty().trim(), number(b).orEmpty().trim()) }
            .take(limit)
    }

    /**
     * Guionistas que más pesan en lo que lees: cada título leído suma, más si
     * es reciente. [seeds] va de lo más reciente a lo más antiguo.
     */
    fun topCreators(seeds: List<List<String>>, limit: Int = 2): List<String> {
        val weight = LinkedHashMap<String, Pair<String, Double>>()
        seeds.forEachIndexed { i, names ->
            val w = 1.0 / (1 + i * 0.25)
            names.distinctBy(::seriesKey).forEach { n ->
                val k = seriesKey(n)
                if (k.isNotEmpty()) weight[k] = n to ((weight[k]?.second ?: 0.0) + w)
            }
        }
        return weight.values.sortedByDescending { it.second }.take(limit).map { it.first }
    }

    /** Clave para comparar series: sin año, volumen ni artículos. */
    fun seriesKey(name: String): String = SeriesGrouper.normalize(SeriesGrouper.folderSeriesName(name))

    /** ¿[name] es alguna de las series que ya tienes? */
    fun isOwned(name: String?, ownedKeys: Set<String>): Boolean =
        name != null && seriesKey(name).let { it.isNotEmpty() && it in ownedKeys }
}
