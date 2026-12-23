package com.comicreader.app.core.panels

import com.comicreader.app.core.reader.PanelCamera.Box
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PanelAlbumTest {

    private val panel = Box(100f, 100f, 500f, 400f)

    @Test
    fun `reconoce la misma viñeta aunque el borde se mueva un poco`() {
        assertTrue(PanelAlbum.samePanel(panel, panel))
        assertTrue(PanelAlbum.samePanel(panel, Box(104f, 98f, 503f, 402f)))
    }

    @Test
    fun `no confunde una viñeta con su vecina ni con la página entera`() {
        assertFalse(PanelAlbum.samePanel(panel, Box(510f, 100f, 900f, 400f)))
        assertFalse(PanelAlbum.samePanel(panel, Box(0f, 0f, 1000f, 1500f)))
    }

    @Test
    fun `al tocar elige la viñeta más pequeña que contiene el punto`() {
        val boxes = listOf(Box(0f, 0f, 1000f, 1500f), panel)
        assertEquals(1, PanelAlbum.panelAt(boxes, 200f, 200f))
        assertEquals(0, PanelAlbum.panelAt(boxes, 800f, 1200f))
        assertEquals(-1, PanelAlbum.panelAt(listOf(panel), 800f, 1200f))
    }

    @Test
    fun `el recorte se escala a la imagen real y no se sale de ella`() {
        assertEquals(
            PanelAlbum.Crop(200, 200, 1000, 800),
            PanelAlbum.crop(panel, 1000, 1500, 2000, 3000)
        )
        assertEquals(
            PanelAlbum.Crop(0, 0, 1000, 1500),
            PanelAlbum.crop(Box(-5f, -5f, 1010f, 1510f), 1000, 1500, 1000, 1500)
        )
    }

    @Test
    fun `sin área no hay recorte`() {
        assertNull(PanelAlbum.crop(Box(50f, 50f, 50f, 90f), 1000, 1500, 1000, 1500))
        assertNull(PanelAlbum.crop(panel, 0, 0, 1000, 1500))
    }

    @Test
    fun `reduce las imágenes enormes hasta el máximo`() {
        assertEquals(1, PanelAlbum.sampleSize(3000, 2000, 3000))
        assertEquals(2, PanelAlbum.sampleSize(3001, 2000, 3000))
        assertEquals(4, PanelAlbum.sampleSize(1000, 12000, 3000))
    }

    @Test
    fun `el fondo completo enseña toda la viñeta y el que llena cubre la pantalla`() {
        val whole = PanelAlbum.wallpaperFrame(400, 300, 1080, 2400, fill = false)
        assertEquals(Box(0f, 795f, 1080f, 1605f), whole)
        val fill = PanelAlbum.wallpaperFrame(400, 300, 1080, 2400, fill = true)
        assertEquals(Box(-1060f, 0f, 2140f, 2400f), fill)
    }
}
