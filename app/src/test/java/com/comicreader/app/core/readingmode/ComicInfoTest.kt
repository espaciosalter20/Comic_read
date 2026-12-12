package com.comicreader.app.core.readingmode

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ComicInfoTest {

    private val xml = """
        <?xml version="1.0" encoding="utf-8"?>
        <ComicInfo>
          <Title>El regreso</Title>
          <Series>Saga &amp; Co</Series>
          <Number>12</Number>
          <Year>2019</Year>
          <Writer>Brian K. Vaughan</Writer>
          <Penciller>Fiona Staples</Penciller>
          <Publisher>Image</Publisher>
          <Summary>Una historia &quot;épica&quot;.</Summary>
          <LanguageISO>es</LanguageISO>
          <Manga>No</Manga>
        </ComicInfo>
    """.trimIndent()

    @Test
    fun `lee los campos de la ficha`() {
        val info = ComicInfo.parse(xml)
        assertEquals("El regreso", info.title)
        assertEquals("Saga & Co", info.series)
        assertEquals("12", info.number)
        assertEquals("2019", info.year)
        assertEquals("Brian K. Vaughan", info.writer)
        assertEquals("Fiona Staples", info.penciller)
        assertEquals("Image", info.publisher)
        assertEquals("Una historia \"épica\".", info.summary)
        assertEquals("es", info.language)
        assertNull(info.colorist)
    }
}
