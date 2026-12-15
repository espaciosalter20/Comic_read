package com.comicreader.app.core.metadata

/**
 * Lo que se puede deducir del nombre de un archivo de cómic.
 */
data class ParsedName(
    val series: String,
    val number: String? = null,
    val volume: String? = null,
    val year: Int? = null
) {
    /** Texto de búsqueda: serie y, si hay, número. */
    val query: String get() = listOfNotNull(series, number).joinToString(" ")
}

/**
 * Extrae serie, número, volumen y año de nombres típicos de cómics y mangas:
 *
 * - `Saga 012 (2019) (Digital) (Zone-Empire).cbz` → Saga, 12, 2019
 * - `Batman #1 (2016).cbr` → Batman, 1, 2016
 * - `The Amazing Spider-Man v2 045.cbz` → The Amazing Spider-Man, 45, vol. 2
 * - `One Piece v01 c001.cbz`, `Berserk - Vol. 03.cbz`, `Chainsaw Man Chapter 12.cbz`
 * - `[Grupo] Vagabond Tomo 5.cbz`
 *
 * Kotlin puro para poder probarlo en la JVM.
 */
object FilenameParser {

    private val brackets = Regex("""\[[^\]]*\]""")
    private val parens = Regex("""\(([^)]*)\)""")
    private val yearInParens = Regex("""^(19|20)\d{2}$""")
    private val volume = Regex("""(?i)\b(?:v|vol\.?|volume|tomo|t\.)\s*0*(\d+)\b""")
    private val chapter = Regex("""(?i)\b(?:c|ch\.?|chapter|cap\.?|cap[ií]tulo)\s*0*(\d+(?:\.\d+)?)\b""")
    private val hashNumber = Regex("""#\s*0*(\d+(?:\.\d+)?)""")
    private val trailingNumber = Regex("""(?:^|\s)0*(\d{1,4}(?:\.\d+)?)\s*$""")

    fun parse(fileName: String): ParsedName {
        var name = fileName.substringBeforeLast('.', fileName)
            .replace('_', ' ')
            .replace(brackets, " ")

        var year: Int? = null
        parens.findAll(name).forEach { m ->
            val inner = m.groupValues[1].trim()
            if (year == null && yearInParens.matches(inner)) year = inner.toInt()
        }
        name = name.replace(parens, " ")

        val vol = volume.find(name)?.groupValues?.get(1)
        val ch = chapter.find(name)?.groupValues?.get(1)
        val hash = hashNumber.find(name)?.groupValues?.get(1)

        // La serie es lo que hay antes del primer marcador de número
        val cutAt = listOfNotNull(
            volume.find(name)?.range?.first,
            chapter.find(name)?.range?.first,
            hashNumber.find(name)?.range?.first
        ).minOrNull()
        var series = if (cutAt != null) name.substring(0, cutAt) else name
        var number = ch ?: hash

        if (number == null && cutAt == null) {
            trailingNumber.find(series.trim())?.let { m ->
                number = m.groupValues[1]
                series = series.trim().substring(0, m.range.first)
            }
        } else if (number == null && vol != null && ch == null) {
            // "Serie v2 045": número suelto después del volumen
            val afterVol = name.substring(volume.find(name)!!.range.last + 1)
            trailingNumber.find(afterVol.trim())?.let { number = it.groupValues[1] }
        }

        series = series.replace(Regex("""\s+-\s*$"""), "").replace(Regex("""\s+"""), " ").trim().trimEnd('-', ' ')
        return ParsedName(series = series.ifEmpty { fileName }, number = number, volume = vol, year = year)
    }
}
