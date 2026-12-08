package com.gmp.offline.di

import android.content.Context
import androidx.room.Room
import com.gmp.offline.data.local.ALL_MIGRATIONS
import com.gmp.offline.data.local.GmpDatabase
import com.gmp.offline.data.local.dao.CatalogKitDao
import com.gmp.offline.data.local.dao.CatalogKitPhotoDao
import com.gmp.offline.data.local.dao.CatalogProductDao
import com.gmp.offline.data.local.dao.CatalogProductPhotoDao
import com.gmp.offline.data.local.dao.GalleryPhotoDao
import com.gmp.offline.data.local.dao.JobDao
import com.gmp.offline.data.local.dao.JobMaterialDao
import com.gmp.offline.data.local.dao.JobPhotoDao
import com.gmp.offline.data.local.dao.JobWorkerDao
import com.gmp.offline.data.local.dao.MaterialDao
import com.gmp.offline.data.local.dao.PendingOperationDao
import com.gmp.offline.data.local.dao.QuoteDao
import com.gmp.offline.data.local.dao.QuoteTemplateDao
import com.gmp.offline.data.local.dao.StaffDao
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
    fun provideDatabase(@ApplicationContext context: Context): GmpDatabase =
        Room.databaseBuilder(context, GmpDatabase::class.java, "gmp-offline.db")
            // Migraciones explícitas: las APK instaladas (versión 6 o más)
            // conservan su base local, incluido el outbox sin sincronizar.
            .addMigrations(*ALL_MIGRATIONS)
            // Solo builds de desarrollo muy viejas (versiones 1 a 5) se
            // recrean desde cero, igual que antes; el próximo /sync las
            // repuebla.
            .fallbackToDestructiveMigrationFrom(1, 2, 3, 4, 5)
            // Instalar una APK más vieja encima de una más nueva (downgrade)
            // no tiene migración posible: en ese caso se recrea la base.
            .fallbackToDestructiveMigrationOnDowngrade()
            .build()

    @Provides
    fun provideJobDao(db: GmpDatabase): JobDao = db.jobDao()

    @Provides
    fun provideJobWorkerDao(db: GmpDatabase): JobWorkerDao = db.jobWorkerDao()

    @Provides
    fun provideMaterialDao(db: GmpDatabase): MaterialDao = db.materialDao()

    @Provides
    fun provideJobMaterialDao(db: GmpDatabase): JobMaterialDao = db.jobMaterialDao()

    @Provides
    fun provideJobPhotoDao(db: GmpDatabase): JobPhotoDao = db.jobPhotoDao()

    @Provides
    fun provideStaffDao(db: GmpDatabase): StaffDao = db.staffDao()

    @Provides
    fun providePendingOperationDao(db: GmpDatabase): PendingOperationDao = db.pendingOperationDao()

    @Provides
    fun provideCatalogKitDao(db: GmpDatabase): CatalogKitDao = db.catalogKitDao()

    @Provides
    fun provideCatalogKitPhotoDao(db: GmpDatabase): CatalogKitPhotoDao = db.catalogKitPhotoDao()

    @Provides
    fun provideCatalogProductDao(db: GmpDatabase): CatalogProductDao = db.catalogProductDao()

    @Provides
    fun provideCatalogProductPhotoDao(db: GmpDatabase): CatalogProductPhotoDao = db.catalogProductPhotoDao()

    @Provides
    fun provideGalleryPhotoDao(db: GmpDatabase): GalleryPhotoDao = db.galleryPhotoDao()

    @Provides
    fun provideQuoteDao(db: GmpDatabase): QuoteDao = db.quoteDao()

    @Provides
    fun provideQuoteTemplateDao(db: GmpDatabase): QuoteTemplateDao = db.quoteTemplateDao()
}
