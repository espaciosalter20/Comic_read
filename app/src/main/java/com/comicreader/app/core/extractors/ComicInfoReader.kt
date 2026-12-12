package com.comicreader.app.core.extractors

import com.comicreader.app.data.models.ComicFormat
import com.github.junrar.Archive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.lingala.zip4j.ZipFile
import net.sf.sevenzipjbinding.ISequentialOutStream
import net.sf.sevenzipjbinding.SevenZip
import net.sf.sevenzipjbinding.impl.RandomAccessFileInStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile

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
                ComicFormat.CBR, ComicFormat.RAR -> fromSevenZip(file) ?: fromJUnrar(file)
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

    private fun fromSevenZip(file: File): String? = runCatching {
        RandomAccessFile(file, "r").use { raf ->
            val archive = SevenZip.openInArchive(null, RandomAccessFileInStream(raf))
            try {
                val item = archive.simpleInterface.archiveItems
                    .firstOrNull { !it.isFolder && isComicInfo(it.path) } ?: return@use null
                val out = ByteArrayOutputStream()
                item.extractSlow(ISequentialOutStream { data ->
                    if (out.size() + data.size <= MAX_BYTES) out.write(data)
                    data.size
                })
                out.toString(Charsets.UTF_8.name())
            } finally {
                archive.close()
            }
        }
    }.getOrNull()

    private fun fromJUnrar(file: File): String? = Archive(file).use { archive ->
        val header = archive.fileHeaders.firstOrNull { !it.isDirectory && isComicInfo(it.fileName) }
            ?: return@use null
        val out = ByteArrayOutputStream()
        archive.extractFile(header, out)
        out.toString(Charsets.UTF_8.name())
    }
}
