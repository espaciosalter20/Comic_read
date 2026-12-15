package com.comicreader.app.core.library

import java.text.Normalizer

/**
 * Búsqueda de títulos en la biblioteca, pensada para escribir sin cuidado:
 *
 * - No importan mayúsculas, tildes ni signos: «spiderman», «Spider-Man» y
 *   «spíder man» encuentran lo mismo.
 * - Las palabras pueden ir en cualquier orden y repartidas entre campos:
 *   «miller batman» encuentra el Batman que escribió Frank Miller.
 * - Basta el principio de una palabra («bat» → Batman), así que hay
 *   resultados mientras se escribe.
 * - Perdona una errata en palabras de 4 letras o más («batmna», «sandmna»).
 * - Los números valen con o sin ceros ni almohadilla: «#7» encuentra «007».
 *
 * Los resultados salen ordenados por parecido: primero los títulos que
 * empiezan por lo buscado, después los que lo contienen y al final los que
 * coinciden en otros datos (serie, autor, editorial, carpeta…).
 *
 * No usa expresiones regulares (en Android son ICU y fallan con patrones que
 * la JVM acepta).
 */
object LibrarySearch {

    /** Un dato del título en el que buscar, con una etiqueta para mostrar. */
    enum class Field(val label: String, val weight: Double) {
        TITLE("Título", 3.0),
        SERIES("Serie", 2.5),
        FILE("Archivo", 2.0),
        WRITER("Guion", 1.6),
        ARTIST("Dibujo", 1.5),
        FOLDER("Carpeta", 1.4),
        PUBLISHER("Editorial", 1.2),
        YEAR("Año", 1.2),
        GENRE("Género", 1.0),
        FORMAT("Formato", 0.8)
    }

    /** Un título preparado para buscar: sus datos ya normalizados. */
    class Entry<T>(val item: T, fields: Map<Field, String?>) {
        internal val fields: List<IndexedField> = fields.mapNotNull { (field, text) ->
            text?.takeIf { it.isNotBlank() }?.let { IndexedField(field, it) }
        }
    }

    internal class IndexedField(val field: Field, val original: String) {
        val tokens: List<String> = tokens(original)
        val joined: String = tokens.joinToString(" ")
        val compact: String = tokens.joinToString("")
    }

    /**
     * Un resultado. [matchedIn] dice dónde coincidió cuando no fue en el
     * título (para enseñar por qué aparece), o null si coincidió en el título.
     */
    data class Hit<T>(val item: T, val score: Double, val matchedIn: Field?, val matchedText: String?)

    /** Prepara un título para buscar en él. */
    fun <T> entry(item: T, fields: Map<Field, String?>): Entry<T> = Entry(item, fields)

    /** Busca [query] y devuelve los que coinciden, el más parecido primero. */
    fun <T> search(entries: List<Entry<T>>, query: String, titleOf: (T) -> String = { "" }): List<Hit<T>> {
        val q = tokens(query)
        if (q.isEmpty()) return emptyList()
        val qJoined = q.joinToString(" ")
        val qCompact = q.joinToString("")
        return entries.mapNotNull { score(it, q, qJoined, qCompact) }
            .sortedWith(compareByDescending<Hit<T>> { it.score }.thenBy { normalize(titleOf(it.item)) })
    }

    private fun <T> score(entry: Entry<T>, q: List<String>, qJoined: String, qCompact: String): Hit<T>? {
        var total = 0.0
        // Dato con más peso, fuera del título, que hizo falta para encontrarlo
        var hint: IndexedField? = null
        var hintScore = 0.0
        for (token in q) {
            var best = 0.0
            var bestField: IndexedField? = null
            var inTitle = false
            for (f in entry.fields) {
                val raw = tokenScore(token, f)
                if (raw > 0 && f.field == Field.TITLE) inTitle = true
                val s = raw * f.field.weight
                if (s > best) { best = s; bestField = f }
            }
            if (bestField == null) return null // todas las palabras tienen que estar
            total += best
            if (!inTitle && best > hintScore) { hint = bestField; hintScore = best }
        }
        // Premios por frase: título igual, que empiece por lo buscado o lo contenga entero
        entry.fields.firstOrNull { it.field == Field.TITLE }?.let { t ->
            total += when {
                t.joined == qJoined || t.compact == qCompact -> 12.0
                t.joined.startsWith(qJoined) || t.compact.startsWith(qCompact) -> 8.0
                " ${t.joined}".contains(" $qJoined") -> 5.0
                t.compact.contains(qCompact) -> 3.0
                else -> 0.0
            }
        }
        return Hit(entry.item, total, hint?.field, hint?.original)
    }

