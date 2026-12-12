package com.comicreader.app.core.readingmode

import com.comicreader.app.data.models.ReadingDirection
import com.comicreader.app.data.models.ReadingMode
import org.junit.Assert.assertEquals
import org.junit.Test

class ReadingLayoutDetectorTest {

    private val comicPages = List(20) { 1988 to 3056 }   // proporción 1.54
    private val webtoonPages = List(20) { 800 to 6000 }  // tiras verticales

    @Test
    fun `comic normal se lee pagina a pagina de izquierda a derecha`() {
        val layout = ReadingLayoutDetector.detect(null, comicPages)
        assertEquals(ReadingMode.PAGE, layout.mode)
        assertEquals(ReadingDirection.LEFT_TO_RIGHT, layout.direction)
        assertEquals(ReadingLayout.Reason.DEFAULT, layout.reason)
    }

    @Test
    fun `ComicInfo manga invierte la direccion`() {
        val xml = "<ComicInfo><Series>X</Series><Manga>YesAndRightToLeft</Manga></ComicInfo>"
        val layout = ReadingLayoutDetector.detect(xml, comicPages)
        assertEquals(ReadingMode.PAGE, layout.mode)
        assertEquals(ReadingDirection.RIGHT_TO_LEFT, layout.direction)
    }

    @Test
    fun `ComicInfo Manga No se ignora`() {
        val layout = ReadingLayoutDetector.detect("<ComicInfo><Manga>No</Manga></ComicInfo>", comicPages)
        assertEquals(ReadingDirection.LEFT_TO_RIGHT, layout.direction)
    }

    @Test
    fun `paginas muy altas son webtoon`() {
        val layout = ReadingLayoutDetector.detect(null, webtoonPages)
        assertEquals(ReadingMode.WEBTOON, layout.mode)
        assertEquals(ReadingLayout.Reason.TALL_PAGES, layout.reason)
    }

    @Test
    fun `webtoon con alguna portada normal sigue siendo webtoon`() {
        val layout = ReadingLayoutDetector.detect(null, listOf(1000 to 1500) + webtoonPages)
        assertEquals(ReadingMode.WEBTOON, layout.mode)
    }

    @Test
    fun `ComicInfo webtoon gana aunque las paginas no sean altas`() {
        val xml = "<ComicInfo><Genre>Romance, Webtoon</Genre><Manga>Yes</Manga></ComicInfo>"
        assertEquals(ReadingMode.WEBTOON, ReadingLayoutDetector.detect(xml, comicPages).mode)
    }

    @Test
    fun `sin paginas usa el modo por defecto`() {
        assertEquals(ReadingMode.PAGE, ReadingLayoutDetector.detect(null, emptyList()).mode)
    }
}
