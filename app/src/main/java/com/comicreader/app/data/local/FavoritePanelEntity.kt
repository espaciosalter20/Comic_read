package com.comicreader.app.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * Viñeta guardada en el álbum. La imagen recortada es una copia propia, así que
 * la viñeta sigue en el álbum aunque el cómic se quite de la biblioteca
 * ([comicId] pasa a null y ya no se puede abrir en su página).
 */
@Entity(
    tableName = "favorite_panels",
    foreignKeys = [
        ForeignKey(
            entity = ComicEntity::class,
            parentColumns = ["id"],
            childColumns = ["comicId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [Index(value = ["comicId"])]
)
data class FavoritePanelEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val comicId: Long?,
    val comicTitle: String,
    /** Página y viñeta, desde 0. */
    val page: Int,
    val panel: Int,
    /** Rectángulo de la viñeta en píxeles de la página. */
    val boxLeft: Float,
    val boxTop: Float,
    val boxRight: Float,
    val boxBottom: Float,
    /** Nombre del recorte dentro de la carpeta del álbum. */
    val fileName: String,
    val width: Int,
    val height: Int,
    /** Color más representativo (ARGB), para el brillo del álbum. */
    val seedColor: Int?,
    val savedAt: Long
)

@Dao
interface FavoritePanelDao {
    @Query("SELECT * FROM favorite_panels ORDER BY savedAt DESC, id DESC")
    fun observeAll(): Flow<List<FavoritePanelEntity>>

    @Query("SELECT * FROM favorite_panels WHERE comicId = :comicId AND page = :page")
    suspend fun onPage(comicId: Long, page: Int): List<FavoritePanelEntity>

    @Insert
    suspend fun insert(panel: FavoritePanelEntity): Long

    @Query("DELETE FROM favorite_panels WHERE id = :id")
    suspend fun delete(id: Long)
}
