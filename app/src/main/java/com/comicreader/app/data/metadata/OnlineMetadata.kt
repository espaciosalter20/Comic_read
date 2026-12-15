package com.comicreader.app.data.metadata

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import com.comicreader.app.data.local.ComicEntity
import kotlinx.coroutines.flow.Flow

enum class MetadataSource(val label: String) {
    METRON("Metron"),
    GCD("Grand Comics Database"),
    ANILIST("AniList"),
    OPEN_LIBRARY("Open Library"),
    GOOGLE_BOOKS("Google Books");

    val isBook: Boolean get() = this == OPEN_LIBRARY || this == GOOGLE_BOOKS
}

enum class LookupStatus {
    /** Encontrado automáticamente con buena puntuación. */
    MATCHED,
    /** Elegido por el usuario: no se vuelve a buscar solo. */
    CONFIRMED,
    /** Hubo resultados pero ninguno claro: el usuario puede elegir. */
    NEEDS_REVIEW,
    /** Sin resultados. */
    NOT_FOUND
}

/**
 * Caché de los datos obtenidos en línea para un cómic. Uno por cómic; se borra
 * con él.
 */
@Entity(
    tableName = "online_metadata",
    foreignKeys = [ForeignKey(
        entity = ComicEntity::class,
        parentColumns = ["id"],
        childColumns = ["comicId"],
        onDelete = ForeignKey.CASCADE
    )]
)
data class OnlineMetadata(
    @PrimaryKey val comicId: Long,
    val source: MetadataSource,
    val status: LookupStatus,
    val remoteId: Long? = null,
    val title: String? = null,
    val series: String? = null,
    val number: String? = null,
    val year: Int? = null,
    val writers: String? = null,
    val artists: String? = null,
    val publisher: String? = null,
    val summary: String? = null,
    val genres: String? = null,
    val coverUrl: String? = null,
    val siteUrl: String? = null,
    val pageCount: Int? = null,
    val updatedAt: Long = System.currentTimeMillis(),
    /** Id del servicio cuando no es numérico (Open Library, Google Books). */
    val remoteKey: String? = null,
    val isbn: String? = null,
    val language: String? = null
)

@Dao
interface OnlineMetadataDao {
    @Query("SELECT * FROM online_metadata WHERE comicId = :comicId")
    suspend fun get(comicId: Long): OnlineMetadata?

    @Query("SELECT * FROM online_metadata WHERE comicId = :comicId")
    fun observe(comicId: Long): Flow<OnlineMetadata?>

    /** Todos, para buscar en la biblioteca por autor, serie o editorial. */
    @Query("SELECT * FROM online_metadata")
    fun observeAll(): Flow<List<OnlineMetadata>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(metadata: OnlineMetadata)

    /** Datos aceptados (automáticos o elegidos) de toda la biblioteca. */
    @Query("SELECT * FROM online_metadata WHERE status IN ('MATCHED', 'CONFIRMED')")
    fun observeAccepted(): Flow<List<OnlineMetadata>>

    @Query("DELETE FROM online_metadata WHERE comicId = :comicId")
    suspend fun delete(comicId: Long)

    /** Cómics que todavía no se han buscado en línea. */
    @Query("SELECT c.id FROM comics c LEFT JOIN online_metadata m ON m.comicId = c.id WHERE m.comicId IS NULL")
    suspend fun comicsWithoutLookup(): List<Long>
}

/** Un resultado de búsqueda para que el usuario elija. */
data class MetadataCandidate(
    val source: MetadataSource,
    /** Id en el servicio: número en Metron/AniList, clave de texto en los de libros. */
    val remoteId: String,
    val title: String,
    val subtitle: String?,
    val number: String?,
    val year: Int?,
    val coverUrl: String?,
    val score: Double,
    // Lo que ya trae el resultado de búsqueda de libros, para no pedirlo otra vez
    val authors: String? = null,
    val publisher: String? = null,
    val isbn: String? = null,
    val pageCount: Int? = null,
    val summary: String? = null,
    val genres: String? = null,
    val language: String? = null,
    // Serie en Metron, para recordar la equivalencia con la del archivo
    val seriesId: Long? = null,
    val seriesName: String? = null,
    /** Número del archivo, cuando el resultado es una serie entera (GCD). */
    val fileNumber: String? = null
)

/** Texto propuesto para buscar y de dónde sale. */
data class QuerySuggestion(
    val query: String,
    /** Serie tal como viene del archivo. */
    val original: String,
    val kind: Kind
) {
    enum class Kind {
        /** El nombre del archivo, sin cambios. */
        FILE,
        /** Traducido al inglés con el diccionario de títulos españoles. */
        TRANSLATED,
        /** La serie que el usuario eligió para otro número de esta serie. */
        REMEMBERED
    }
}
