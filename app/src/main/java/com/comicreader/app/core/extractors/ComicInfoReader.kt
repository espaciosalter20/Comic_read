package com.comicreader.app.core.extractors

import com.comicreader.app.data.models.ComicFormat
import com.github.junrar.Archive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.lingala.zip4j.ZipFile
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Lee el ComicInfo.xml incluido en un CBZ/CBR, si lo hay.
 */
object ComicInfoReader {

    private const val NAME = "comicinfo.xml"
    private const val MAX_BYTES = 512 * 1024

    suspend fun read(file: File, format: ComicFormat): String? = withContext(Dispatchers.IO) {
        runCatching {
            when (format) {
                ComicFormat.CBZ, ComicFormat.ZIP -> fromZip(file)
                ComicFormat.CBR, ComicFormat.RAR -> fromLibarchive(file) ?: fromJUnrar(file)
                else -> null
            }
        }.getOrNull()
    }

    private fun isComicInfo(path: String?) =
        path != null && path.replace('\\', '/').substringAfterLast('/').equals(NAME, ignoreCase = true)

    private fun fromZip(file: File): String? {
        val zip = ZipFile(file)
        val header = zip.fileHeaders.firstOrNull { !it.isDirectory && isComicInfo(it.fileName) } ?: return null
        if (header.uncompressedSize > MAX_BYTES) return null
        return zip.getInputStream(header).use { it.readBytes().toString(Charsets.UTF_8) }
    }

    private fun fromLibarchive(file: File): String? = runCatching {
        var found: ByteArrayOutputStream? = null
        NativeArchive.extract(file, done = { found != null }) { path ->
            if (isComicInfo(path)) LimitedBuffer(MAX_BYTES).also { found = it } else null
        }
        found?.toString(Charsets.UTF_8.name())
    }.getOrNull()

    /** Guarda como mucho [max] bytes y descarta el resto. */
    private class LimitedBuffer(private val max: Int) : ByteArrayOutputStream() {
        override fun write(b: ByteArray, off: Int, len: Int) {
            val room = max - size()
            if (room > 0) super.write(b, off, minOf(len, room))
        }
    }

    private fun fromJUnrar(file: File): String? = Archive(file).use { archive ->
        val header = archive.fileHeaders.firstOrNull { !it.isDirectory && isComicInfo(it.fileName) }
            ?: return@use null
        val out = ByteArrayOutputStream()
        archive.extractFile(header, out)
        out.toString(Charsets.UTF_8.name())
    }
}
