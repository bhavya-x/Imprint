package com.photomemory.core.db.di

import android.content.Context
import com.photomemory.core.db.AppDatabase
import com.photomemory.core.db.dao.ClusterDao
import com.photomemory.core.db.dao.FaceDao
import com.photomemory.core.db.dao.IndexingJobDao
import com.photomemory.core.db.dao.OcrTokenDao
import com.photomemory.core.db.dao.PhotoDao
import com.photomemory.core.db.dao.PhotoFtsDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideAppDatabase(@ApplicationContext context: Context): AppDatabase =
        AppDatabase.build(context)

    @Provides fun providePhotoDao(db: AppDatabase): PhotoDao = db.photoDao()
    @Provides fun provideFaceDao(db: AppDatabase): FaceDao = db.faceDao()
    @Provides fun provideClusterDao(db: AppDatabase): ClusterDao = db.clusterDao()
    @Provides fun provideJobDao(db: AppDatabase): IndexingJobDao = db.indexingJobDao()
    @Provides fun provideOcrTokenDao(db: AppDatabase): OcrTokenDao = db.ocrTokenDao()
    @Provides fun providePhotoFtsDao(db: AppDatabase): PhotoFtsDao = db.photoFtsDao()
}
