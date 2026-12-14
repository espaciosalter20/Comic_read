package com.comicreader.app.core.reader

import com.comicreader.app.core.reader.PageGestures.TapAction
import com.comicreader.app.data.models.ReadingDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PageGesturesTest {

    private val ltr = ReadingDirection.LEFT_TO_RIGHT
    private val rtl = ReadingDirection.RIGHT_TO_LEFT

    @Test
    fun `sin zoom un dedo deja el deslizamiento al paginador`() {
        assertFalse(PageGestures.imageHandlesGesture(pointerCount = 1, scale = 1f))
    }

    @Test
    fun `pellizco o pagina ampliada se quedan en la imagen`() {
        assertTrue(PageGestures.imageHandlesGesture(pointerCount = 2, scale = 1f))
        assertTrue(PageGestures.imageHandlesGesture(pointerCount = 1, scale = 2f))
    }

    @Test
    fun `toques laterales pasan pagina en lectura occidental`() {
        assertEquals(TapAction.PREVIOUS_PAGE, PageGestures.tapAction(50f, 1000f, ltr))
        assertEquals(TapAction.NEXT_PAGE, PageGestures.tapAction(950f, 1000f, ltr))
        assertEquals(TapAction.TOGGLE_CONTROLS, PageGestures.tapAction(500f, 1000f, ltr))
    }

    @Test
    fun `en manga los lados se invierten`() {
        assertEquals(TapAction.NEXT_PAGE, PageGestures.tapAction(50f, 1000f, rtl))
        assertEquals(TapAction.PREVIOUS_PAGE, PageGestures.tapAction(950f, 1000f, rtl))
    }

    @Test
    fun `ancho cero solo muestra controles`() {
        assertEquals(TapAction.TOGGLE_CONTROLS, PageGestures.tapAction(10f, 0f, ltr))
    }

    @Test
    fun `el desplazamiento no saca la imagen de la pantalla`() {
        assertEquals(0f, PageGestures.clampOffset(300f, 1000f, 1f), 0.001f)
        assertEquals(500f, PageGestures.clampOffset(900f, 1000f, 2f), 0.001f)
        assertEquals(-500f, PageGestures.clampOffset(-900f, 1000f, 2f), 0.001f)
    }

    @Test
    fun `en el borde de una pagina ampliada se cede el arrastre`() {
        // Ampliada x2 en 1000 px: el borde está en ±500
        assertTrue(PageGestures.atHorizontalEdge(500f, panX = 20f, width = 1000f, scale = 2f))
        assertFalse(PageGestures.atHorizontalEdge(500f, panX = -20f, width = 1000f, scale = 2f))
        assertFalse(PageGestures.atHorizontalEdge(0f, panX = 20f, width = 1000f, scale = 2f))
    }

    @Test
    fun `doble toque alterna zoom`() {
        assertEquals(PageGestures.DOUBLE_TAP_SCALE, PageGestures.doubleTapScale(1f), 0.001f)
        assertEquals(1f, PageGestures.doubleTapScale(3f), 0.001f)
    }
}
