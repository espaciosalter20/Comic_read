package com.comicreader.app.core.extractors

import me.zhanghai.android.libarchive.Archive
import me.zhanghai.android.libarchive.ArchiveEntry
import java.io.File
import java.io.OutputStream
import java.nio.ByteBuffer

/**
 * Lectura de RAR (RAR4 y RAR5), 7z y ZIP con libarchive nativo.
 *
 * Sustituye a 7-Zip-JBinding, cuya librería nativa no está alineada a 16 KB y
 * por eso no carga en los teléfonos con páginas de memoria de 16 KB (Android 15+).
 *
 * libarchive lee el archivo en orden, de principio a fin, así que para sacar
 * entradas concretas primero se listan ([entries]) y luego se recorre otra vez
 * extrayendo solo las elegidas ([extract]).
 */
internal object NativeArchive {

    private const val BLOCK_SIZE = 64 * 1024L
    private const val BUFFER_SIZE = 64 * 1024

    /** Rutas de los ficheros normales (sin carpetas) en el orden del archivo. */
    fun entries(file: File): List<String> {
        val names = mutableListOf<String>()
        read(file) { _, entry, path ->
            if (isRegularFile(entry)) names += path
            false
        }
        return names
    }

    /**
     * Recorre el archivo y, para cada fichero, pide a [sink] dónde escribirlo.
     * Si [sink] devuelve null la entrada se salta. El flujo devuelto se cierra al terminar.
     * Se detiene en cuanto [done] devuelve true, sin leer el resto del archivo.
     */
    fun extract(
        file: File,
        done: () -> Boolean = { false },
        sink: (path: String) -> OutputStream?
    ) {
        read(file) { archive, entry, path ->
            if (isRegularFile(entry)) {
                sink(path)?.use { copyData(archive, it) }
            }
            done()
        }
    }

    private fun read(file: File, onEntry: (archive: Long, entry: Long, path: String) -> Boolean) {
        val archive = Archive.readNew()
        try {
            Archive.readSupportFilterAll(archive)
            Archive.readSupportFormatAll(archive)
            Archive.readOpenFileName(archive, file.absolutePath.toByteArray(), BLOCK_SIZE)
            while (true) {
                val entry = Archive.readNextHeader(archive)
                if (entry == 0L) break
                val path = pathOf(entry) ?: continue
                if (onEntry(archive, entry, path)) break
            }
        } finally {
            runCatching { Archive.readClose(archive) }
            Archive.readFree(archive)
        }
    }

    private fun copyData(archive: Long, out: OutputStream) {
        val buffer = ByteBuffer.allocateDirect(BUFFER_SIZE)
        val bytes = ByteArray(BUFFER_SIZE)
        while (true) {
            buffer.clear()
            Archive.readData(archive, buffer)
            val read = buffer.position()
            if (read <= 0) break
            buffer.flip()
            buffer.get(bytes, 0, read)
            out.write(bytes, 0, read)
        }
    }

    private fun isRegularFile(entry: Long): Boolean =
        ArchiveEntry.filetype(entry) and ArchiveEntry.AE_IFMT == ArchiveEntry.AE_IFREG

    private fun pathOf(entry: Long): String? =
        ArchiveEntry.pathnameUtf8(entry)
            ?: ArchiveEntry.pathname(entry)?.toString(Charsets.UTF_8)
}
