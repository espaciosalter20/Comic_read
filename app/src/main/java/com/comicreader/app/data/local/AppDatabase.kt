package com.comicreader.app.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [ComicEntity::class],
    version = 4,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun comicDao(): ComicDao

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
    }
}
