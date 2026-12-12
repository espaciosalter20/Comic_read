package com.comicreader.app.core.epub

import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.Publication

/**
 * Publicación EPUB abierta que se pasa al lector. Readium necesita el objeto
 * Publication en memoria (no se puede enviar en un Intent), así que se guarda
 * aquí entre que el ViewModel lo abre y el lector lo muestra.
 */
object EpubSession {
    data class Opened(
        val comicId: Long,
        val publication: Publication,
        val initialLocator: Locator?
    )

    @Volatile
    var current: Opened? = null
        private set

    fun set(opened: Opened) {
        close()
        current = opened
    }

    fun close() {
        current?.publication?.close()
        current = null
    }
}
