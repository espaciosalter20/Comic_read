package com.comicreader.app.core.reader

import com.comicreader.app.data.models.ReadingDirection

/**
 * Reglas de gestos del lector de imágenes (CBZ, CBR, PDF). Kotlin puro para
 * poder probarlas en la JVM.
 *
 * El error que corrige: la imagen ampliable consumía todos los arrastres,
 * incluso sin zoom, y el paginador nunca recibía el deslizamiento. Ahora la
 * imagen solo se queda con el gesto cuando hay pellizco o la página está
 * ampliada; si no, el deslizamiento pasa al paginador y cambia de página.
 */
object PageGestures {

    const val MIN_SCALE = 1f
    const val MAX_SCALE = 5f
    const val DOUBLE_TAP_SCALE = 2.5f

    /** Ancho (fracción de la pantalla) de las zonas laterales que pasan página al tocarlas. */
    const val SIDE_ZONE = 0.3f

    enum class TapAction { PREVIOUS_PAGE, NEXT_PAGE, TOGGLE_CONTROLS }

    /**
     * Qué hace un toque en la posición [x] de una pantalla de ancho [width].
     * En manga (derecha a izquierda) los lados se invierten.
     */
    fun tapAction(x: Float, width: Float, direction: ReadingDirection): TapAction {
        if (width <= 0f) return TapAction.TOGGLE_CONTROLS
        val left = x < width * SIDE_ZONE
        val right = x > width * (1f - SIDE_ZONE)
        return when {
            !left && !right -> TapAction.TOGGLE_CONTROLS
            direction == ReadingDirection.LEFT_TO_RIGHT ->
                if (left) TapAction.PREVIOUS_PAGE else TapAction.NEXT_PAGE
            else ->
                if (left) TapAction.NEXT_PAGE else TapAction.PREVIOUS_PAGE
        }
    }

    /** La imagen se queda con el gesto solo si es un pellizco o la página ya está ampliada. */
    fun imageHandlesGesture(pointerCount: Int, scale: Float): Boolean =
        pointerCount >= 2 || scale > MIN_SCALE + 0.01f

    fun clampScale(scale: Float): Float = scale.coerceIn(MIN_SCALE, MAX_SCALE)

    /**
     * Desplazamiento máximo (en cada sentido) de una imagen de tamaño [size]
     * ampliada a [scale], para que no se salga de la pantalla.
     */
    fun maxOffset(size: Float, scale: Float): Float = ((scale - 1f) * size / 2f).coerceAtLeast(0f)

    fun clampOffset(offset: Float, size: Float, scale: Float): Float {
        val max = maxOffset(size, scale)
        return offset.coerceIn(-max, max)
    }

    /**
     * Con la página ampliada, un arrastre horizontal que empuja contra el borde
     * ya no mueve la imagen: se cede al paginador para pasar de página.
     */
    fun atHorizontalEdge(offsetX: Float, panX: Float, width: Float, scale: Float): Boolean {
        val max = maxOffset(width, scale)
        return (panX > 0f && offsetX >= max - 0.5f) || (panX < 0f && offsetX <= -max + 0.5f)
    }

    /** Doble toque: amplía si está sin zoom; si no, vuelve al tamaño normal. */
    fun doubleTapScale(current: Float): Float =
        if (current > MIN_SCALE + 0.01f) MIN_SCALE else DOUBLE_TAP_SCALE
}
