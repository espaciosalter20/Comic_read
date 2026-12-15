package com.comicreader.app.core.metadata

/**
 * Metadatos de un libro (EPUB o PDF): los que trae el propio archivo o los
 * deducidos del nombre. Kotlin puro.
 */
data class BookMetadata(
    val title: String? = null,
    val authors: List<String> = emptyList(),
    val publisher: String? = null,
    val language: String? = null,
    val description: String? = null,
    val isbn: String? = null,
    val year: Int? = null,
    val subjects: List<String> = emptyList()
) {
    val isEmpty: Boolean get() = title == null && authors.isEmpty() && isbn == null

    /** Rellena los huecos con [other]. */
    fun orElse(other: BookMetadata) = BookMetadata(
        title = title ?: other.title,
        authors = authors.ifEmpty { other.authors },
        publisher = publisher ?: other.publisher,
        language = language ?: other.language,
        description = description ?: other.description,
        isbn = isbn ?: other.isbn,
        year = year ?: other.year,
        subjects = subjects.ifEmpty { other.subjects }
    )

    companion object {
        private val junkTitle = Regex(
            """(?i)^(untitled|sin t[ií]tulo|document\d*|microsoft word.*|.*\.(docx?|pdf|indd|qxd|tex|rtf|odt)|\d+|unknown|desconocido|title)$"""
        )
        private val junkAuthor = Regex("""(?i)^(unknown|desconocido|admin(istrator)?|user|usuario|owner|calibre.*)$""")

        /** Quita los títulos que ponen los programas en lugar del título real. */
        fun cleanTitle(raw: String?): String? =
            raw?.trim()?.takeIf { it.length >= 2 && !junkTitle.matches(it) }

        fun cleanAuthors(raw: String?): List<String> =
            raw.orEmpty().split(';', '&', '\n').flatMap { part ->
                // "Apellido, Nombre" es un autor; "A, B y C" son varios
                if (part.count { it == ',' } == 1 && !part.contains(" y ") && !part.contains(" and ")) listOf(part)
                else part.split(Regex(""",| y | and """))
            }.map { it.trim() }.filter { it.length >= 2 && !junkAuthor.matches(it) }.distinct()

        /** Año de una fecha libre ("2019-05-01", "D:20190501...", "May 2019"). */
        fun yearOf(raw: String?): Int? =
            raw?.let { Regex("""(1[5-9]\d{2}|20\d{2})""").find(it)?.value?.toInt() }
    }
}

/**
 * Lo que se deduce del nombre de un libro: `Autor - Título (2019).epub`,
 * `Título - Autor.pdf`, `Título_ Subtítulo.epub`...
 */
object BookNameParser {
    private val brackets = Regex("""\[[^\]]*\]|\{[^}]*\}""")
    private val parens = Regex("""\(([^)]*)\)""")

    fun parse(fileName: String): BookMetadata {
        var name = fileName.substringBeforeLast('.', fileName).replace('_', ' ')
        var year: Int? = null
        parens.findAll(name).forEach { m -> if (year == null) year = BookMetadata.yearOf(m.groupValues[1]) }
        name = name.replace(brackets, " ").replace(parens, " ")
        Isbn.find(name)?.let { isbn ->
            return BookMetadata(isbn = isbn, year = year)
        }
        val clean = name.replace(Regex("""\s+"""), " ").trim(' ', '-', '.')
        return BookMetadata(title = clean.ifEmpty { null }, year = year)
    }
}
