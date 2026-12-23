package com.comicreader.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.comicreader.app.data.models.ReadingDirection
import com.comicreader.app.data.models.ReadingMode
import kotlinx.coroutines.flow.Flow

@Dao
interface ComicDao {

    @Query("SELECT * FROM comics ORDER BY title COLLATE NOCASE ASC")
    fun observeByTitle(): Flow<List<ComicEntity>>

    @Query("SELECT * FROM comics ORDER BY addedTimestamp DESC")
    fun observeByDateAdded(): Flow<List<ComicEntity>>

    @Query("SELECT * FROM comics ORDER BY lastReadTimestamp DESC")
    fun observeByLastRead(): Flow<List<ComicEntity>>

    @Query("SELECT * FROM comics WHERE id = :id")
    suspend fun getById(id: Long): ComicEntity?

    @Query("SELECT * FROM comics WHERE filePath = :filePath LIMIT 1")
    suspend fun getByPath(filePath: String): ComicEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(comic: ComicEntity): Long

    @Query(
        "UPDATE comics SET currentPage = :page, currentPanel = :panel, " +
            "lastReadTimestamp = :timestamp WHERE id = :id"
    )
    suspend fun updateProgress(id: Long, page: Int, panel: Int, timestamp: Long)

    @Query(
        "UPDATE comics SET epubLocator = :locator, currentPage = :page, totalPages = :total, " +
            "lastReadTimestamp = :timestamp WHERE id = :id"
    )
    suspend fun updateEpubProgress(id: Long, locator: String, page: Int, total: Int, timestamp: Long)

    /** Última lectura de toda la biblioteca: cambia cada vez que se guarda progreso. */
    @Query("SELECT MAX(lastReadTimestamp) FROM comics")
    fun observeLastRead(): Flow<Long?>

    @Query("SELECT * FROM comics WHERE fingerprint IS NOT NULL")
    suspend fun getWithFingerprint(): List<ComicEntity>

    /** Progreso leído en otro dispositivo; la posición EPUB solo se cambia si llega una. */
    @Query(
        "UPDATE comics SET currentPage = :page, currentPanel = :panel, " +
            "epubLocator = COALESCE(:epubLocator, epubLocator), lastReadTimestamp = :timestamp WHERE id = :id"
    )
    suspend fun applySyncedProgress(id: Long, page: Int, panel: Int, epubLocator: String?, timestamp: Long)

    /** Lo quita de «Seguir leyendo» hasta la próxima lectura, sin tocar el progreso. */
    @Query("UPDATE comics SET dismissedReadTimestamp = lastReadTimestamp WHERE id = :id")
    suspend fun dismissFromContinueReading(id: Long)

    @Query("UPDATE comics SET readingMode = :mode WHERE id = :id")
    suspend fun setReadingMode(id: Long, mode: ReadingMode?)

    @Query("UPDATE comics SET readingDirection = :direction WHERE id = :id")
    suspend fun setReadingDirection(id: Long, direction: ReadingDirection?)

    @Query("SELECT epubLocator FROM comics WHERE id = :id")
    suspend fun getEpubLocator(id: Long): String?

    @Query("UPDATE comics SET totalPages = :totalPages WHERE id = :id")
    suspend fun updateTotalPages(id: Long, totalPages: Int)

    @Query("UPDATE comics SET coverPath = :coverPath WHERE id = :id")
    suspend fun updateCover(id: Long, coverPath: String)

    @Query("UPDATE comics SET coverSeedColor = :color WHERE id = :id")
    suspend fun updateCoverColor(id: Long, color: Int)

    @Query("SELECT * FROM comics WHERE coverPath IS NOT NULL AND coverSeedColor IS NULL")
    suspend fun getWithoutCoverColor(): List<ComicEntity>

    @Query("UPDATE comics SET isFavorite = :favorite WHERE id = :id")
    suspend fun setFavorite(id: Long, favorite: Boolean)

    @Query("UPDATE comics SET filePath = :filePath WHERE id = :id")
    suspend fun updateFilePath(id: Long, filePath: String)

    @Query(
        "UPDATE comics SET filePath = :filePath, folder = :folder, fileSize = :size, " +
            "fingerprint = :fingerprint WHERE id = :id"
    )
    suspend fun updateLocation(id: Long, filePath: String, folder: String?, size: Long, fingerprint: String?)

    @Query("UPDATE comics SET fileSize = :size, fingerprint = :fingerprint WHERE id = :id")
    suspend fun updateFingerprint(id: Long, size: Long, fingerprint: String)

    @Query("SELECT * FROM comics WHERE fingerprint IS NULL")
    suspend fun getWithoutFingerprint(): List<ComicEntity>

    @Query("SELECT * FROM comics")
    suspend fun getAll(): List<ComicEntity>

    @Query("SELECT * FROM comics WHERE filePath LIKE :prefix || '%'")
    suspend fun getUnderPath(prefix: String): List<ComicEntity>

    @Query("DELETE FROM comics WHERE id = :id")
    suspend fun delete(id: Long)
}
