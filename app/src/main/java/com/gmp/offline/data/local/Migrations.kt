package com.gmp.offline.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

// Migraciones explícitas de Room. A partir de la versión 6 (la que tienen las
// APK ya instaladas) la base local NUNCA se borra al actualizar la app: cada
// cambio de esquema tiene que venir con su Migration acá y registrarse en
// DatabaseModule. Si falta una, la app falla al abrir la DB en vez de
// borrar en silencio el outbox con cambios sin sincronizar.
//
// Los esquemas se exportan a app/schemas/ (exportSchema = true) para poder
// comparar versiones al escribir la próxima migración.

// 6 -> 7: contador de reintentos en el outbox + rescate de comandos que la
// versión anterior marcó "failed" por errores que en realidad eran
// transitorios (5xx, 408, 429) o por sesión vencida (401). Vuelven a
// "pending" para que se reenvíen con el mismo X-Command-Id; el backend ya no
// guarda respuestas 5xx en command_log, así que el reintento se procesa de
// verdad.
val MIGRATION_6_7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE pending_operations ADD COLUMN attemptCount INTEGER NOT NULL DEFAULT 0",
        )
        db.execSQL(
            """
            UPDATE pending_operations
            SET status = 'pending'
            WHERE status = 'failed'
              AND (lastErrorMessage LIKE 'HTTP 5%'
                OR lastErrorMessage LIKE 'HTTP 401%'
                OR lastErrorMessage LIKE 'HTTP 408%'
                OR lastErrorMessage LIKE 'HTTP 429%')
            """.trimIndent(),
        )
    }
}

// 7 -> 8: cotizaciones previas (QuoteEntity / QuoteItemEntity). Solo crea
// tablas nuevas, no toca datos existentes. El SQL tiene que coincidir con el
// que genera Room para las entidades (tipos, NOT NULL y clave primaria), si
// no Room rechaza la migración al abrir la base.
val MIGRATION_7_8 = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `quotes` (
              `uuid` TEXT NOT NULL,
              `title` TEXT NOT NULL,
              `clientName` TEXT NOT NULL,
              `clientCi` TEXT,
              `clientPhone` TEXT,
              `address` TEXT,
              `notes` TEXT NOT NULL,
              `status` TEXT NOT NULL,
              `createdByUuid` TEXT,
              `createdByName` TEXT,
              `createdAt` INTEGER NOT NULL,
              `updatedAt` INTEGER NOT NULL,
              PRIMARY KEY(`uuid`)
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `quote_items` (
              `quoteUuid` TEXT NOT NULL,
              `itemUuid` TEXT NOT NULL,
              `materialUuid` TEXT,
              `description` TEXT NOT NULL,
              `unit` TEXT,
              `quantity` TEXT NOT NULL,
              `unitPrice` TEXT NOT NULL,
              `position` INTEGER NOT NULL,
              PRIMARY KEY(`quoteUuid`, `itemUuid`)
            )
            """.trimIndent(),
        )
    }
}

// 8 -> 9: plantillas de cotización (QuoteTemplateEntity /
// QuoteTemplateItemEntity). Solo crea tablas nuevas; mismo cuidado que en
// MIGRATION_7_8 para que el SQL coincida con el que genera Room.
val MIGRATION_8_9 = object : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `quote_templates` (
              `uuid` TEXT NOT NULL,
              `name` TEXT NOT NULL,
              `createdAt` INTEGER NOT NULL,
              `updatedAt` INTEGER NOT NULL,
              PRIMARY KEY(`uuid`)
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `quote_template_items` (
              `templateUuid` TEXT NOT NULL,
              `itemUuid` TEXT NOT NULL,
              `materialUuid` TEXT,
              `description` TEXT NOT NULL,
              `unit` TEXT,
              `quantity` TEXT NOT NULL,
              `unitPrice` TEXT NOT NULL,
              `position` INTEGER NOT NULL,
              PRIMARY KEY(`templateUuid`, `itemUuid`)
            )
            """.trimIndent(),
        )
    }
}

val ALL_MIGRATIONS = arrayOf<Migration>(
    MIGRATION_6_7,
    MIGRATION_7_8,
    MIGRATION_8_9,
)
