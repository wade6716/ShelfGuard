package com.shelfguard.app.di

import android.content.Context
import com.google.gson.Gson
import com.shelfguard.app.data.local.AppDatabase
import com.shelfguard.app.data.local.dao.BatchDao
import com.shelfguard.app.data.local.dao.ProductDao
import com.shelfguard.app.data.local.dao.SyncMutationDao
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
    fun provideDatabase(@ApplicationContext context: Context): AppDatabase {
        return AppDatabase.buildDatabase(context)
    }

    @Provides
    fun provideProductDao(db: AppDatabase): ProductDao {
        return db.productDao()
    }

    @Provides
    fun provideBatchDao(db: AppDatabase): BatchDao {
        return db.batchDao()
    }

    @Provides
    fun provideSyncMutationDao(db: AppDatabase): SyncMutationDao {
        return db.syncMutationDao()
    }

    @Provides
    @Singleton
    fun provideGson(): Gson {
        return Gson()
    }
}
