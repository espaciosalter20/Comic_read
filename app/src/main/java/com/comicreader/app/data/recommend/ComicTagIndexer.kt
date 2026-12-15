package com.comicreader.app.data.recommend

import android.util.Log
import com.comicreader.app.core.extractors.BookMetadataReader
import com.comicreader.app.core.extractors.ComicInfoReader
import com.comicreader.app.core.readingmode.ComicInfo
import com.comicreader.app.data.local.ComicDao
import com.comicreader.app.data.local.ComicEntity
import com.comicreader.app.data.local.ComicTags
import com.comicreader.app.data.local.ComicTagsDao
import com.comicreader.app.data.models.ComicFormat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Lee en segundo plano, una vez por título, los autores y géneros que trae el
 * archivo (ComicInfo.xml, OPF del EPUB) y los guarda en comic_tags. Vuelve a
 * mirar cada vez que cambia el número de títulos de la biblioteca.
 */
@Singleton
class ComicTagIndexer @Inject constructor(
    private val comicDao: ComicDao,
    private val tagsDao: ComicTagsDao
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val started = AtomicBoolean(false)

    fun start() {
        if (!started.compareAndSet(false, true)) return
        scope.launch {
            comicDao.observeByDateAdded().map { it.size }.distinctUntilChanged().collect { indexPending() }
        }
    }

    private suspend fun indexPending() {
        for (comic in tagsDao.comicsWithoutTags()) {
            val file = File(comic.filePath)
            // Si no está (SD sin montar, movido) se intenta en otra ocasión
            if (!file.exists()) continue
            val tags = runCatching { read(comic, file) }
                .onFailure { Log.w(TAG, "No se pudieron leer las etiquetas de ${comic.title}", it) }
                .getOrNull() ?: ComicTags(comic.id)
            tagsDao.upsert(tags)
        }
    }

    private suspend fun read(comic: ComicEntity, file: File): ComicTags = when (comic.format) {
        ComicFormat.EPUB -> {
            // El PDF casi nunca trae autores fiables y leerlo es caro: solo EPUB
            val book = BookMetadataReader.read(file, comic.format, withFileName = false)
            ComicTags(
                comicId = comic.id,
                writers = book?.authors?.joinToString(", ")?.ifEmpty { null },
                genres = book?.subjects?.take(4)?.joinToString(", ")?.ifEmpty { null },
                publisher = book?.publisher
            )
        }
        ComicFormat.PDF, ComicFormat.IMAGE -> ComicTags(comic.id)
        else -> {
            val info = ComicInfoReader.read(file, comic.format)?.let { ComicInfo.parse(it) }
            ComicTags(
                comicId = comic.id,
                series = info?.series,
                writers = info?.writer,
                artists = listOfNotNull(info?.penciller, info?.inker).joinToString(", ").ifEmpty { null },
                genres = listOfNotNull(info?.genre, info?.tags).joinToString(", ").ifEmpty { null },
                publisher = info?.publisher
            )
        }
    }

    private companion object {
        const val TAG = "ComicTagIndexer"
    }
}
