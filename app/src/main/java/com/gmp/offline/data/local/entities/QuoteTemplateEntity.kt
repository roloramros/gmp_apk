package com.gmp.offline.data.local.entities

import androidx.room.Entity
import androidx.room.PrimaryKey

// Plantilla de cotización (versión 9 de la DB), p.ej. "Kit split phase".
// Espejo de `quote_templates` del backend (GET/PUT/DELETE /quote-templates).
// Solo el admin las crea y edita; admin y comercial las cargan en sus
// cotizaciones.
@Entity(tableName = "quote_templates")
data class QuoteTemplateEntity(
    @PrimaryKey val uuid: String,
    val name: String,
    val createdAt: Long, // epoch millis
    val updatedAt: Long, // epoch millis
)

// Material de una plantilla. Mismo formato que QuoteItemEntity: al cargar la
// plantilla, los materiales del catálogo toman el precio actual del catálogo
// y los personalizados usan `unitPrice`.
@Entity(tableName = "quote_template_items", primaryKeys = ["templateUuid", "itemUuid"])
data class QuoteTemplateItemEntity(
    val templateUuid: String,
    val itemUuid: String,
    val materialUuid: String?,
    val description: String,
    val unit: String?,
    val quantity: String,
    val unitPrice: String,
    val position: Int,
)
