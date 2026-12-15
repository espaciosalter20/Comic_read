package com.comicreader.app.data.preferences

import com.comicreader.app.data.models.ComicFormat
import org.junit.Assert.assertEquals
import org.junit.Test

class LibrarySectionTest {

    private fun formatsIn(section: LibrarySection) =
        ComicFormat.entries.filter(section::matches).toSet()

    @Test
    fun `cómics agrupa los archivos de imágenes`() {
        assertEquals(
            setOf(ComicFormat.CBR, ComicFormat.CBZ, ComicFormat.ZIP, ComicFormat.RAR, ComicFormat.IMAGE),
            formatsIn(LibrarySection.COMICS)
        )
    }

    @Test
    fun `ebooks agrupa PDF y EPUB`() {
        assertEquals(setOf(ComicFormat.PDF, ComicFormat.EPUB), formatsIn(LibrarySection.EBOOKS))
    }

    @Test
    fun `todo incluye todos los formatos y las secciones no se solapan`() {
        assertEquals(ComicFormat.entries.toSet(), formatsIn(LibrarySection.ALL))
        assertEquals(
            ComicFormat.entries.toSet(),
            formatsIn(LibrarySection.COMICS) + formatsIn(LibrarySection.EBOOKS)
        )
        assertEquals(emptySet<ComicFormat>(), formatsIn(LibrarySection.COMICS) intersect formatsIn(LibrarySection.EBOOKS))
    }
}
