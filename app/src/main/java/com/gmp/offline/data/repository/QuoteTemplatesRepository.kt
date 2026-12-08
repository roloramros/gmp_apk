package com.gmp.offline.data.repository

import com.gmp.offline.data.local.dao.PendingOperationDao
import com.gmp.offline.data.local.dao.QuoteTemplateDao
import com.gmp.offline.data.local.entities.MaterialEntity
import com.gmp.offline.data.local.entities.PendingOperationEntity
import com.gmp.offline.data.local.entities.QuoteTemplateEntity
import com.gmp.offline.data.local.entities.QuoteTemplateItemEntity
import com.gmp.offline.data.remote.ApiService
import com.gmp.offline.data.remote.dto.RemoteQuoteItemDto
import com.gmp.offline.data.remote.dto.UpsertQuoteTemplateRequest
import com.gmp.offline.data.session.SessionManager
import com.gmp.offline.sync.SyncScheduler
import com.google.gson.Gson
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class QuoteTemplateWithItems(val template: QuoteTemplateEntity, val items: List<QuoteTemplateItemEntity>)

// Plantillas de cotización. Mismo esquema offline-first que QuotesRepository
// (Room + outbox con PUT/DELETE /quote-templates/{uuid} + lista completa al
// sincronizar). Solo el admin las crea, edita o borra; el backend aplica la
// misma regla.
@Singleton
class QuoteTemplatesRepository @Inject constructor(
    private val dao: QuoteTemplateDao,
    private val pendingOperationDao: PendingOperationDao,
    private val sessionManager: SessionManager,
    private val syncScheduler: SyncScheduler,
    private val apiService: ApiService,
) {
    private val gson = Gson()

    val canManage: Boolean get() = sessionManager.role == "admin"

    fun observeTemplates(): Flow<List<QuoteTemplateEntity>> = dao.observeAll()

    fun observeAllItems(): Flow<List<QuoteTemplateItemEntity>> = dao.observeAllItems()

    suspend fun get(uuid: String): QuoteTemplateWithItems? {
        val template = dao.getTemplate(uuid) ?: return null
        return QuoteTemplateWithItems(template, dao.getItems(uuid))
    }

    suspend fun save(uuid: String?, name: String, items: List<QuoteDraftItem>): String? {
        if (!canManage || name.isBlank()) return null
        val existing = uuid?.let { dao.getTemplate(it) }
        val now = System.currentTimeMillis()
        val templateUuid = existing?.uuid ?: uuid ?: UUID.randomUUID().toString()
        val template = QuoteTemplateEntity(
            uuid = templateUuid,
            name = name.trim(),
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
        )
        val localItems = items.mapIndexed { index, item ->
            QuoteTemplateItemEntity(
                templateUuid = templateUuid,
                itemUuid = item.uuid,
                materialUuid = item.materialUuid,
                description = item.description.trim(),
                unit = item.unit?.trim()?.ifBlank { null },
                quantity = normalizeDecimal(item.quantity),
                unitPrice = normalizeDecimal(item.unitPrice),
                position = index,
            )
        }
        dao.save(template, localItems)
        val request = UpsertQuoteTemplateRequest(
            name = template.name,
            items = localItems.map {
                RemoteQuoteItemDto(it.itemUuid, it.materialUuid, it.description, it.unit, it.quantity, it.unitPrice, it.position)
            },
        )
        enqueue("/quote-templates/$templateUuid", "PUT", gson.toJson(request), now)
        return templateUuid
    }

    suspend fun delete(uuid: String): Boolean {
        if (!canManage) return false
        dao.delete(uuid)
        enqueue("/quote-templates/$uuid", "DELETE", "{}", System.currentTimeMillis())
        return true
    }

    // Materiales de la plantilla listos para agregar a una cotización: cada
    // uno con uuid nuevo (se pueden cargar varias plantillas o la misma dos
    // veces) y, si viene del catálogo, con el precio actual del catálogo.
    suspend fun itemsForQuote(templateUuid: String, catalog: List<MaterialEntity>): List<QuoteDraftItem> {
        val byUuid = catalog.associateBy { it.uuid }
        return dao.getItems(templateUuid).map { item ->
            val material = item.materialUuid?.let { byUuid[it] }
            QuoteDraftItem(
                materialUuid = item.materialUuid,
                description = material?.name ?: item.description,
                unit = material?.unit ?: item.unit,
                quantity = item.quantity,
                unitPrice = material?.defaultPrice?.takeIf { it.toBigDecimalOrNull() != null } ?: item.unitPrice,
            )
        }
    }

    suspend fun restoreFromServer() {
        if (sessionManager.role != "admin" && sessionManager.role != "comercial") return
        val remote = apiService.listQuoteTemplates()
        val pendingUuids = pendingOperationDao.getPendingPaths("/quote-templates/")
            .map { it.removePrefix("/quote-templates/").substringBefore('/') }
            .toSet()
        val templates = remote.map {
            QuoteTemplateEntity(
                uuid = it.uuid,
                name = it.name.orEmpty(),
                createdAt = parseMillis(it.createdAt),
                updatedAt = parseMillis(it.updatedAt),
            )
        }
        val items = remote.flatMap { template ->
            template.items.orEmpty().mapIndexed { index, item ->
                QuoteTemplateItemEntity(
                    templateUuid = template.uuid,
                    itemUuid = item.uuid,
                    materialUuid = item.materialUuid,
                    description = item.description,
                    unit = item.unit,
                    quantity = item.quantity,
                    unitPrice = item.unitPrice,
                    position = item.position.takeIf { it >= 0 } ?: index,
                )
            }
        }
        dao.replaceAll(templates, items, pendingUuids)
    }

    private suspend fun enqueue(path: String, method: String, payload: String, now: Long) {
        pendingOperationDao.insert(
            PendingOperationEntity(
                commandId = UUID.randomUUID().toString(),
                endpointPath = path,
                httpMethod = method,
                payloadJson = payload,
                status = "pending",
                createdAt = now,
            )
        )
        syncScheduler.triggerImmediateSync()
    }

    private fun normalizeDecimal(value: String): String =
        value.trim().replace(',', '.').toBigDecimalOrNull()?.stripTrailingZeros()?.toPlainString() ?: "0"

    private fun parseMillis(value: String?): Long =
        value?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() } ?: System.currentTimeMillis()
}

fun QuoteTemplateWithItems.toDraftItems(): List<QuoteDraftItem> = items.map {
    QuoteDraftItem(it.itemUuid, it.materialUuid, it.description, it.unit, it.quantity, it.unitPrice)
}
