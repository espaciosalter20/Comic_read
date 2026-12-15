package com.comicreader.app.core.reader

import com.comicreader.app.core.reader.GuidedNavigation.LAST
import com.comicreader.app.core.reader.GuidedNavigation.Position
import org.junit.Assert.assertEquals
import org.junit.Test

class GuidedNavigationTest {

    // Página 0: 3 viñetas; página 1: 2; página 2: sin detectar
    private val counts = mapOf(0 to 3, 1 to 2)
    private val count: (Int) -> Int? = { counts[it] }

    @Test
    fun `avanza dentro de la pagina y luego a la siguiente`() {
        assertEquals(Position(0, 1), GuidedNavigation.next(Position(0, 0), 3, count))
        assertEquals(Position(1, 0), GuidedNavigation.next(Position(0, 2), 3, count))
    }

    @Test
    fun `una pagina sin detectar cuenta como una vineta`() {
        assertEquals(Position(2, 0), GuidedNavigation.next(Position(1, 1), 3, count))
        // Última página: no pasa de ahí
        assertEquals(Position(2, 0), GuidedNavigation.next(Position(2, 0), 3, count))
    }

    @Test
    fun `retrocede a la ultima vineta de la pagina anterior`() {
        assertEquals(Position(0, 2), GuidedNavigation.previous(Position(1, 0), count))
        assertEquals(Position(1, 1), GuidedNavigation.previous(Position(2, 0), count))
    }

    @Test
    fun `retroceder a una pagina sin detectar pide su ultima vineta`() {
        val c: (Int) -> Int? = { if (it == 0) null else 2 }
        assertEquals(Position(0, LAST), GuidedNavigation.previous(Position(1, 0), c))
        assertEquals(4, GuidedNavigation.resolve(LAST, 5))
    }

    @Test
    fun `al principio no retrocede`() {
        assertEquals(Position(0, 0), GuidedNavigation.previous(Position(0, 0), count))
    }

    @Test
    fun `avanzar desde la ultima pendiente pasa de pagina`() {
        assertEquals(Position(1, 0), GuidedNavigation.next(Position(0, LAST), 3, count))
    }
}
