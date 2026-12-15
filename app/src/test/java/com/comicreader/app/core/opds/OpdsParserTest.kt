package com.comicreader.app.core.opds

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpdsParserTest {

    private fun feed(xml: String, url: String) = OpdsParser.parseFeed(xml.trimIndent().byteInputStream(), url)

    // Raíz de Komga (navegación) con búsqueda OpenSearch
    private val komgaRoot = """
        <?xml version="1.0" encoding="UTF-8"?>
        <feed xmlns="http://www.w3.org/2005/Atom" xmlns:opds="http://opds-spec.org/2010/catalog">
          <id>root</id>
          <title>Komga OPDS catalog</title>
          <link type="application/atom+xml;profile=opds-catalog;kind=navigation" rel="self" href="/opds/v1.2/catalog"/>
          <link type="application/opensearchdescription+xml" rel="search" href="/opds/v1.2/search"/>
          <entry>
            <title>Keep Reading</title>
            <id>keepReading</id>
            <link type="application/atom+xml;profile=opds-catalog;kind=acquisition" rel="subsection" href="/opds/v1.2/keep-reading"/>
          </entry>
          <entry>
            <title>All series</title>
            <id>allSeries</id>
            <link type="application/atom+xml;profile=opds-catalog;kind=navigation" rel="subsection" href="series"/>
          </entry>
        </feed>
    """

    // Una serie de Komga: títulos con miniatura, adquisición y paginación
    private val komgaSeries = """
        <feed xmlns="http://www.w3.org/2005/Atom" xmlns:pse="http://vaemendis.net/opds-pse/ns">
          <title>Saga</title>
          <link rel="next" type="application/atom+xml" href="/opds/v1.2/series/0F1?page=1"/>
          <entry>
            <title>Saga 001</title>
            <id>0A1</id>
            <author><name>Brian K. Vaughan</name></author>
            <content type="text">Alana &amp; Marko.</content>
            <link type="image/jpeg" rel="http://opds-spec.org/image" href="/opds/v1.2/books/0A1/thumbnail"/>
            <link type="image/jpeg" rel="http://opds-spec.org/image/thumbnail" href="/opds/v1.2/books/0A1/thumbnail/small"/>
            <link type="application/zip" rel="http://opds-spec.org/acquisition" href="/opds/v1.2/books/0A1/file/Saga%20001.cbz"/>
            <link type="image/jpeg" rel="http://vaemendis.net/opds-pse/stream" href="/api/v1/books/0A1/pages/{pageNumber}" pse:count="22"/>
          </entry>
          <entry>
            <title>Saga 002</title>
            <id>0A2</id>
            <link type="application/x-rar-compressed" rel="http://opds-spec.org/acquisition" href="/opds/v1.2/books/0A2/file/Saga%20002.cbr"/>
          </entry>
        </feed>
    """

    // Calibre-Web: varios formatos por libro, búsqueda con plantilla directa, HTML en el resumen
    private val calibreWeb = """
        <feed xmlns="http://www.w3.org/2005/Atom" xmlns:dcterms="http://purl.org/dc/terms/">
          <title>Calibre-Web</title>
          <link rel="search" href="/opds/search/{searchTerms}" type="application/atom+xml"/>
          <entry>
            <title>Watchmen</title>
            <id>urn:uuid:1234</id>
            <author><name>Alan Moore</name></author>
            <author><name>Dave Gibbons</name></author>
            <summary type="html">&lt;p&gt;Who watches&lt;br/&gt;the watchmen?&lt;/p&gt;</summary>
            <link type="image/jpeg" href="/opds/cover/5" rel="http://opds-spec.org/image"/>
            <link type="image/jpeg" href="/opds/cover/5" rel="http://opds-spec.org/image/thumbnail"/>
            <link rel="http://opds-spec.org/acquisition" href="/opds/download/5/pdf/" length="104857600" title="PDF" type="application/pdf"/>
            <link rel="http://opds-spec.org/acquisition" href="/opds/download/5/epub/" length="2048" type="application/epub+zip"/>
            <link rel="http://opds-spec.org/acquisition" href="/opds/download/5/cbz/" type="application/x-cbz"/>
          </entry>
        </feed>
    """

    @Test fun navigationFeedResolvesLinksAndSearch() {
        val f = feed(komgaRoot, "http://192.168.1.10:25600/opds/v1.2/catalog")
        assertEquals("Komga OPDS catalog", f.title)
        assertFalse(f.isAcquisition)
        assertEquals(2, f.entries.size)
        assertEquals("http://192.168.1.10:25600/opds/v1.2/keep-reading", f.entries[0].navigationUrl)
        assertEquals("http://192.168.1.10:25600/opds/v1.2/series", f.entries[1].navigationUrl)
        assertEquals(OpdsSearch.Description("http://192.168.1.10:25600/opds/v1.2/search"), f.search)
        assertNull(f.nextUrl)
    }

    @Test fun acquisitionFeedReadsBooks() {
        val f = feed(komgaSeries, "https://komga.example.com/opds/v1.2/series/0F1")
        assertTrue(f.isAcquisition)
        assertEquals("https://komga.example.com/opds/v1.2/series/0F1?page=1", f.nextUrl)
        val first = f.entries[0]
        assertEquals("Brian K. Vaughan", first.author)
        assertEquals("Alana & Marko.", first.summary)
        assertEquals("https://komga.example.com/opds/v1.2/books/0A1/thumbnail/small", first.coverUrl)
        assertNull(first.navigationUrl)
        assertEquals(1, first.acquisitions.size)
        assertEquals("cbz", first.acquisitions[0].extension)
        assertEquals("cbr", f.entries[1].acquisitions[0].extension)
    }

    @Test fun calibreWebFormatsSummaryAndTemplate() {
        val f = feed(calibreWeb, "http://nas.local:8083/opds/new")
        val book = f.entries.single()
        assertEquals("Alan Moore, Dave Gibbons", book.author)
        assertEquals("Who watches\nthe watchmen?", book.summary)
        assertEquals(listOf("pdf", "epub", "cbz"), book.acquisitions.map { it.extension })
        assertEquals(104857600L, book.acquisitions[0].length)
        assertEquals(listOf("CBZ", "EPUB", "PDF"), OpdsFiles.sorted(book.acquisitions).map { it.label })
        val search = f.search as OpdsSearch.Template
        assertEquals("http://nas.local:8083/opds/search/spider%20man", search.urlFor("spider man"))
    }

    @Test fun openSearchDescriptionGivesAtomTemplate() {
        val osd = """
            <OpenSearchDescription xmlns="http://a9.com/-/spec/opensearch/1.1/">
              <ShortName>Search</ShortName>
              <Url type="text/html" template="/search?q={searchTerms}"/>
              <Url type="application/atom+xml;profile=opds-catalog;kind=acquisition" template="/opds/v1.2/series?search={searchTerms}&amp;page={startPage?}"/>
            </OpenSearchDescription>
        """.trimIndent()
        val t = OpdsParser.parseOpenSearch(osd.byteInputStream(), "http://h:25600/opds/v1.2/search")!!
        assertEquals("http://h:25600/opds/v1.2/series?search=batman&page=", t.urlFor("batman"))
    }

    @Test(expected = OpdsParser.NotOpdsException::class)
    fun htmlIsRejected() {
        feed("<html xmlns=\"http://www.w3.org/1999/xhtml\"><body/></html>", "http://h/")
    }

    @Test fun fileNames() {
        assertEquals(
            "Saga 001.cbz",
            OpdsFiles.fileName("attachment; filename*=UTF-8''Saga%20001.cbz", "http://h/x", "Saga", "cbz")
        )
        assertEquals("Watchmen.cbz", OpdsFiles.fileName("attachment; filename=\"Watchmen.cbz\"", "http://h/d/5/cbz/", "W", "cbz"))
        // Calibre-Web: la URL no trae nombre → título + extensión
        assertEquals("Watchmen_ Edición.epub", OpdsFiles.fileName(null, "http://h/opds/download/5/epub/", "Watchmen: Edición", "epub"))
        assertEquals("Saga 002.cbr", OpdsFiles.fileName(null, "http://h/books/0A2/file/Saga%20002.cbr", "x", "cbr"))
    }

    @Test fun extensionPrefersUrlThenMime() {
        assertEquals("cbr", OpdsFiles.extensionFor("application/zip", "/file/a.cbr"))
        assertEquals("cbz", OpdsFiles.extensionFor("application/zip", "/download/5/"))
        assertEquals("epub", OpdsFiles.extensionFor("application/epub+zip; charset=x", "/d/5/epub/"))
        assertEquals(3L * 1024 * 1024 / 2, OpdsFiles.parseExtent("1.5 MB"))
    }

    @Test fun candidateUrlsAddsCommonPaths() {
        assertEquals(
            listOf(
                "http://192.168.1.5:25600",
                "http://192.168.1.5:25600/opds/v1.2/catalog",
                "http://192.168.1.5:25600/opds",
                "http://192.168.1.5:25600/opds-catalog"
            ),
            OpdsFiles.candidateUrls(" 192.168.1.5:25600 ")
        )
        assertEquals(listOf("https://a.b/opds"), OpdsFiles.candidateUrls("https://a.b/opds"))
    }
}
