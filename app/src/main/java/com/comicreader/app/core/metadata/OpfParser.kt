package com.comicreader.app.core.metadata

/**
 * Lee el content.opf de un EPUB: metadatos Dublin Core y el orden de lectura.
 * Es la misma información que expone Readium, leída sin abrir la publicación
 * entera para que la biblioteca vaya rápida. Kotlin puro.
 */
object OpfParser {

    data class Opf(val metadata: BookMetadata, val spine: List<String>)

    /** Ruta del OPF dentro del ZIP, según META-INF/container.xml. */
    fun rootfilePath(containerXml: String): String? =
        Regex("""<(?:\w+:)?rootfile\b[^>]*\bfull-path\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .find(containerXml)?.groupValues?.get(1)

    fun parse(opf: String, opfPath: String = ""): Opf {
        val identifiers = all(opf, "identifier")
        val isbn = identifiers.firstNotNullOfOrNull { Isbn.normalize(it.removePrefix("urn:isbn:")) }
            ?: Isbn.find(identifiers.joinToString(" "))
        val metadata = BookMetadata(
            title = BookMetadata.cleanTitle(all(opf, "title").firstOrNull()),
            authors = all(opf, "creator").flatMap { BookMetadata.cleanAuthors(it) }.distinct(),
            publisher = all(opf, "publisher").firstOrNull(),
            language = all(opf, "language").firstOrNull(),
            description = all(opf, "description").firstOrNull()?.let(::stripHtml)?.ifEmpty { null },
            isbn = isbn,
            year = BookMetadata.yearOf(all(opf, "date").firstOrNull()),
            subjects = all(opf, "subject").distinct()
        )
        return Opf(metadata, spine(opf, opfPath.substringBeforeLast('/', "")))
    }

    /** Valores de dc:<name>, sin espacios sobrantes ni entidades XML. */
    private fun all(opf: String, name: String): List<String> =
        Regex("""<dc:$name\b[^>]*>(.*?)</dc:$name>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .findAll(opf)
            .map { unescape(it.groupValues[1].replace(Regex("""<!\[CDATA\[(.*?)]]>""", RegexOption.DOT_MATCHES_ALL), "$1")).trim() }
            .filter { it.isNotEmpty() }
            .toList()

    private fun spine(opf: String, baseDir: String): List<String> {
        val manifest = Regex("""<(?:\w+:)?item\b[^>]*>""", RegexOption.IGNORE_CASE).findAll(opf).mapNotNull { m ->
            val tag = m.value
            val id = attr(tag, "id") ?: return@mapNotNull null
            val href = attr(tag, "href") ?: return@mapNotNull null
            id to href
        }.toMap()
        return Regex("""<(?:\w+:)?itemref\b[^>]*>""", RegexOption.IGNORE_CASE).findAll(opf).mapNotNull { m ->
            attr(m.value, "idref")?.let(manifest::get)?.let { href ->
                val decoded = java.net.URLDecoder.decode(href.substringBefore('#'), "UTF-8")
                if (baseDir.isEmpty()) decoded else "$baseDir/$decoded"
            }
        }.toList()
    }

    private fun attr(tag: String, name: String): String? =
        Regex("""\b$name\s*=\s*["']([^"']*)["']""", RegexOption.IGNORE_CASE).find(tag)?.groupValues?.get(1)

    fun stripHtml(s: String) = unescape(
        s.replace(Regex("""(?i)<br\s*/?>|</p>"""), "\n").replace(Regex("""<[^>]+>"""), "")
    ).replace(Regex("""[ \t]+"""), " ").replace(Regex("""\n\s*\n+"""), "\n\n").trim()

    private fun unescape(s: String) = s
        .replace("&lt;", "<").replace("&gt;", ">")
        .replace("&quot;", "\"").replace("&apos;", "'").replace("&#39;", "'")
        .replace("&nbsp;", " ").replace("&amp;", "&")
}
