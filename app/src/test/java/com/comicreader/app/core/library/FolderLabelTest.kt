package com.comicreader.app.core.library

import org.junit.Assert.assertEquals
import org.junit.Test

class FolderLabelTest {

    @Test
    fun `usa la última carpeta de la ruta`() {
        assertEquals("Marvel", FolderLabel.fromTreeDocumentId("primary:Comics/Marvel"))
        assertEquals("Comics", FolderLabel.fromTreeDocumentId("primary:Comics"))
        assertEquals("Manga", FolderLabel.fromTreeDocumentId("1A2B-3C4D:Manga/"))
    }

    @Test
    fun `la raíz del volumen tiene nombre legible`() {
        assertEquals("Almacenamiento interno", FolderLabel.fromTreeDocumentId("primary:"))
        assertEquals("Tarjeta 1A2B-3C4D", FolderLabel.fromTreeDocumentId("1A2B-3C4D:"))
    }

    @Test
    fun `ids sin volumen se muestran tal cual`() {
        assertEquals("Descargas", FolderLabel.fromTreeDocumentId("Descargas"))
    }
}
