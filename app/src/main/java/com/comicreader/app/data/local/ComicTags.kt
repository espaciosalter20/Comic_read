package com.comicreader.app.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * Autores, géneros y editorial que trae el propio archivo (ComicInfo.xml en
 * CBZ/CBR, OPF o información del PDF). Se leen una vez por título y sirven a
 * las recomendaciones sin tener que abrir cada archivo. Todos los campos
 * pueden ser null: la fila existe para no volver a leer el archivo.
 */
@Entity(
    tableName = "comic_tags",
    foreignKeys = [ForeignKey(
        entity = ComicEntity::class,
        parentColumns = ["id"],
        childColumns = ["comicId"],
        onDelete = ForeignKey.CASCADE
    )]
)
data class ComicTags(
    @PrimaryKey val comicId: Long,
    val series: String? = null,
    val writers: String? = null,
    val artists: String? = null,
    val genres: String? = null,
    val publisher: String? = null,
    val scannedAt: Long = System.currentTimeMillis()
)

@Dao
interface ComicTagsDao {
    @Query("SELECT * FROM comic_tags")
    fun observeAll(): Flow<List<ComicTags>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(tags: ComicTags)

    /** Títulos cuyo archivo aún no se ha leído en busca de etiquetas. */
    @Query("SELECT c.* FROM comics c LEFT JOIN comic_tags t ON t.comicId = c.id WHERE t.comicId IS NULL")
    suspend fun comicsWithoutTags(): List<ComicEntity>
}
