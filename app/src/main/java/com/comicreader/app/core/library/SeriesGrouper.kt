package com.comicreader.app.core.library

import com.comicreader.app.core.metadata.FilenameParser
import java.text.Normalizer

/** Una pila de la biblioteca: los cómics de una misma serie o saga. */
data class SeriesGroup<T>(
    /** Clave estable (para recordar la pila elegida). */
    val key: String,
    /** Nombre visible de la serie. */
    val name: String,
    val items: List<T>
)

/**
 * Reparte la biblioteca en pilas por serie a partir de la carpeta de cada
 * archivo y de su nombre.
 *
 * - Una subcarpeta cuyos archivos son de la serie que nombra («Saga/Saga 01.cbz»,
 *   «Saga/01.cbz») o comparten todos una misma serie es una pila.
 * - Las carpetas de una misma saga se juntan: «Saga Vol. 1» y «Saga Vol. 2 (2013)»
 *   van a la pila «Saga».
 * - Una carpeta contenedora («Download», «Comics», «Marvel» con series
 *   distintas) se reparte por la serie que dice el nombre de cada archivo; los
 *   títulos sueltos quedan juntos en una pila con el nombre de la carpeta.
 *
 * Las pilas salen en el orden en que aparece su primer cómic en [items] (si la
 * lista viene ordenada por última lectura, primero la serie que se leyó
 * último). Dentro de cada pila, por carpeta y nombre de archivo en orden natural.
 *
 * Kotlin puro para poder probarlo en la JVM.
 */
object SeriesGrouper {

    /** Carpetas que suelen guardar de todo, nunca una sola serie. */
    private val genericFolders = setOf(
        "download", "downloads", "descargas", "comics", "comic", "manga", "mangas",
        "books", "libros", "documents", "documentos", "library", "biblioteca",
        "telegram", "whatsapp", "bluetooth", "storage", "emulated", "0", "sdcard",
        "ebooks", "epub", "pdf", "cbz", "cbr", "lectura", "leer",
        // Donde se guardan las descargas de catálogos OPDS
        "comicverse"
    )

    private val brackets = Regex("""\[[^\]]*\]|\([^)]*\)|\{[^}]*\}""")
    private val volumeMarker = Regex(
        """(?i)[\s\-_.,:]*\b(?:v|vol|volume|volumen|tomo|t|libro|book|parte|part|season|temporada|arco|arc)\.?\s*#?\s*0*\d+\b.*$"""
    )

