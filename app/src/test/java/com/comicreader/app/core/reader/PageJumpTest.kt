package com.comicreader.app.core.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PageJumpTest {

    @Test
    fun `convierte el numero de pagina a indice`() {
        assertEquals(0, PageJump.parse("1", 24))
        assertEquals(23, PageJump.parse("24", 24))
        assertEquals(9, PageJump.parse(" 10 ", 24))
    }

    @Test
    fun `rechaza paginas fuera del comic o texto no numerico`() {
        assertNull(PageJump.parse("0", 24))
        assertNull(PageJump.parse("25", 24))
        assertNull(PageJump.parse("", 24))
        assertNull(PageJump.parse("abc", 24))
        assertNull(PageJump.parse("-3", 24))
        assertNull(PageJump.parse("1", 0))
    }

    @Test
    fun `deja solo cifras y limita la longitud`() {
        assertEquals("12", PageJump.sanitize("1a2", 300))
        assertEquals("123", PageJump.sanitize("12345", 300))
        assertEquals("9", PageJump.sanitize("99", 9))
    }
}
