package com.comicreader.app.data.metadata

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

/**
 * Equivalencia que el usuario eligió en «Buscar datos» entre el nombre de una
 * serie en sus archivos (por ejemplo «El Asombroso Hombre Araña») y la serie de
 * Metron («The Amazing Spider-Man», id 1234). Sirve para el resto de números de
 * esa serie.
 */
@Entity(tableName = "series_alias", primaryKeys = ["seriesKey", "source"])
data class SeriesAlias(
    /** Serie del archivo, normalizada (ver MetadataRepository.seriesKey). */
    val seriesKey: String,
    val source: MetadataSource,
    /** Id de la serie en el servicio, si lo da. */
    val remoteSeriesId: Long?,
    /** Nombre de la serie en el servicio. */
    val remoteName: String,
    val updatedAt: Long = System.currentTimeMillis()
)

@Dao
interface SeriesAliasDao {
    @Query("SELECT * FROM series_alias WHERE seriesKey = :key AND source = :source")
    suspend fun get(key: String, source: MetadataSource): SeriesAlias?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(alias: SeriesAlias)

    @Query("DELETE FROM series_alias WHERE seriesKey = :key AND source = :source")
    suspend fun delete(key: String, source: MetadataSource)
}
