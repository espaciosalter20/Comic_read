package com.comicreader.app.core.extractors

import com.comicreader.app.core.metadata.BookMetadata
import com.comicreader.app.core.metadata.BookNameParser
import com.comicreader.app.core.metadata.Isbn
import com.comicreader.app.core.metadata.OpfParser
import com.comicreader.app.core.readingmode.ComicInfo
import com.comicreader.app.data.models.ComicFormat
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.lingala.zip4j.ZipFile
import java.io.File

/**
 * Metadatos incrustados en EPUB (content.opf) y PDF (propiedades del
 * documento). Si el archivo no trae ISBN se busca en las primeras y últimas
 * páginas, donde suele estar la página de créditos. Lo que falte se completa
 * con el nombre del archivo.
 */
object BookMetadataReader {

    private const val MAX_TEXT_BYTES = 2 * 1024 * 1024
    private const val FRONT_PAGES = 6
    private const val BACK_PAGES = 3

    fun handles(format: ComicFormat) = format == ComicFormat.EPUB || format == ComicFormat.PDF

    /** @param withFileName completar con lo deducido del nombre (para buscar; no para mostrar). */
    suspend fun read(file: File, format: ComicFormat, withFileName: Boolean = true): BookMetadata? = withContext(Dispatchers.IO) {
        val embedded = runCatching {
            when (format) {
                ComicFormat.EPUB -> epub(file)
                ComicFormat.PDF -> pdf(file)
                else -> null
            }
        }.getOrNull() ?: if (handles(format)) BookMetadata() else return@withContext null
        if (withFileName) embedded.orElse(BookNameParser.parse(file.name)) else embedded
    }

    private fun epub(file: File): BookMetadata? {
        val zip = ZipFile(file)
        fun text(path: String): String? {
            val header = zip.getFileHeader(path) ?: return null
            if (header.uncompressedSize > MAX_TEXT_BYTES) return null
            return zip.getInputStream(header).use { it.readBytes().toString(Charsets.UTF_8) }
        }
        val opfPath = text("META-INF/container.xml")?.let(OpfParser::rootfilePath) ?: return null
        val opf = OpfParser.parse(text(opfPath) ?: return null, opfPath)
        if (opf.metadata.isbn != null) return opf.metadata
        val pages = (opf.spine.take(FRONT_PAGES) + opf.spine.takeLast(BACK_PAGES)).distinct()
        val isbn = pages.firstNotNullOfOrNull { page ->
            runCatching { text(page)?.let { Isbn.find(OpfParser.stripHtml(it)) } }.getOrNull()
        }
        return opf.metadata.copy(isbn = isbn)
    }

    private fun pdf(file: File): BookMetadata = PDDocument.load(file).use { doc ->
        val info = doc.documentInformation
        val meta = BookMetadata(
            title = BookMetadata.cleanTitle(info.title),
            authors = BookMetadata.cleanAuthors(info.author),
            // "Subject" a veces es una sinopsis corta; si es muy corto no aporta
            description = info.subject?.trim()?.takeIf { it.length >= 40 },
            subjects = info.keywords.orEmpty().split(',', ';').map { it.trim() }.filter { it.length >= 2 }
        )
        val pages = doc.numberOfPages
        if (pages == 0) return@use meta
        fun textOf(from: Int, to: Int): String = runCatching {
            PDFTextStripper().apply { startPage = from; endPage = to }.getText(doc)
        }.getOrDefault("")
        val isbn = Isbn.find(textOf(1, minOf(FRONT_PAGES, pages)))
            ?: if (pages > FRONT_PAGES) Isbn.find(textOf(maxOf(FRONT_PAGES + 1, pages - BACK_PAGES + 1), pages)) else null
        meta.copy(isbn = isbn)
    }
}

/** Para reutilizar la ficha: los campos de libro en el formato de ComicInfo. */
fun BookMetadata.toComicInfo() = ComicInfo(
    title = title,
    writer = authors.joinToString(", ").ifEmpty { null },
    publisher = publisher,
    summary = description,
    language = language,
    year = year?.toString(),
    genre = subjects.take(4).joinToString(", ").ifEmpty { null }
)
