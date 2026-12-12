package com.comicreader.app.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [ComicEntity::class],
    version = 1,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun comicDao(): ComicDao

    companion object {
        const val NAME = "comicverse.db"
    }
}
