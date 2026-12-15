package com.comicreader.app.core.metadata

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GcdTextTest {

    @Test fun `separa el anio de la serie`() {
        assertEquals("El Hombre Araña" to 1980, GcdText.splitSeriesName("El Hombre Araña (1980 series)"))
        assertEquals("El Asombroso Hombre Araña" to 1980, GcdText.splitSeriesName("El Asombroso Hombre Araña (1980 ? series)"))
        assertEquals("Saga" to null, GcdText.splitSeriesName("Saga"))
    }

    @Test fun `variantes de nombres dobles`() {
        val v = GcdText.nameVariants("The Amazing Spider-Man, el Asombroso Hombre Araña")
        assertTrue("el Asombroso Hombre Araña" in v)
        assertTrue("The Amazing Spider-Man" in v)
        assertTrue("El Asombroso Hombre Araña" in GcdText.nameVariants("El Hombre Araña / El Asombroso Hombre Araña"))
    }

    @Test fun `un nombre doble puntua alto contra el titulo espanol`() {
        val parsed = ParsedName("El Asombroso Hombre Araña", "12")
        val names = GcdText.nameVariants("The Amazing Spider-Man, el Asombroso Hombre Araña")
        assertTrue(MatchScorer.score(parsed, names, "12") >= MatchScorer.AUTO_ACCEPT)
    }

    @Test fun `id al final de la url`() {
        assertEquals(412112L, GcdText.idFromUrl("https://www.comics.org/api/issue/412112/?format=json"))
        assertEquals(29310L, GcdText.idFromUrl("https://www.comics.org/api/series/29310/"))
        assertNull(GcdText.idFromUrl(null))
    }

    @Test fun `limpia creditos`() {
        assertEquals(listOf("Stan Lee", "Steve Ditko"), GcdText.credits("Stan Lee [as Stan]; Steve Ditko (signed)"))
        assertEquals(emptyList<String>(), GcdText.credits("None"))
        assertEquals(emptyList<String>(), GcdText.credits("?"))
        assertEquals(48, GcdText.pageCount("48.000"))
        assertNull(GcdText.pageCount(null))
    }

    @Test fun `detecta titulos en espanol`() {
        assertTrue(GcdText.looksSpanish("El Asombroso Hombre Araña"))
        assertTrue(GcdText.looksSpanish("Liga de la Justicia"))
        assertTrue(GcdText.looksSpanish("Batman", "es"))
        assertFalse(GcdText.looksSpanish("The Amazing Spider-Man"))
        assertFalse(GcdText.looksSpanish("Saga"))
        assertFalse(GcdText.looksSpanish("Batman"))
        assertFalse(GcdText.looksSpanish("El Asombroso Hombre Araña", "en"))
    }
}
