package com.comicreader.app.core.reader

import com.comicreader.app.core.reader.PanelCamera.Box
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PanelCameraTest {

    // Página 1000x1500 en una pantalla 1000x2000: ajustada a lo ancho, centrada en vertical
    private val iw = 1000f
    private val ih = 1500f
    private val vw = 1000f
    private val vh = 2000f

    @Test
    fun `la pagina entera no se amplia ni se mueve`() {
        val v = PanelCamera.focus(iw, ih, vw, vh, PanelCamera.fullPage(iw, ih))
        assertEquals(1f, v.scale, 1e-4f)
        assertEquals(0f, v.translationX, 1e-3f)
        assertEquals(0f, v.translationY, 1e-3f)
    }

    @Test
    fun `una vineta central queda centrada y cabe en pantalla`() {
        val panel = Box(250f, 500f, 750f, 1000f)
        val v = PanelCamera.focus(iw, ih, vw, vh, panel, padding = 0f)
        assertEquals(2f, v.scale, 1e-4f)
        val fit = PanelCamera.fit(iw, ih, vw, vh)
        val r = PanelCamera.toScreen(panel, fit, v)
        assertEquals(vw / 2f, (r.left + r.right) / 2f, 0.5f)
        assertEquals(vh / 2f, (r.top + r.bottom) / 2f, 0.5f)
        assertTrue(r.left >= -0.5f && r.right <= vw + 0.5f)
        assertTrue(r.top >= -0.5f && r.bottom <= vh + 0.5f)
    }

    @Test
    fun `una vineta de esquina se pega al borde sin mostrar fuera de la pagina`() {
        val panel = Box(0f, 0f, 400f, 300f)
        val v = PanelCamera.focus(iw, ih, vw, vh, panel)
        val fit = PanelCamera.fit(iw, ih, vw, vh)
        val r = PanelCamera.toScreen(panel, fit, v)
        // La viñeta sigue entera en pantalla
        assertTrue(r.left >= -0.5f && r.right <= vw + 0.5f)
        assertTrue(r.top >= -0.5f && r.bottom <= vh + 0.5f)
        // Y la página ampliada no deja hueco a la izquierda
        val page = PanelCamera.toScreen(PanelCamera.fullPage(iw, ih), fit, v)
        assertTrue(page.left <= 0.5f)
    }

    @Test
    fun `las vinetas diminutas no se amplian mas del limite`() {
        val v = PanelCamera.focus(iw, ih, vw, vh, Box(500f, 500f, 510f, 510f))
        assertEquals(PanelCamera.MAX_ZOOM, v.scale, 1e-4f)
    }

    @Test
    fun `una vineta panoramica se ajusta a lo ancho`() {
        val v = PanelCamera.focus(iw, ih, vw, vh, Box(0f, 600f, 1000f, 900f), padding = 0f)
        assertEquals(1f, v.scale, 1e-4f)
        // Pantalla horizontal: la misma viñeta sí se amplía
        val wide = PanelCamera.focus(iw, ih, 2000f, 1000f, Box(0f, 600f, 1000f, 900f), padding = 0f)
        assertTrue(wide.scale > 1.5f)
    }

    @Test
    fun `el encuadre se interpola entre dos vinetas`() {
        val a = Box(0f, 0f, 100f, 100f)
        val b = Box(100f, 100f, 300f, 300f)
        assertEquals(Box(50f, 50f, 200f, 200f), a.lerp(b, 0.5f))
        assertEquals(b, a.lerp(b, 1f))
    }

    @Test
    fun `tamano desconocido no rompe`() {
        val v = PanelCamera.focus(0f, 0f, vw, vh, Box(0f, 0f, 10f, 10f))
        assertEquals(1f, v.scale, 0f)
    }
}
