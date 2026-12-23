package com.comicreader.app.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.comicreader.app.data.models.Comic
import com.comicreader.app.data.models.ComicFormat
import com.comicreader.app.data.models.ReadingDirection
import com.comicreader.app.data.models.ReadingMode

/**
 * Cómic guardado en la biblioteca, con su progreso de lectura.
 */
@Entity(
    tableName = "comics",
    indices = [Index(value = ["filePath"], unique = true)]
)
data class ComicEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val filePath: String,
    val coverPath: String? = null,
    val format: ComicFormat,
    val totalPages: Int = 0,
    val currentPage: Int = 0,
    val currentPanel: Int = 0,
    val lastReadTimestamp: Long = 0,
    val addedTimestamp: Long = System.currentTimeMillis(),
    val isFavorite: Boolean = false,
    /** Posición de Readium (Locator en JSON) para los EPUB. */
    val epubLocator: String? = null,
    /** Modo elegido a mano por el usuario; null = detección automática. */
    val readingMode: ReadingMode? = null,
    /** Dirección elegida a mano por el usuario; null = detección automática. */
    val readingDirection: ReadingDirection? = null,
    /** Color semilla (ARGB) extraído de la portada para el esquema Material You. */
    val coverSeedColor: Int? = null,
    /** Carpeta donde estaba el archivo al importarlo; agrupa la biblioteca por serie. */
    val folder: String? = null,
    /** Tamaño del archivo al registrarlo; sirve para encontrarlo si se mueve. */
    val fileSize: Long? = null,
    /** Huella rápida del archivo (FileFingerprint); lo reconoce aunque se renombre. */
    val fingerprint: String? = null,
    /** lastReadTimestamp que tenía al quitarlo de «Seguir leyendo»; al volver a leerlo reaparece. */
    val dismissedReadTimestamp: Long? = null
)

fun ComicEntity.toModel() = Comic(
    id = id,
    title = title,
    filePath = filePath,
    coverPath = coverPath,
    format = format,
    totalPages = totalPages,
    currentPage = currentPage,
    currentPanel = currentPanel,
    lastReadTimestamp = lastReadTimestamp,
    addedTimestamp = addedTimestamp,
    isFavorite = isFavorite,
    readingMode = readingMode,
    readingDirection = readingDirection,
    coverSeedColor = coverSeedColor,
    folder = folder,
    dismissedReadTimestamp = dismissedReadTimestamp
)
