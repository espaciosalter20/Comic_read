package com.comicreader.app.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.comicreader.app.data.metadata.OnlineMetadata
import com.comicreader.app.data.metadata.OnlineMetadataDao
import com.comicreader.app.data.metadata.SeriesAlias
import com.comicreader.app.data.metadata.SeriesAliasDao

@Database(
    entities = [ComicEntity::class, OnlineMetadata::class, ExcludedFile::class, SeriesAlias::class, ComicTags::class, FavoritePanelEntity::class],
    version = 13,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun comicDao(): ComicDao
    abstract fun onlineMetadataDao(): OnlineMetadataDao
    abstract fun excludedFileDao(): ExcludedFileDao
    abstract fun seriesAliasDao(): SeriesAliasDao
    abstract fun comicTagsDao(): ComicTagsDao
    abstract fun favoritePanelDao(): FavoritePanelDao

    companion object {
        const val NAME = "comicverse.db"

        /** v2: posición de lectura de Readium para EPUB. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE comics ADD COLUMN epubLocator TEXT")
            }
        }

        /** v3: modo y dirección de lectura elegidos a mano por cómic. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE comics ADD COLUMN readingMode TEXT")
                db.execSQL("ALTER TABLE comics ADD COLUMN readingDirection TEXT")
            }
        }

        /** v4: color de la portada para el esquema Material You. */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE comics ADD COLUMN coverSeedColor INTEGER")
            }
        }

        /** v5: caché de metadatos de Metron y AniList. */
        /** Metadatos de libros: clave de texto del servicio, ISBN e idioma. */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `online_metadata` ADD COLUMN `remoteKey` TEXT")
                db.execSQL("ALTER TABLE `online_metadata` ADD COLUMN `isbn` TEXT")
                db.execSQL("ALTER TABLE `online_metadata` ADD COLUMN `language` TEXT")
            }
        }

        /** v7: archivos quitados de la biblioteca, para no reimportarlos con su carpeta. */
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `excluded_files` (`fileName` TEXT NOT NULL, " +
                        "`fileSize` INTEGER NOT NULL, `excludedAt` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`fileName`, `fileSize`))"
                )
            }
        }

        /** v8: carpeta de origen de cada cómic, para las pilas por serie. */
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `comics` ADD COLUMN `folder` TEXT")
            }
        }

        /** v9: equivalencias de series elegidas en «Buscar datos» (español → Metron). */
        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `series_alias` (`seriesKey` TEXT NOT NULL, " +
                        "`source` TEXT NOT NULL, `remoteSeriesId` INTEGER, `remoteName` TEXT NOT NULL, " +
                        "`updatedAt` INTEGER NOT NULL, PRIMARY KEY(`seriesKey`, `source`))"
                )
            }
        }

        /** v10: tamaño y huella de cada archivo, para encontrarlo si se mueve. */
        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `comics` ADD COLUMN `fileSize` INTEGER")
                db.execSQL("ALTER TABLE `comics` ADD COLUMN `fingerprint` TEXT")
            }
        }

        /** v11: autores y géneros leídos de cada archivo, para las recomendaciones. */
        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `comic_tags` (`comicId` INTEGER NOT NULL, `series` TEXT, " +
                        "`writers` TEXT, `artists` TEXT, `genres` TEXT, `publisher` TEXT, " +
                        "`scannedAt` INTEGER NOT NULL, PRIMARY KEY(`comicId`), " +
                        "FOREIGN KEY(`comicId`) REFERENCES `comics`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)"
                )
            }
        }

        /** v12: álbum de viñetas favoritas. */
        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `favorite_panels` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `comicId` INTEGER, " +
                        "`comicTitle` TEXT NOT NULL, `page` INTEGER NOT NULL, `panel` INTEGER NOT NULL, " +
                        "`boxLeft` REAL NOT NULL, `boxTop` REAL NOT NULL, `boxRight` REAL NOT NULL, `boxBottom` REAL NOT NULL, " +
                        "`fileName` TEXT NOT NULL, `width` INTEGER NOT NULL, `height` INTEGER NOT NULL, " +
                        "`seedColor` INTEGER, `savedAt` INTEGER NOT NULL, " +
                        "FOREIGN KEY(`comicId`) REFERENCES `comics`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL)"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_favorite_panels_comicId` ON `favorite_panels` (`comicId`)")
            }
        }

        /** v13: títulos quitados de «Seguir leyendo». */
        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `comics` ADD COLUMN `dismissedReadTimestamp` INTEGER")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `online_metadata` (
                        `comicId` INTEGER NOT NULL, `source` TEXT NOT NULL, `status` TEXT NOT NULL,
                        `remoteId` INTEGER, `title` TEXT, `series` TEXT, `number` TEXT, `year` INTEGER,
                        `writers` TEXT, `artists` TEXT, `publisher` TEXT, `summary` TEXT, `genres` TEXT,
                        `coverUrl` TEXT, `siteUrl` TEXT, `pageCount` INTEGER, `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`comicId`),
                        FOREIGN KEY(`comicId`) REFERENCES `comics`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
            }
        }
    }
}
