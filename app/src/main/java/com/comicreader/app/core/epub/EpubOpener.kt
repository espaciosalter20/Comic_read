package com.comicreader.app.core.epub

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.util.asset.AssetRetriever
import org.readium.r2.shared.util.getOrElse
import org.readium.r2.shared.util.http.DefaultHttpClient
import org.readium.r2.streamer.PublicationOpener
import org.readium.r2.streamer.parser.DefaultPublicationParser
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Abre archivos EPUB con Readium (streamer). Sirve tanto para EPUB de texto
 * (reflowable) como para cómics en EPUB de maquetación fija.
 */
@Singleton
class EpubOpener @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val httpClient = DefaultHttpClient()
    private val assetRetriever = AssetRetriever(context.contentResolver, httpClient)
    private val publicationOpener = PublicationOpener(
        publicationParser = DefaultPublicationParser(
            context = context,
            httpClient = httpClient,
            assetRetriever = assetRetriever,
            pdfFactory = null
        )
    )

    suspend fun open(file: File): Result<Publication> = withContext(Dispatchers.IO) {
        val asset = assetRetriever.retrieve(file).getOrElse { error ->
            return@withContext Result.failure(IllegalStateException(error.message))
        }
        val publication = publicationOpener.open(asset, allowUserInteraction = false)
            .getOrElse { error ->
                asset.close()
                return@withContext Result.failure(IllegalStateException(error.message))
            }
        Result.success(publication)
    }
}
