package com.comicreader.app.core.metadata

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpanishTitlesTest {

    @Test fun `personajes con su adjetivo`() {
        assertEquals("The Amazing Spider-Man", SpanishTitles.toEnglish("El Asombroso Hombre Araña"))
        assertEquals("The Spectacular Spider-Man", SpanishTitles.toEnglish("El espectacular Spiderman"))
        assertEquals("Spider-Man", SpanishTitles.toEnglish("Hombre Arana"))
        assertEquals("Uncanny X-Men", SpanishTitles.toEnglish("La Imposible Patrulla-X"))
        assertEquals("X-Men", SpanishTitles.toEnglish("Patrulla X"))
        assertEquals("The Incredible Hulk", SpanishTitles.toEnglish("El Increíble Hulk"))
    }

    @Test fun `equipos`() {
        assertEquals("Justice League", SpanishTitles.toEnglish("Liga de la Justicia"))
        assertEquals("Justice League of America", SpanishTitles.toEnglish("La Liga de la Justicia de América"))
        assertEquals("Avengers", SpanishTitles.toEnglish("Los Vengadores"))
        assertEquals("Fantastic Four", SpanishTitles.toEnglish("Los 4 Fantásticos"))
        assertEquals("Teen Titans", SpanishTitles.toEnglish("Jóvenes Titanes"))
    }

    @Test fun `titulos completos conocidos`() {
        assertEquals("The Dark Knight Returns", SpanishTitles.toEnglish("Batman: El regreso del Caballero Oscuro"))
        assertEquals("Superman: Red Son", SpanishTitles.toEnglish("Superman - Hijo Rojo"))
        assertEquals("The Walking Dead", SpanishTitles.toEnglish("Los Muertos Vivientes"))
    }

    @Test fun `mezcla de ingles y espanol`() {
        assertEquals("The Amazing Batman", SpanishTitles.toEnglish("El asombroso Batman"))
        assertEquals("Spider-Man X-Men", SpanishTitles.toEnglish("Hombre Araña y la Patrulla-X"))
    }

    @Test fun `lo que ya esta en ingles no cambia`() {
        assertNull(SpanishTitles.toEnglish("Batman"))
        assertNull(SpanishTitles.toEnglish("Saga"))
        assertNull(SpanishTitles.toEnglish("The Amazing Spider-Man"))
        assertNull(SpanishTitles.toEnglish(""))
    }
}
