package com.gmp.offline.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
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
import com.gmp.offline.data.local.entities.CatalogKitEntity
import com.gmp.offline.data.local.entities.CatalogKitPhotoEntity
import com.gmp.offline.data.local.entities.CatalogProductEntity
import com.gmp.offline.data.local.entities.CatalogProductPhotoEntity
import com.gmp.offline.data.local.entities.GalleryPhotoEntity
import com.gmp.offline.data.local.entities.JobEntity
import com.gmp.offline.data.local.entities.JobMaterialEntity
import com.gmp.offline.data.local.entities.JobPhotoEntity
import com.gmp.offline.data.local.entities.JobWorkerEntity
import com.gmp.offline.data.local.entities.MaterialEntity
import com.gmp.offline.data.local.entities.PendingOperationEntity
import com.gmp.offline.data.local.entities.QuoteEntity
import com.gmp.offline.data.local.entities.QuoteItemEntity
import com.gmp.offline.data.local.entities.QuoteTemplateEntity
import com.gmp.offline.data.local.entities.QuoteTemplateItemEntity
import com.gmp.offline.data.local.entities.StaffEntity

// Versión 1: primer esquema de la Fase 4, espejo 1:1 de las 6 entidades
// sincronizables + el outbox.
// Versión 2 (Fase 6, Paso 3): se agregan campos de "montaje" a JobEntity
// (clientName, clientCi, clientPhone, latitude, longitude, reference,
// siteNotes, price, paymentMethod, visitDate, proposedDate) para replicar
// exactamente la pantalla de comercial de la web legada.
// Versión 3 (Fase 6, Paso 4): se agregan `localPath`/`uploadStatus` a
// JobPhotoEntity para la foto única de comercial (ver comentario en la
// entidad).
// Versión 4 (feature "Catálogo"): se agregan CatalogKitEntity y
// CatalogKitPhotoEntity, espejo de catalog_kits/catalog_kit_photos.
// Versión 5 (sitio profesional): se agregan CatalogProductEntity/
// CatalogProductPhotoEntity (tienda de componentes) y GalleryPhotoEntity
// (galería de instalaciones), mismo patrón que la versión 4.
// Versión 6: se quita el campo `category` de CatalogProductEntity — se
// decidió no dividir la tienda por categorías.
// Versión 7: `attemptCount` en PendingOperationEntity (reintentos del
// outbox ante errores transitorios). Ver MIGRATION_6_7 en Migrations.kt.
// Versión 8: cotizaciones previas (QuoteEntity / QuoteItemEntity). Ver
// MIGRATION_7_8.
// Versión 9: plantillas de cotización (QuoteTemplateEntity /
// QuoteTemplateItemEntity). Ver MIGRATION_8_9.
//
// Desde la versión 6 ya hay APK instaladas con datos reales: NO se usa
// `fallbackToDestructiveMigration()`. Todo cambio de esquema sube `version`
// y agrega una Migration explícita en Migrations.kt (ver DatabaseModule.kt).
@Database(
    entities = [
        JobEntity::class,
        JobWorkerEntity::class,
        MaterialEntity::class,
        JobMaterialEntity::class,
        JobPhotoEntity::class,
        StaffEntity::class,
        PendingOperationEntity::class,
        CatalogKitEntity::class,
        CatalogKitPhotoEntity::class,
        CatalogProductEntity::class,
        CatalogProductPhotoEntity::class,
        GalleryPhotoEntity::class,
        QuoteEntity::class,
        QuoteItemEntity::class,
        QuoteTemplateEntity::class,
        QuoteTemplateItemEntity::class,
    ],
    version = 9,
    exportSchema = true,
)
abstract class GmpDatabase : RoomDatabase() {
    abstract fun jobDao(): JobDao
    abstract fun jobWorkerDao(): JobWorkerDao
    abstract fun materialDao(): MaterialDao
    abstract fun jobMaterialDao(): JobMaterialDao
    abstract fun jobPhotoDao(): JobPhotoDao
    abstract fun staffDao(): StaffDao
    abstract fun pendingOperationDao(): PendingOperationDao
    abstract fun catalogKitDao(): CatalogKitDao
    abstract fun catalogKitPhotoDao(): CatalogKitPhotoDao
    abstract fun catalogProductDao(): CatalogProductDao
    abstract fun catalogProductPhotoDao(): CatalogProductPhotoDao
    abstract fun galleryPhotoDao(): GalleryPhotoDao
    abstract fun quoteDao(): QuoteDao
    abstract fun quoteTemplateDao(): QuoteTemplateDao
}
