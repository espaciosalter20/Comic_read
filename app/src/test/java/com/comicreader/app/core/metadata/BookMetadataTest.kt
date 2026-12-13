package com.comicreader.app.core.metadata

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IsbnTest {
    @Test fun validIsbn13WithHyphens() = assertEquals("9780441172719", Isbn.normalize("978-0-441-17271-9"))
    @Test fun isbn10IsConvertedTo13() = assertEquals("9780441172719", Isbn.normalize("0-441-17271-7"))
    @Test fun isbn10WithX() = assertEquals("9780804429573", Isbn.normalize("0-8044-2957-X"))
    @Test fun badChecksumIsRejected() = assertNull(Isbn.normalize("978-0-441-17271-8"))

    @Test fun findsLabeledIsbnInCopyrightPage() {
        val page = "© 2019 Editorial X. Primera edición.\nISBN: 978-84-17347-29-1\nDepósito legal: M-1234-2019"
        assertEquals("9788417347291", Isbn.find(page))
    }

    @Test fun findsBareIsbn13AndIgnoresOtherNumbers() {
        val text = "Tel. 912345678901 ... 9780441172719 ... 1234567890123"
        assertEquals(listOf("9780441172719"), Isbn.findAll(text))
    }

    @Test fun queryThatIsAnIsbn() {
        assertEquals("9780441172719", Isbn.fromQuery("isbn:978-0441172719"))
        assertNull(Isbn.fromQuery("Dune Frank Herbert"))
    }
}

class OpfParserTest {
    private val container = """<?xml version="1.0"?><container><rootfiles>
        <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles></container>"""

    private val opf = """<package xmlns:dc="http://purl.org/dc/elements/1.1/"><metadata>
        <dc:title>Cien años de soledad</dc:title>
        <dc:creator opf:role="aut">García Márquez, Gabriel</dc:creator>
        <dc:publisher>Penguin &amp; Random House</dc:publisher>
        <dc:language>es</dc:language>
        <dc:identifier id="uuid">urn:uuid:1234</dc:identifier>
        <dc:identifier opf:scheme="ISBN">urn:isbn:9780307474728</dc:identifier>
        <dc:date>2009-03-01</dc:date>
        <dc:description>&lt;p&gt;Una saga &lt;b&gt;familiar&lt;/b&gt;.&lt;/p&gt;</dc:description>
        <dc:subject>Ficción</dc:subject>
      </metadata>
      <manifest><item id="c1" href="Text/cap%201.xhtml" media-type="application/xhtml+xml"/>
        <item id="cr" href="Text/creditos.xhtml" media-type="application/xhtml+xml"/></manifest>
      <spine><itemref idref="cr"/><itemref idref="c1"/></spine></package>"""

    @Test fun findsRootfile() = assertEquals("OEBPS/content.opf", OpfParser.rootfilePath(container))

    @Test fun readsDublinCore() {
        val m = OpfParser.parse(opf, "OEBPS/content.opf").metadata
        assertEquals("Cien años de soledad", m.title)
        assertEquals(listOf("García Márquez, Gabriel"), m.authors)
        assertEquals("Penguin & Random House", m.publisher)
        assertEquals("es", m.language)
        assertEquals("9780307474728", m.isbn)
        assertEquals(2009, m.year)
        assertEquals("Una saga familiar.", m.description)
        assertEquals(listOf("Ficción"), m.subjects)
    }

    @Test fun spineIsResolvedAgainstOpfFolder() {
        assertEquals(listOf("OEBPS/Text/creditos.xhtml", "OEBPS/Text/cap 1.xhtml"), OpfParser.parse(opf, "OEBPS/content.opf").spine)
    }
}

class BookMetadataTest {
    @Test fun junkPdfTitlesAreDropped() {
        assertNull(BookMetadata.cleanTitle("Microsoft Word - informe final.docx"))
        assertNull(BookMetadata.cleanTitle("untitled"))
        assertEquals("El nombre del viento", BookMetadata.cleanTitle(" El nombre del viento "))
    }

    @Test fun authorsAreSplit() {
        assertEquals(listOf("Neil Gaiman", "Terry Pratchett"), BookMetadata.cleanAuthors("Neil Gaiman & Terry Pratchett"))
        assertEquals(listOf("Tolkien, J. R. R."), BookMetadata.cleanAuthors("Tolkien, J. R. R."))
        assertEquals(emptyList<String>(), BookMetadata.cleanAuthors("Administrator"))
    }

    @Test fun yearFromPdfDate() = assertEquals(2019, BookMetadata.yearOf("D:20190501120000+02'00'"))

    @Test fun fileNameGivesTitleAndYear() {
        val m = BookNameParser.parse("Patrick Rothfuss - El nombre del viento (2007) [epub].epub")
        assertEquals("Patrick Rothfuss - El nombre del viento", m.title)
        assertEquals(2007, m.year)
    }

    @Test fun fileNameWithIsbn() = assertEquals("9780441172719", BookNameParser.parse("9780441172719.pdf").isbn)

    @Test fun embeddedWinsOverFileName() {
        val merged = BookMetadata(title = "Dune").orElse(BookMetadata(title = "dune_v2", year = 1965))
        assertEquals("Dune", merged.title)
        assertEquals(1965, merged.year)
    }
}
