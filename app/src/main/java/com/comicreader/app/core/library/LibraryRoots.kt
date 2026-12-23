package com.comicreader.app.core.library

/**
 * Carpetas que revisar al abrir la app, deducidas de los títulos que ya hay
 * en la biblioteca (para bibliotecas creadas antes de que se recordaran las
 * carpetas agregadas).
 */
object LibraryRoots {

    /**
     * Carpetas de [filePaths] sin repetir: si una está dentro de otra, queda
     * solo la de fuera (se recorre con sus subcarpetas). Se descartan las que
     * están bajo [excludedPrefixes] (las copias internas de la app).
     */
    fun fromFiles(filePaths: Collection<String>, excludedPrefixes: Collection<String> = emptyList()): List<String> {
        val excluded = excludedPrefixes.map { it.trimEnd('/') + "/" }
        val parents = filePaths.asSequence()
            .filter { path -> excluded.none { path.startsWith(it) } }
            .mapNotNull { path -> path.substringBeforeLast('/', "").takeIf { it.isNotEmpty() } }
            .toSortedSet()
        return minimal(parents)
    }

    /** Quita de [folders] las que están dentro de otra de la lista. */
    fun minimal(folders: Collection<String>): List<String> {
        val result = mutableListOf<String>()
        // Ordenadas, una subcarpeta va justo después de su carpeta
        for (folder in folders.map { it.trimEnd('/') }.filter { it.isNotEmpty() }.toSortedSet()) {
            val last = result.lastOrNull()
            if (last != null && folder.startsWith("$last/")) continue
            result += folder
        }
        return result
    }

    /** true si [path] está dentro de [folder] (o es ella misma). */
    fun contains(folder: String, path: String): Boolean {
        val f = folder.trimEnd('/')
        return path == f || path.startsWith("$f/")
    }
}