    fun <T> group(
        items: List<T>,
        fileName: (T) -> String,
        folder: (T) -> String?
    ): List<SeriesGroup<T>> {
        if (items.isEmpty()) return emptyList()

        // Grupos en construcción, por clave, en orden de aparición
        val names = LinkedHashMap<String, String>()
        val members = HashMap<String, MutableList<T>>()
        val firstSeen = HashMap<String, Int>()
        val position = HashMap<T, Int>()
        items.forEachIndexed { i, it -> position.putIfAbsent(it, i) }

        fun add(key: String, name: String, item: T) {
            names.putIfAbsent(key, name)
            members.getOrPut(key) { mutableListOf() } += item
            val p = position[item] ?: 0
            firstSeen[key] = minOf(firstSeen[key] ?: p, p)
        }

        items.groupBy { folder(it)?.trim()?.takeIf(String::isNotEmpty) }.forEach { (dir, inDir) ->
            val folderName = dir?.let(::folderSeriesName)
            val folderKey = folderName?.let(::normalize)?.takeIf { it.isNotEmpty() }
            val generic = dir == null || folderKey == null || normalize(dir) in genericFolders
            val fileSeries = inDir.associateWith { fileSeriesName(fileName(it)) }

            fun matchesFolder(series: String?): Boolean {
                if (series == null) return true // «01.cbz»: el nombre solo trae el número
                val k = normalize(series)
                return k == folderKey || k.startsWith("$folderKey ") || folderKey!!.startsWith("$k ")
            }

            val keys = fileSeries.values.map { it?.let(::normalize) }
            val isSeriesFolder = !generic && (
                inDir.count { matchesFolder(fileSeries[it]) } * 10 >= inDir.size * 6 ||
                    keys.filterNotNull().distinct().size <= 1
                )

            if (isSeriesFolder) {
                inDir.forEach { add(folderKey!!, folderName!!, it) }
            } else {
                // Carpeta contenedora: cada archivo, a la serie que dice su nombre
                val bySeries = inDir.groupBy { fileSeries[it]?.let(::normalize) }
                val looseKey = "~" + (dir?.let(::normalize) ?: "")
                val looseName = dir ?: "Sueltos"
                bySeries.forEach { (key, list) ->
                    if (key != null && key.isNotEmpty() && (list.size >= 2 || key in members)) {
                        list.forEach { add(key, fileSeries[it]!!, it) }
                    } else {
                        list.forEach { add(looseKey, looseName, it) }
                    }
                }
            }
        }

        // Un suelto de una carpeta contenedora se une a su serie si esta existe
        val looseKeys = names.keys.filter { it.startsWith("~") }
        looseKeys.forEach { lk ->
            val list = members[lk] ?: return@forEach
            val stay = list.filter { item ->
                val k = fileSeriesName(fileName(item))?.let(::normalize)
                val target = k?.takeIf { it in members && !it.startsWith("~") }
                if (target != null) members[target]!! += item
                target == null
            }
            if (stay.isEmpty()) {
                members.remove(lk); names.remove(lk)
            } else members[lk] = stay.toMutableList()
        }

        val natural = NaturalOrder
        return names.keys
            .sortedBy { firstSeen[it] ?: 0 }
            .map { key ->
                SeriesGroup(
                    key = key,
                    name = names.getValue(key),
                    items = members.getValue(key).sortedWith { a, b ->
                        natural.compare(
                            (folder(a) ?: "") + "/" + fileName(a),
                            (folder(b) ?: "") + "/" + fileName(b)
                        )
                    }
                )
            }
    }

    /** Nombre de la saga que nombra una carpeta: sin año, etiquetas ni «Vol. 2». */
    fun folderSeriesName(folder: String): String {
        val cleaned = folder.replace('_', ' ')
            .replace(brackets, " ")
            .replace(volumeMarker, "")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .trim('-', '.', ',', ':', ' ')
        return cleaned.ifEmpty { folder.trim() }
    }

    /** Serie que dice el nombre del archivo, o null si no tiene letras («01.cbz»). */
    fun fileSeriesName(fileName: String): String? {
        val series = FilenameParser.parse(fileName).series
        val base = fileName.substringBeforeLast('.', fileName)
        if (series == fileName || series == base) {
            // Sin número que lo separe: el nombre entero no dice la serie si no tiene letras
            if (base.none { it.isLetter() }) return null
        }
        return series.takeIf { s -> s.any { it.isLetter() } }
    }

    /** Clave de comparación: minúsculas, sin acentos, sin «the»/«el», solo letras y números. */
    fun normalize(name: String): String {
        val plain = Normalizer.normalize(name.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("""\p{M}+"""), "")
            .replace('&', ' ')
            .replace(Regex("""[^\p{L}\p{N}]+"""), " ")
            .trim()
        return plain.removePrefix("the ").removePrefix("el ").removePrefix("la ").trim()
    }
}

/** Orden natural: «Saga 2» antes que «Saga 10». */
object NaturalOrder : Comparator<String> {
    private val chunk = Regex("""\d+|\D+""")

    override fun compare(a: String, b: String): Int {
        val ca = chunk.findAll(a.lowercase()).map { it.value }.toList()
        val cb = chunk.findAll(b.lowercase()).map { it.value }.toList()
        for (i in 0 until minOf(ca.size, cb.size)) {
            val x = ca[i]
            val y = cb[i]
            val c = if (x[0].isDigit() && y[0].isDigit()) {
                val nx = x.trimStart('0')
                val ny = y.trimStart('0')
                if (nx.length != ny.length) nx.length - ny.length else nx.compareTo(ny)
            } else x.compareTo(y)
            if (c != 0) return c
        }
        return ca.size - cb.size
    }
}
