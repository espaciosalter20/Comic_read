package com.comicreader.app.core.reader

/**
 * «Ir a página»: interpreta lo que se escribe en el cuadro de salto. Kotlin
 * puro para poder probarlo en la JVM.
 *
 * El lector cuenta las páginas desde 1, el lector interno desde 0.
 */
object PageJump {

    /**
     * Índice (desde 0) de la página escrita en [text], o null si no es un número
     * de página válido para un cómic de [pageCount] páginas. Ignora espacios.
     */
    fun parse(text: String, pageCount: Int): Int? {
        val number = text.trim().toIntOrNull() ?: return null
        if (pageCount <= 0 || number < 1 || number > pageCount) return null
        return number - 1
    }

    /** Solo cifras y como mucho las necesarias para la última página. */
    fun sanitize(text: String, pageCount: Int): String =
        text.filter { it.isDigit() }.take(pageCount.coerceAtLeast(1).toString().length)
}
