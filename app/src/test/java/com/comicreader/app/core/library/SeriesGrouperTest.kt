package com.comicreader.app.core.library

import org.junit.Assert.assertEquals
import org.junit.Test

class SeriesGrouperTest {

    /** Ruta «Carpeta/archivo» o solo «archivo» si no hay carpeta. */
    private fun piles(vararg paths: String): Map<String, List<String>> =
        SeriesGrouper.group(
            paths.toList(),
            fileName = { it.substringAfterLast('/') },
            folder = { p -> p.substringBeforeLast('/', "").takeIf { it.isNotEmpty() }?.substringAfterLast('/') }
        ).associate { g -> g.name to g.items.map { it.substringAfterLast('/') } }

    @Test fun `cada subcarpeta de serie es una pila`() {
        val result = piles(
            "Saga/Saga 001.cbz", "Saga/Saga 002.cbz",
            "Batman/Batman #1 (2016).cbr", "Batman/Batman Annual 01.cbr",
            "Watchmen/01.cbz", "Watchmen/02.cbz"
        )
        assertEquals(setOf("Saga", "Batman", "Watchmen"), result.keys)
        assertEquals(listOf("Batman #1 (2016).cbr", "Batman Annual 01.cbr"), result["Batman"])
    }

    @Test fun `volumenes de una saga en carpetas distintas se juntan`() {
        val result = piles(
            "Saga Vol. 1 (2012)/Saga 001.cbz",
            "Saga Vol. 2 (2013)/Saga 007.cbz",
            "Saga Vol. 1 (2012)/Saga 002.cbz"
        )
        assertEquals(listOf("Saga"), result.keys.toList())
        assertEquals(listOf("Saga 001.cbz", "Saga 002.cbz", "Saga 007.cbz"), result["Saga"])
    }

    @Test fun `carpeta contenedora se reparte por serie del nombre`() {
        val result = piles(
            "Download/Invincible 001.cbz", "Download/Invincible 002.cbz",
            "Download/Hellboy - Tomo 3.cbr", "Download/Hellboy - Tomo 4.cbr",
            "Download/Maus.pdf"
        )
        assertEquals(listOf("Invincible 001.cbz", "Invincible 002.cbz"), result["Invincible"])
        assertEquals(listOf("Hellboy - Tomo 3.cbr", "Hellboy - Tomo 4.cbr"), result["Hellboy"])
        assertEquals(listOf("Maus.pdf"), result["Download"])
    }

    @Test fun `editorial con varias series no es una sola pila`() {
        val result = piles("Marvel/Avengers 01.cbz", "Marvel/Avengers 02.cbz", "Marvel/X-Men 01.cbz", "Marvel/X-Men 02.cbz")
        assertEquals(setOf("Avengers", "X-Men"), result.keys)
    }

    @Test fun `suelto en descargas se une a su serie`() {
        val result = piles("Saga/Saga 001.cbz", "Saga/Saga 002.cbz", "Download/Saga 003.cbz")
        assertEquals(listOf("Saga"), result.keys.toList())
        assertEquals(3, result["Saga"]!!.size)
    }

    @Test fun `carpeta con nombre distinto al de sus archivos sigue siendo una pila`() {
        val result = piles("Watchmen/Alan Moore - 01.cbz", "Watchmen/Alan Moore - 02.cbz")
        assertEquals(listOf("Watchmen"), result.keys.toList())
    }

    @Test fun `archivos sin carpeta`() {
        val result = piles("Berserk v01.cbz", "Berserk v02.cbz", "Akira.cbz")
        assertEquals(listOf("Berserk v01.cbz", "Berserk v02.cbz"), result["Berserk"])
        assertEquals(listOf("Akira.cbz"), result["Sueltos"])
    }

    @Test fun `orden natural y orden de pilas por aparicion`() {
        val groups = SeriesGrouper.group(
            listOf("B/B 10.cbz", "A/A 1.cbz", "B/B 2.cbz"),
            fileName = { it.substringAfter('/') },
            folder = { it.substringBefore('/') }
        )
        assertEquals(listOf("B", "A"), groups.map { it.name })
        assertEquals(listOf("B/B 2.cbz", "B/B 10.cbz"), groups[0].items)
    }

    @Test fun `nombre de saga desde la carpeta`() {
        assertEquals("Saga", SeriesGrouper.folderSeriesName("Saga Vol. 2 (2013) [Digital]"))
        assertEquals("One Piece", SeriesGrouper.folderSeriesName("One Piece - Tomo 05"))
        assertEquals("Spider-Man 2099", SeriesGrouper.folderSeriesName("Spider-Man 2099"))
        assertEquals("La Casa de Papel", SeriesGrouper.folderSeriesName("La_Casa_de_Papel"))
    }
}
