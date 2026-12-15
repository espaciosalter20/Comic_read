package com.comicreader.app.core.library

import java.io.File
import java.io.RandomAccessFile
import java.util.zip.CRC32

/**
 * Huella rápida de un archivo: tamaño + CRC32 del principio y del final.
 * Lee como mucho 128 KB, así que sirve para reconocer un cómic aunque se haya
 * movido o renombrado sin tener que leerlo entero.
 */
object FileFingerprint {

    private const val CHUNK = 64 * 1024

    /** Huella de [file], o null si no se puede leer. */
    fun of(file: File): String? = runCatching {
        RandomAccessFile(file, "r").use { raf ->
            val size = raf.length()
            val crc = CRC32()
            val buffer = ByteArray(CHUNK)
            fun readAt(offset: Long, length: Int) {
                raf.seek(offset)
                var read = 0
                while (read < length) {
                    val n = raf.read(buffer, read, length - read)
                    if (n < 0) break
                    read += n
                }
                crc.update(buffer, 0, read)
            }
            readAt(0, minOf(size, CHUNK.toLong()).toInt())
            if (size > CHUNK) {
                val tail = minOf(size - CHUNK, CHUNK.toLong()).toInt()
                readAt(size - tail, tail)
            }
            "$size:${java.lang.Long.toHexString(crc.value)}"
        }
    }.getOrNull()
}
