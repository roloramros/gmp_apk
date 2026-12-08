package com.gmp.offline.data.local.entities

import androidx.room.Entity
import androidx.room.PrimaryKey

// Cotización previa, no ligada a un trabajo (versión 8 de la DB). Espejo de
// la tabla `quotes` del backend (GET/PUT/DELETE /quotes). Se comparte en toda
// la empresa: admin y comercial ven todas; el comercial solo modifica las que
// creó (`createdByUuid`).
@Entity(tableName = "quotes")
data class QuoteEntity(
    @PrimaryKey val uuid: String,
    val title: String,
    val clientName: String,
    val clientCi: String?,
    val clientPhone: String?,
    val address: String?,
    val notes: String,
    val status: String, // "draft" | "sent"
    val createdByUuid: String?,
    val createdByName: String?,
    val createdAt: Long, // epoch millis
    val updatedAt: Long, // epoch millis
)

// Material de una cotización. `materialUuid` apunta al catálogo cuando el
// material salió de ahí; `description`/`unit`/`unitPrice` guardan una copia
// para que la cotización no cambie si después se edita el catálogo.
@Entity(tableName = "quote_items", primaryKeys = ["quoteUuid", "itemUuid"])
data class QuoteItemEntity(
    val quoteUuid: String,
    val itemUuid: String,
    val materialUuid: String?,
    val description: String,
    val unit: String?,
    val quantity: String,
    val unitPrice: String,
    val position: Int,
)
