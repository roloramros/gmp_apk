package com.gmp.offline.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.gmp.offline.data.local.entities.QuoteTemplateEntity
import com.gmp.offline.data.local.entities.QuoteTemplateItemEntity
import kotlinx.coroutines.flow.Flow

@Dao
abstract class QuoteTemplateDao {
    @Query("SELECT * FROM quote_templates ORDER BY name COLLATE NOCASE ASC")
    abstract fun observeAll(): Flow<List<QuoteTemplateEntity>>

    @Query("SELECT * FROM quote_template_items ORDER BY templateUuid, position ASC")
    abstract fun observeAllItems(): Flow<List<QuoteTemplateItemEntity>>

    @Query("SELECT * FROM quote_templates WHERE uuid = :uuid LIMIT 1")
    abstract suspend fun getTemplate(uuid: String): QuoteTemplateEntity?

    @Query("SELECT * FROM quote_template_items WHERE templateUuid = :templateUuid ORDER BY position ASC")
    abstract suspend fun getItems(templateUuid: String): List<QuoteTemplateItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsertTemplates(templates: List<QuoteTemplateEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsertItems(items: List<QuoteTemplateItemEntity>)

    @Query("DELETE FROM quote_template_items WHERE templateUuid = :templateUuid")
    abstract suspend fun deleteItems(templateUuid: String)

    @Query("DELETE FROM quote_templates WHERE uuid = :uuid")
    abstract suspend fun deleteTemplate(uuid: String)

    @Query("DELETE FROM quote_template_items WHERE templateUuid NOT IN (:keep)")
    abstract suspend fun deleteItemsExcept(keep: List<String>)

    @Query("DELETE FROM quote_templates WHERE uuid NOT IN (:keep)")
    abstract suspend fun deleteTemplatesExcept(keep: List<String>)

    @Transaction
    open suspend fun save(template: QuoteTemplateEntity, items: List<QuoteTemplateItemEntity>) {
        upsertTemplates(listOf(template))
        deleteItems(template.uuid)
        if (items.isNotEmpty()) upsertItems(items)
    }

    @Transaction
    open suspend fun delete(uuid: String) {
        deleteItems(uuid)
        deleteTemplate(uuid)
    }

    // Igual que QuoteDao.replaceAll: lo que espera en el outbox no se pisa.
    @Transaction
    open suspend fun replaceAll(
        templates: List<QuoteTemplateEntity>,
        items: List<QuoteTemplateItemEntity>,
        keepLocal: Set<String>,
    ) {
        val keep = keepLocal.toList().ifEmpty { listOf("") }
        deleteItemsExcept(keep)
        deleteTemplatesExcept(keep)
        val remote = templates.filter { it.uuid !in keepLocal }
        if (remote.isNotEmpty()) upsertTemplates(remote)
        val remoteUuids = remote.map { it.uuid }.toSet()
        val remoteItems = items.filter { it.templateUuid in remoteUuids }
        if (remoteItems.isNotEmpty()) upsertItems(remoteItems)
    }
}