    /** Lo bien que una palabra buscada encaja en un campo (0 si no encaja). */
    internal fun tokenScore(token: String, f: IndexedField): Double {
        var best = 0.0
        val number = token.toNumberOrNull()
        for (t in f.tokens) {
            val s = when {
                t == token -> 3.0
                number != null && number == t.toNumberOrNull() -> 3.0
                (number == null || token.length >= 3) && t.startsWith(token) -> 2.0
                token.length >= 3 && t.contains(token) -> 1.0
                else -> 0.0
            }
            if (s > best) best = s
            if (best == 3.0) return best
        }
        if (best > 0) return best
        // Palabras pegadas o separadas: «spiderman» en «Spider-Man»
        if (token.length >= 4 && f.compact.contains(token)) return 1.5
        // Una errata
        if (token.length >= 4 && number == null && f.tokens.any { closeEnough(token, it) }) return 0.7
        return 0.0
    }

    /**
     * Una errata (dos en palabras largas): letra cambiada, de más, de menos o
     * dos letras al revés. También vale contra el principio de una palabra
     * más larga, para cuando aún se está escribiendo.
     */
    internal fun closeEnough(query: String, word: String): Boolean {
        val allowed = if (query.length >= 8) 2 else 1
        if (word.length + allowed < query.length) return false
        if (distance(query, word) <= allowed) return true
        // «sandmna» contra «sandman» ya está; esto cubre «avengres» contra «avengers»
        // y «spidrem» contra el principio de «spiderman»
        if (word.length > query.length) {
            for (len in (query.length - allowed).coerceAtLeast(1)..minOf(word.length, query.length + allowed)) {
                if (distance(query, word.substring(0, len)) <= allowed) return true
            }
        }
        return false
    }

    /** Distancia de edición con trasposición (Damerau, versión restringida). */
    internal fun distance(a: String, b: String): Int {
        val n = a.length
        val m = b.length
        var prev2 = IntArray(m + 1)
        var prev = IntArray(m + 1) { it }
        var cur = IntArray(m + 1)
        for (i in 1..n) {
            cur[0] = i
            for (j in 1..m) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                var v = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + cost)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) v = minOf(v, prev2[j - 2] + 1)
                cur[j] = v
            }
            val t = prev2; prev2 = prev; prev = cur; cur = t
        }
        return prev[m]
    }

    private fun String.toNumberOrNull(): Int? =
        if (isNotEmpty() && length <= 9 && all { it in '0'..'9' }) toInt() else null

    /** Minúsculas, sin tildes y con los signos cambiados por espacios. */
    fun normalize(text: String): String = tokens(text).joinToString(" ")

    /** Palabras de [text] normalizadas. Separa letras de números: «batman2» → batman, 2. */
    internal fun tokens(text: String): List<String> {
        val decomposed = Normalizer.normalize(text, Normalizer.Form.NFD)
        val out = ArrayList<String>()
        val sb = StringBuilder()
        var lastDigit = false
        fun flush() { if (sb.isNotEmpty()) { out += sb.toString(); sb.setLength(0) } }
        for (ch in decomposed) {
            when {
                Character.getType(ch) == Character.NON_SPACING_MARK.toInt() -> Unit // tildes, diéresis
                ch == 'ß' -> { if (lastDigit) flush(); sb.append("ss"); lastDigit = false }
                Character.isLetter(ch) -> {
                    if (lastDigit) flush()
                    sb.append(ch.lowercaseChar()); lastDigit = false
                }
                Character.isDigit(ch) -> {
                    if (!lastDigit) flush()
                    sb.append(ch); lastDigit = true
                }
                ch == '\'' || ch == '’' -> Unit // «Hawk'Eye», «O’Neil»: el apóstrofo no separa
                else -> flush()
            }
        }
        flush()
        return out
    }
}
