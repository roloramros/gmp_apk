package com.gmp.offline.data.repository

import com.gmp.offline.data.local.dao.PendingOperationDao
import com.gmp.offline.data.local.dao.QuoteDao
import com.gmp.offline.data.local.entities.PendingOperationEntity
import com.gmp.offline.data.local.entities.QuoteEntity
import com.gmp.offline.data.local.entities.QuoteItemEntity
import com.gmp.offline.data.remote.ApiService
import com.gmp.offline.data.remote.dto.RemoteQuoteItemDto
import com.gmp.offline.data.remote.dto.UpsertQuoteRequest
import com.gmp.offline.data.session.SessionManager
import com.gmp.offline.sync.SyncScheduler
import com.google.gson.Gson
import kotlinx.coroutines.flow.Flow
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class QuoteWithItems(val quote: QuoteEntity, val items: List<QuoteItemEntity>)

data class QuoteDraft(
    val title: String = "",
    val clientName: String = "",
    val clientCi: String = "",
    val clientPhone: String = "",
    val address: String = "",
    val notes: String = "",
    val status: String = QuotesRepository.STATUS_DRAFT,
    val items: List<QuoteDraftItem> = emptyList(),
)

data class QuoteDraftItem(
    val uuid: String = UUID.randomUUID().toString(),
    val materialUuid: String? = null,
    val description: String,
    val unit: String?,
    val quantity: String,
    val unitPrice: String,
) {
    val subtotal: BigDecimal
        get() = (quantity.toBigDecimalOrNull() ?: BigDecimal.ZERO)
            .multiply(unitPrice.toBigDecimalOrNull() ?: BigDecimal.ZERO)
            .setScale(2, RoundingMode.HALF_UP)
}

fun List<QuoteDraftItem>.total(): BigDecimal =
    fold(BigDecimal.ZERO) { acc, item -> acc + item.subtotal }.setScale(2, RoundingMode.HALF_UP)

// Cotizaciones previas (sin trabajo asociado). Offline-first como los
// apuntes: se guarda en Room y el documento completo se manda por el outbox
// con PUT /quotes/{uuid}; al sincronizar se trae la lista completa del
// servidor (ver SyncEngine.restoreQuotes).
@Singleton
class QuotesRepository @Inject constructor(
    private val quoteDao: QuoteDao,
    private val pendingOperationDao: PendingOperationDao,
    private val sessionManager: SessionManager,
    private val syncScheduler: SyncScheduler,
    private val apiService: ApiService,
) {
    private val gson = Gson()

    val isAdmin: Boolean get() = sessionManager.role == "admin"

    fun observeQuotes(): Flow<List<QuoteEntity>> = quoteDao.observeAll()

    fun observeAllItems(): Flow<List<QuoteItemEntity>> = quoteDao.observeAllItems()

    suspend fun get(uuid: String): QuoteWithItems? {
        val quote = quoteDao.getQuote(uuid) ?: return null
        return QuoteWithItems(quote, quoteDao.getItems(uuid))
    }

    // Admin modifica cualquiera; comercial solo las que creó (el backend
    // aplica la misma regla y responde 403 si no).
    fun canModify(quote: QuoteEntity?): Boolean {
        if (quote == null) return true
        if (isAdmin) return true
        return quote.createdByUuid != null && quote.createdByUuid == sessionManager.userUuid
    }

    suspend fun save(uuid: String?, draft: QuoteDraft): String? {
        val existing = uuid?.let { quoteDao.getQuote(it) }
        if (!canModify(existing)) return null
        val now = System.currentTimeMillis()
        val quoteUuid = existing?.uuid ?: uuid ?: UUID.randomUUID().toString()
        val quote = QuoteEntity(
            uuid = quoteUuid,
            title = draft.title.trim(),
            clientName = draft.clientName.trim(),
            clientCi = draft.clientCi.trim().ifBlank { null },
            clientPhone = draft.clientPhone.trim().ifBlank { null },
            address = draft.address.trim().ifBlank { null },
            notes = draft.notes.trim(),
            status = draft.status,
            createdByUuid = existing?.createdByUuid ?: sessionManager.userUuid,
            createdByName = existing?.createdByName ?: sessionManager.fullName,
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
        )
        val items = draft.items.mapIndexed { index, item ->
            QuoteItemEntity(
                quoteUuid = quoteUuid,
                itemUuid = item.uuid,
                materialUuid = item.materialUuid,
                description = item.description.trim(),
                unit = item.unit?.trim()?.ifBlank { null },
                quantity = normalizeDecimal(item.quantity),
                unitPrice = normalizeDecimal(item.unitPrice),
                position = index,
            )
        }
        quoteDao.save(quote, items)

        val request = UpsertQuoteRequest(
            title = quote.title,
            clientName = quote.clientName,
            clientCi = quote.clientCi,
            clientPhone = quote.clientPhone,
            address = quote.address,
            notes = quote.notes,
            status = quote.status,
            items = items.map {
                RemoteQuoteItemDto(it.itemUuid, it.materialUuid, it.description, it.unit, it.quantity, it.unitPrice, it.position)
            },
        )
        enqueue("/quotes/$quoteUuid", "PUT", gson.toJson(request), now)
        return quoteUuid
    }

    suspend fun markSent(uuid: String) {
        val loaded = get(uuid) ?: return
        if (loaded.quote.status == STATUS_SENT) return
        save(uuid, loaded.toDraft().copy(status = STATUS_SENT))
    }

    suspend fun delete(uuid: String): Boolean {
        val existing = quoteDao.getQuote(uuid) ?: return false
        if (!canModify(existing)) return false
        quoteDao.delete(uuid)
        enqueue("/quotes/$uuid", "DELETE", "{}", System.currentTimeMillis())
        return true
    }

    // Se llama desde SyncEngine después de vaciar el outbox. Solo admin y
    // comercial tienen acceso a /quotes.
    suspend fun restoreFromServer() {
        if (sessionManager.role != "admin" && sessionManager.role != "comercial") return
        val remote = apiService.listQuotes()
        val pendingUuids = pendingOperationDao.getPendingPaths("/quotes/")
            .map { it.removePrefix("/quotes/").substringBefore('/') }
            .toSet()
        val quotes = remote.map {
            QuoteEntity(
                uuid = it.uuid,
                title = it.title.orEmpty(),
                clientName = it.clientName.orEmpty(),
                clientCi = it.clientCi,
                clientPhone = it.clientPhone,
                address = it.address,
                notes = it.notes.orEmpty(),
                status = it.status ?: STATUS_DRAFT,
                createdByUuid = it.createdByUuid,
                createdByName = it.createdByName,
                createdAt = parseMillis(it.createdAt),
                updatedAt = parseMillis(it.updatedAt),
            )
        }
        val items = remote.flatMap { quote ->
            quote.items.orEmpty().mapIndexed { index, item ->
                QuoteItemEntity(
                    quoteUuid = quote.uuid,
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
        quoteDao.replaceAll(quotes, items, pendingUuids)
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

    companion object {
        const val STATUS_DRAFT = "draft"
        const val STATUS_SENT = "sent"
    }
}

fun QuoteWithItems.toDraft(): QuoteDraft = QuoteDraft(
    title = quote.title,
    clientName = quote.clientName,
    clientCi = quote.clientCi.orEmpty(),
    clientPhone = quote.clientPhone.orEmpty(),
    address = quote.address.orEmpty(),
    notes = quote.notes,
    status = quote.status,
    items = items.map {
        QuoteDraftItem(it.itemUuid, it.materialUuid, it.description, it.unit, it.quantity, it.unitPrice)
    },
)
