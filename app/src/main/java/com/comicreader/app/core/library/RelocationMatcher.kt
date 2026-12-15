package com.comicreader.app.core.library

/**
 * Empareja títulos cuyo archivo ya no está donde se guardó con archivos
 * encontrados en el teléfono.
 *
 * Un archivo vale como el original si tiene el mismo tamaño y:
 * - la misma huella ([FileFingerprint]), aunque se haya renombrado; o
 * - el mismo nombre, para títulos guardados antes de que hubiera huellas.
 *
 * Si hay varios candidatos se prefiere el que conserva el nombre y después el
 * que sigue en una carpeta con el mismo nombre. Cada archivo se asigna como
 * mucho a un título.
 */
object RelocationMatcher {

    data class Lost(
        val id: Long,
        val fileName: String,
        val size: Long,
        val fingerprint: String?,
        val folder: String?
    )

    data class Found(val path: String, val fileName: String, val size: Long, val folder: String?)

    /**
     * Recorre [files] una sola vez. [fingerprintOf] solo se llama con archivos
     * del mismo tamaño que algún título perdido (y una vez por archivo).
     *
     * @return id del título → archivo que lo sustituye.
     */
    fun match(
        lost: List<Lost>,
        files: Sequence<Found>,
        fingerprintOf: (Found) -> String?
    ): Map<Long, Found> {
        if (lost.isEmpty()) return emptyMap()
        val bySize = lost.filter { it.size >= 0 }.groupBy { it.size }
        val options = mutableListOf<Triple<Lost, Found, Int>>()
        for (file in files) {
            val sameSize = bySize[file.size] ?: continue
            var print: String? = null
            var printed = false
            for (l in sameSize) {
                val sameName = l.fileName.equals(file.fileName, ignoreCase = true)
                val identical = if (l.fingerprint != null) {
                    if (!printed) { print = fingerprintOf(file); printed = true }
                    print == l.fingerprint
                } else sameName
                if (!identical) continue
                val sameFolder = l.folder != null && l.folder.equals(file.folder, ignoreCase = true)
                val score = (if (sameName) 2 else 0) + (if (sameFolder) 1 else 0)
                options += Triple(l, file, score)
            }
        }
        // Mejores coincidencias primero; cada título y cada archivo, una sola vez
        val result = mutableMapOf<Long, Found>()
        val used = mutableSetOf<String>()
        options.sortedByDescending { it.third }.forEach { (l, f, _) ->
            if (l.id in result || f.path in used) return@forEach
            result[l.id] = f
            used += f.path
        }
        return result
    }
}
