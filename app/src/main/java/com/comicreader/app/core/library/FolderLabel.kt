package com.comicreader.app.core.library

/**
 * Nombre corto para mostrar una carpeta elegida con el selector del sistema,
 * a partir del id de documento del árbol (p. ej. `primary:Comics/Marvel`).
 */
object FolderLabel {

    fun fromTreeDocumentId(documentId: String): String {
        val path = documentId.substringAfter(':', documentId).trim('/')
        if (path.isEmpty()) {
            val volume = documentId.substringBefore(':')
            return if (volume == "primary" || volume.isEmpty()) "Almacenamiento interno" else "Tarjeta $volume"
        }
        return path.substringAfterLast('/')
    }
}
