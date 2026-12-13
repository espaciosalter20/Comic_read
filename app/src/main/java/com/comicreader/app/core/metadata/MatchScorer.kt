package com.comicreader.app.core.metadata

import java.text.Normalizer

/**
 * Puntúa de 0 a 1 lo bien que un resultado remoto encaja con lo que sabemos del archivo.
 * Kotlin puro.
 */
object MatchScorer {

    /** Por encima de esta puntuación se acepta la coincidencia sin preguntar. */
    const val AUTO_ACCEPT = 0.85

    fun score(
        parsed: ParsedName,
        candidateTitles: List<String>,
        candidateNumber: String? = null,
        candidateYear: Int? = null
    ): Double {
        val titleScore = candidateTitles.maxOfOrNull { similarity(parsed.series, it) } ?: 0.0
        var score = titleScore

        if (parsed.number != null && candidateNumber != null) {
            score = if (sameNumber(parsed.number, candidateNumber)) score else score * 0.5
        }
        if (parsed.year != null && candidateYear != null) {
            val diff = kotlin.math.abs(parsed.year - candidateYear)
            score *= when {
                diff == 0 -> 1.0
                diff <= 1 -> 0.97
                diff <= 3 -> 0.9
                else -> 0.75
            }
        }
        return score.coerceIn(0.0, 1.0)
    }

    fun sameNumber(a: String, b: String): Boolean =
        a.trimStart('0').ifEmpty { "0" }.equals(b.trimStart('0').ifEmpty { "0" }, ignoreCase = true)

    /** Similitud de títulos: Jaccard de palabras normalizadas con bonus por coincidencia exacta. */
    fun similarity(a: String, b: String): Double {
        val na = normalize(a)
        val nb = normalize(b)
        if (na.isEmpty() || nb.isEmpty()) return 0.0
        if (na == nb) return 1.0
        val wa = na.split(' ').toSet()
        val wb = nb.split(' ').toSet()
        val jaccard = (wa intersect wb).size.toDouble() / (wa union wb).size
        val prefix = if (nb.startsWith(na) || na.startsWith(nb)) 0.15 else 0.0
        return (jaccard + prefix).coerceAtMost(0.99)
    }

    private val stopWords = setOf("the", "a", "an", "el", "la", "los", "las", "de", "of")

    fun normalize(s: String): String =
        Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .replace("&", " and ")
            .replace(Regex("[^a-z0-9]+"), " ")
            .split(' ')
            .filter { it.isNotBlank() && it !in stopWords }
            .joinToString(" ")
}
