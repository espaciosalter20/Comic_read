package com.comicreader.app.core.metadata

/**
 * Limpieza de los textos de Grand Comics Database (comics.org) y detección de
 * títulos en español. Kotlin puro para poder probarlo en la JVM.
 */
object GcdText {

    private val seriesSuffix = Regex("""\s*\((\d{4})[^)]*\bseries\)\s*$""", RegexOption.IGNORE_CASE)
    private val idInUrl = Regex("""/(\d+)/?(?:\?.*)?$""")
    private val bracketNote = Regex("""\s*[\[(][^\])]*[\])]""")

    /** «El Hombre Araña (1980 series)» → («El Hombre Araña», 1980). */
    fun splitSeriesName(seriesName: String): Pair<String, Int?> {
        val m = seriesSuffix.find(seriesName) ?: return seriesName.trim() to null
        return seriesName.substring(0, m.range.first).trim() to m.groupValues[1].toIntOrNull()
    }

    /**
     * Variantes de un nombre de serie para compararlo con el del archivo: GCD
     * suele dar los dos títulos, «The Amazing Spider-Man, el Asombroso Hombre
     * Araña» o «El Hombre Araña / El Asombroso Hombre Araña».
     */
    fun nameVariants(name: String): List<String> =
        (listOf(name) + name.split(Regex("""\s*[,/:]\s*|\s+-\s+""")))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()

    /** Id numérico al final de una URL de la API («…/api/issue/412112/?format=json»). */
    fun idFromUrl(url: String?): Long? = url?.let { idInUrl.find(it)?.groupValues?.get(1)?.toLongOrNull() }

    /**
     * Nombres de un crédito de GCD: «Stan Lee [as Stan]; Steve Ditko (signed)»
     * → [Stan Lee, Steve Ditko]. Quita «None», «?» y notas entre corchetes.
     */
    fun credits(raw: String?): List<String> =
        raw.orEmpty().split(';')
            .map { it.replace(bracketNote, "").replace("?", "").trim() }
            .filter { it.isNotEmpty() && !it.equals("none", ignoreCase = true) && !it.equals("various", ignoreCase = true) }

    /** «48.000» → 48. */
    fun pageCount(raw: String?): Int? = raw?.toDoubleOrNull()?.toInt()?.takeIf { it > 0 }

    private val spanishWords = setOf(
        "el", "la", "los", "las", "del", "y", "de", "en", "contra", "nuevo", "nueva", "nuevos",
        "historia", "historias", "aventuras", "presenta", "especial", "coleccion", "edicion",
        "tomo", "numero", "integral", "clasicos", "biblioteca", "obras", "completas"
    )

    /**
     * Si el nombre de la serie parece estar en español: letras propias
     * (ñ, ¿, ¡, vocales con tilde), un título que el diccionario conoce o
     * palabras habituales en español.
     */
    fun looksSpanish(name: String, languageIso: String? = null): Boolean {
        languageIso?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }?.let { return it.startsWith("es") }
        if (name.any { it in "ñÑ¿¡áéíóúÁÉÍÓÚ" }) return true
        if (SpanishTitles.toEnglish(name) != null) return true
        val words = name.lowercase().split(Regex("""[^\p{L}]+""")).filter { it.isNotEmpty() }
        return words.count { it in spanishWords } >= 1 && words.size >= 2
    }
}
