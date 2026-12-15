package com.comicreader.app.core.library

import com.comicreader.app.core.library.LibrarySearch.Field
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibrarySearchTest {

    private data class Book(val title: String, val fields: Map<Field, String?> = emptyMap())

    private val library = listOf(
        Book("Batman: Año Uno", mapOf(Field.WRITER to "Frank Miller", Field.ARTIST to "David Mazzucchelli", Field.YEAR to "1987")),
        Book("Batman 012", mapOf(Field.FILE to "Batman #012 (2016).cbz", Field.FOLDER to "Batman (2016)")),
        Book("The Amazing Spider-Man 001"),
        Book("Watchmen", mapOf(Field.WRITER to "Alan Moore", Field.PUBLISHER to "DC Comics")),
        Book("Sandman", mapOf(Field.WRITER to "Neil Gaiman", Field.GENRE to "Fantasía")),
        Book("La Cosa del Pantano", mapOf(Field.WRITER to "Alan Moore", Field.SERIES to "Swamp Thing")),
        Book("Daredevil: Born Again", mapOf(Field.WRITER to "Frank Miller")),
        Book("Ōkami no Monogatari"),
        Book("Mortadelo y Filemón")
    )

    private val entries = library.map { b -> LibrarySearch.entry(b, mapOf(Field.TITLE to b.title) + b.fields) }

    private fun titles(query: String) = LibrarySearch.search(entries, query) { it.title }.map { it.item.title }
    private fun hit(query: String, title: String) =
        LibrarySearch.search(entries, query) { it.title }.first { it.item.title == title }

    @Test fun emptyQueryFindsNothing() {
        assertEquals(emptyList<String>(), titles("   "))
        assertEquals(emptyList<String>(), titles("¿?"))
    }

    @Test fun ignoresCaseAccentsAndSigns() {
        assertEquals(listOf("Mortadelo y Filemón"), titles("FILEMON"))
        assertEquals(listOf("Ōkami no Monogatari"), titles("okami"))
        assertTrue("Batman: Año Uno" in titles("batman ano uno"))
    }

    @Test fun prefixWorksWhileTyping() {
        assertEquals(listOf("Batman 012", "Batman: Año Uno"), titles("bat").sorted())
        assertEquals(listOf("Watchmen"), titles("watc"))
    }

    @Test fun wordsInAnyOrderAndAcrossFields() {
        assertEquals(listOf("Batman: Año Uno"), titles("miller batman"))
        assertEquals(listOf("La Cosa del Pantano", "Watchmen").sorted(), titles("alan moore").sorted())
        assertEquals(listOf("La Cosa del Pantano"), titles("moore swamp"))
    }

    @Test fun gluedOrSplitWords() {
        assertEquals(listOf("The Amazing Spider-Man 001"), titles("spiderman"))
        assertEquals(listOf("The Amazing Spider-Man 001"), titles("spider man"))
        assertEquals(listOf("The Amazing Spider-Man 001"), titles("amazing spiderman 1"))
    }

    @Test fun numbersIgnoreZerosAndHash() {
        assertEquals(listOf("Batman 012"), titles("batman #12"))
        assertEquals(listOf("Batman 012"), titles("batman 12"))
        assertEquals(listOf("Batman: Año Uno"), titles("1987"))
        assertEquals(listOf("Batman 012"), titles("batman 2016"))
    }

    @Test fun forgivesOneTypo() {
        assertEquals(listOf("Sandman"), titles("sandmna"))
        assertEquals(listOf("Watchmen"), titles("wacthmen"))
        assertTrue("Daredevil: Born Again" in titles("daredevli"))
        assertEquals(listOf("The Amazing Spider-Man 001"), titles("amazng"))
    }

    @Test fun doesNotMatchUnrelated() {
        assertEquals(emptyList<String>(), titles("superman"))
        assertEquals(emptyList<String>(), titles("batman moore"))
    }

    @Test fun titleMatchesRankAboveOtherFields() {
        val extra = entries + LibrarySearch.entry(
            Book("Historias de Gotham"), mapOf(Field.TITLE to "Historias de Gotham", Field.SERIES to "Batman")
        )
        val result = LibrarySearch.search(extra, "batman") { it.title }.map { it.item.title }
        assertEquals("Historias de Gotham", result.last())
    }

    @Test fun startOfTitleRanksFirst() {
        val result = titles("man")
        // «Mortadelo» no; «Sandman», «Watchmen», «Spider-Man», «Batman» sí
        assertEquals("The Amazing Spider-Man 001", result.first())
    }

    @Test fun explainsWhereItMatchedWhenNotInTitle() {
        val h = hit("gaiman", "Sandman")
        assertEquals(Field.WRITER, h.matchedIn)
        assertEquals("Neil Gaiman", h.matchedText)
        assertNull(hit("sandman", "Sandman").matchedIn)
    }

    @Test fun tokensSplitLettersFromDigits() {
        assertEquals(listOf("x", "men", "2099"), LibrarySearch.tokens("X-Men2099"))
        assertEquals(listOf("o", "neil"), LibrarySearch.tokens("O. Neil"))
        assertEquals(listOf("oneil"), LibrarySearch.tokens("O’Neil"))
    }

    @Test fun distanceCountsTranspositionAsOne() {
        assertEquals(1, LibrarySearch.distance("batmna", "batman"))
        assertEquals(3, LibrarySearch.distance("kitten", "sitting"))
        assertEquals(0, LibrarySearch.distance("", ""))
    }
}
