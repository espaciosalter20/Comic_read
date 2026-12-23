package com.comicreader.app.di

import android.content.Context
import androidx.room.Room
import com.comicreader.app.core.detection.PanelDetectionEngine
import com.comicreader.app.core.detection.XyCutPanelDetector
import com.comicreader.app.core.extractors.ExtractorFactory
import com.comicreader.app.core.extractors.PageCache
import com.comicreader.app.data.local.AppDatabase
import com.comicreader.app.data.local.ComicDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, AppDatabase.NAME)
            .addMigrations(AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3, AppDatabase.MIGRATION_3_4, AppDatabase.MIGRATION_4_5, AppDatabase.MIGRATION_5_6, AppDatabase.MIGRATION_6_7, AppDatabase.MIGRATION_7_8, AppDatabase.MIGRATION_8_9, AppDatabase.MIGRATION_9_10, AppDatabase.MIGRATION_10_11, AppDatabase.MIGRATION_11_12, AppDatabase.MIGRATION_12_13)
            .build()

    @Provides
    fun provideComicDao(db: AppDatabase): ComicDao = db.comicDao()

    @Provides
    fun provideOnlineMetadataDao(db: AppDatabase) = db.onlineMetadataDao()

    @Provides
    fun provideSeriesAliasDao(db: AppDatabase) = db.seriesAliasDao()

    @Provides
    fun provideComicTagsDao(db: AppDatabase) = db.comicTagsDao()

    @Provides
    fun provideFavoritePanelDao(db: AppDatabase) = db.favoritePanelDao()

    @Provides
    fun provideExcludedFileDao(db: AppDatabase) = db.excludedFileDao()

    @Provides
    @Singleton
    fun provideExtractorFactory(@ApplicationContext context: Context) = ExtractorFactory(context)

    @Provides
    @Singleton
    fun providePageCache(@ApplicationContext context: Context) = PageCache(context)

    @Provides
    @Singleton
    fun providePanelDetector(): PanelDetectionEngine = XyCutPanelDetector()
}
