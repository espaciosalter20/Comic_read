package com.comicreader.app.core.metadata

import org.junit.Assert.assertEquals
import org.junit.Test

class FilenameParserTest {

    private fun check(file: String, series: String, number: String?, volume: String? = null, year: Int? = null) {
        assertEquals(ParsedName(series, number, volume, year), FilenameParser.parse(file))
    }

    @Test fun `numero con ceros y año`() = check("Saga 012 (2019) (Digital) (Zone-Empire).cbz", "Saga", "12", year = 2019)
    @Test fun `numero con almohadilla`() = check("Batman #1 (2016).cbr", "Batman", "1", year = 2016)
    @Test fun `volumen y numero`() = check("The Amazing Spider-Man v2 045.cbz", "The Amazing Spider-Man", "45", volume = "2")
    @Test fun `manga con volumen y capitulo`() = check("One Piece v01 c001.cbz", "One Piece", "1", volume = "1")
    @Test fun `manga solo volumen`() = check("Berserk - Vol. 03.cbz", "Berserk", null, volume = "3")
    @Test fun `capitulo en ingles`() = check("Chainsaw Man Chapter 12.cbz", "Chainsaw Man", "12")
    @Test fun `grupo entre corchetes y tomo`() = check("[Grupo] Vagabond Tomo 5.cbz", "Vagabond", null, volume = "5")
    @Test fun `guiones bajos`() = check("Invincible_001.cbz", "Invincible", "1")
    @Test fun `sin numero`() = check("Maus.pdf", "Maus", null)
    @Test fun `titulo con cifras no se parte`() = check("2001 A Space Odyssey (1976).cbz", "2001 A Space Odyssey", null, year = 1976)

    @Test fun `texto de busqueda`() {
        assertEquals("Saga 12", FilenameParser.parse("Saga 012 (2019).cbz").query)
    }
}
