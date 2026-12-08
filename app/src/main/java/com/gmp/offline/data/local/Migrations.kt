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

val ALL_MIGRATIONS = arrayOf<Migration>(
    MIGRATION_6_7,
)
