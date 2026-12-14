package com.comicreader.app.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

/**
 * Archivo que el usuario quitó de la biblioteca. Al volver a importar una
 * carpeta (por ejemplo Descargas) se salta, para que no reaparezca. Se
 * identifica por nombre y tamaño, porque la copia interna ya no existe.
 */
@Entity(tableName = "excluded_files", primaryKeys = ["fileName", "fileSize"])
data class ExcludedFile(
    val fileName: String,
    val fileSize: Long,
    val excludedAt: Long = System.currentTimeMillis()
)

@Dao
interface ExcludedFileDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(file: ExcludedFile)

    @Query("SELECT EXISTS(SELECT 1 FROM excluded_files WHERE fileName = :name AND fileSize = :size)")
    suspend fun isExcluded(name: String, size: Long): Boolean

    @Query("DELETE FROM excluded_files WHERE fileName = :name")
    suspend fun forget(name: String)
}
