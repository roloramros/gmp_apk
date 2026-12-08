package com.gmp.offline.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.gmp.offline.data.local.entities.QuoteEntity
import com.gmp.offline.data.local.entities.QuoteItemEntity
import kotlinx.coroutines.flow.Flow

@Dao
abstract class QuoteDao {
    @Query("SELECT * FROM quotes ORDER BY updatedAt DESC")
    abstract fun observeAll(): Flow<List<QuoteEntity>>

    @Query("SELECT * FROM quote_items ORDER BY quoteUuid, position ASC")
    abstract fun observeAllItems(): Flow<List<QuoteItemEntity>>

    @Query("SELECT * FROM quotes WHERE uuid = :uuid LIMIT 1")
    abstract suspend fun getQuote(uuid: String): QuoteEntity?

    @Query("SELECT * FROM quote_items WHERE quoteUuid = :quoteUuid ORDER BY position ASC")
    abstract suspend fun getItems(quoteUuid: String): List<QuoteItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsertQuotes(quotes: List<QuoteEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsertItems(items: List<QuoteItemEntity>)

    @Query("DELETE FROM quote_items WHERE quoteUuid = :quoteUuid")
    abstract suspend fun deleteItems(quoteUuid: String)

    @Query("DELETE FROM quotes WHERE uuid = :uuid")
    abstract suspend fun deleteQuote(uuid: String)

    @Query("DELETE FROM quote_items WHERE quoteUuid NOT IN (:keep)")
    abstract suspend fun deleteItemsExcept(keep: List<String>)

    @Query("DELETE FROM quotes WHERE uuid NOT IN (:keep)")
    abstract suspend fun deleteQuotesExcept(keep: List<String>)

    @Transaction
    open suspend fun save(quote: QuoteEntity, items: List<QuoteItemEntity>) {
        upsertQuotes(listOf(quote))
        deleteItems(quote.uuid)
        if (items.isNotEmpty()) upsertItems(items)
    }

    @Transaction
    open suspend fun delete(uuid: String) {
        deleteItems(uuid)
        deleteQuote(uuid)
    }

    // Reemplaza la copia local por la lista del servidor, salvo las
    // cotizaciones en `keepLocal` (tienen cambios en el outbox que todavía no
    // llegaron al servidor: no se pisan ni se borran).
    @Transaction
    open suspend fun replaceAll(quotes: List<QuoteEntity>, items: List<QuoteItemEntity>, keepLocal: Set<String>) {
        // `keepLocal` es corto (solo lo que espera en el outbox), así que el
        // NOT IN no se acerca al límite de variables de SQLite.
        val keep = keepLocal.toList().ifEmpty { listOf("") }
        deleteItemsExcept(keep)
        deleteQuotesExcept(keep)
        val remote = quotes.filter { it.uuid !in keepLocal }
        if (remote.isNotEmpty()) upsertQuotes(remote)
        val remoteUuids = remote.map { it.uuid }.toSet()
        val remoteItems = items.filter { it.quoteUuid in remoteUuids }
        if (remoteItems.isNotEmpty()) upsertItems(remoteItems)
    }
}
