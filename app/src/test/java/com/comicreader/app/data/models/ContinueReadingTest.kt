package com.comicreader.app.data.models

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContinueReadingTest {

    private val reading = Comic(
        title = "Saga",
        filePath = "/saga.cbz",
        format = ComicFormat.CBZ,
        totalPages = 20,
        currentPage = 9,
        lastReadTimestamp = 1_000
    )

    @Test
    fun `un título a medias sale en seguir leyendo`() {
        assertTrue(reading.isInContinueReading)
    }

    @Test
    fun `sin empezar o terminado no sale`() {
        assertFalse(reading.copy(lastReadTimestamp = 0).isInContinueReading)
        assertFalse(reading.copy(currentPage = 19).isInContinueReading)
    }

    @Test
    fun `al quitarlo desaparece pero conserva el progreso`() {
        val dismissed = reading.copy(dismissedReadTimestamp = 1_000)
        assertFalse(dismissed.isInContinueReading)
        assertTrue(dismissed.isInProgress)
        assertEquals(reading.readFraction(), dismissed.readFraction(), 0f)
    }

    @Test
    fun `vuelve a salir cuando se lee otra vez`() {
        assertTrue(reading.copy(dismissedReadTimestamp = 1_000, lastReadTimestamp = 2_000).isInContinueReading)
    }
}
