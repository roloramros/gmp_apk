package com.gmp.offline.ui.quotes

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gmp.offline.data.local.entities.MaterialEntity
import com.gmp.offline.data.local.entities.QuoteEntity
import com.gmp.offline.data.local.entities.StaffEntity
import com.gmp.offline.data.repository.MaterialsRepository
import com.gmp.offline.data.repository.QuoteDraft
import com.gmp.offline.data.repository.QuoteDraftItem
import com.gmp.offline.data.repository.QuoteTemplatesRepository
import com.gmp.offline.data.repository.QuoteWithItems
import com.gmp.offline.data.repository.QuotesRepository
import com.gmp.offline.data.repository.StaffRepository
import com.gmp.offline.data.repository.toDraft
import com.gmp.offline.data.repository.total
import com.gmp.offline.util.BillingPdfGenerator
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.util.UUID
import javax.inject.Inject

// Convierte la selección del diálogo de materiales (uuid del catálogo +
// cantidad) en filas de cotización/plantilla con el precio del catálogo.
internal fun catalogDraftItems(selection: List<Pair<String, String>>, catalog: List<MaterialEntity>): List<QuoteDraftItem> {
    val byUuid = catalog.associateBy { it.uuid }
    return selection.mapNotNull { (materialUuid, quantity) ->
        val material = byUuid[materialUuid] ?: return@mapNotNull null
        QuoteDraftItem(
            materialUuid = material.uuid,
            description = material.name,
            unit = material.unit,
            quantity = quantity.replace(',', '.'),
            unitPrice = material.defaultPrice?.takeIf { it.toBigDecimalOrNull() != null } ?: "0",
        )
    }
}

data class QuoteRow(
    val quote: QuoteEntity,
    val total: BigDecimal,
    val itemCount: Int,
)

@HiltViewModel
class QuotesListViewModel @Inject constructor(
    repository: QuotesRepository,
) : ViewModel() {
    val searchQuery = MutableStateFlow("")

    val rows: StateFlow<List<QuoteRow>> = combine(
        repository.observeQuotes(),
        repository.observeAllItems(),
        searchQuery,
    ) { quotes, items, query ->
        val itemsByQuote = items.groupBy { it.quoteUuid }
        val needle = query.trim().lowercase()
        quotes
            .filter {
                needle.isEmpty() ||
                    it.clientName.lowercase().contains(needle) ||
                    it.title.lowercase().contains(needle)
            }
            .map { quote ->
                val quoteItems = itemsByQuote[quote.uuid].orEmpty()
                val draftItems = quoteItems.map {
                    QuoteDraftItem(it.itemUuid, it.materialUuid, it.description, it.unit, it.quantity, it.unitPrice)
                }
                QuoteRow(quote, draftItems.total(), quoteItems.size)
            }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
}

data class QuoteEditorState(
    val loaded: Boolean = false,
    val isNew: Boolean = true,
    val canEdit: Boolean = true,
    val draft: QuoteDraft = QuoteDraft(),
    val dirty: Boolean = false,
    val createdByName: String? = null,
)

@HiltViewModel
class QuoteEditorViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: QuotesRepository,
    private val templatesRepository: QuoteTemplatesRepository,
    materialsRepository: MaterialsRepository,
    staffRepository: StaffRepository,
    @ApplicationContext private val appContext: Context,
) : ViewModel() {
    private val argUuid: String? = savedStateHandle.get<String>("quoteUuid")

    // Una cotización nueva recibe su uuid desde el principio, así guardar
    // varias veces (o guardar y luego generar el PDF) actualiza la misma.
    val quoteUuid: String = argUuid ?: UUID.randomUUID().toString()

    private val _state = MutableStateFlow(QuoteEditorState(loaded = argUuid == null))
    val state: StateFlow<QuoteEditorState> = _state.asStateFlow()

    private val _messages = MutableStateFlow<String?>(null)
    val messages: StateFlow<String?> = _messages.asStateFlow()

    val catalog: StateFlow<List<MaterialEntity>> = materialsRepository.observeMaterials()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val clients: StateFlow<List<StaffEntity>> = staffRepository.observeClients()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val templates: StateFlow<List<QuoteTemplateRow>> = templateRows(templatesRepository)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val canManageTemplates: Boolean = templatesRepository.canManage

    init {
        if (argUuid != null) {
            viewModelScope.launch {
                val loaded = repository.get(argUuid)
                _state.value = if (loaded == null) {
                    QuoteEditorState(loaded = true, isNew = true)
                } else {
                    QuoteEditorState(
                        loaded = true,
                        isNew = false,
                        canEdit = repository.canModify(loaded.quote),
                        draft = loaded.toDraft(),
                        createdByName = loaded.quote.createdByName,
                    )
                }
            }
        }
    }

    fun clearMessage() { _messages.value = null }

    private fun edit(transform: (QuoteDraft) -> QuoteDraft) {
        if (!_state.value.canEdit) return
        _state.update { it.copy(draft = transform(it.draft), dirty = true) }
    }

    fun setTitle(value: String) = edit { it.copy(title = value) }
    fun setClientName(value: String) = edit { it.copy(clientName = value) }
    fun setClientCi(value: String) = edit { it.copy(clientCi = value) }
    fun setClientPhone(value: String) = edit { it.copy(clientPhone = value) }
    fun setAddress(value: String) = edit { it.copy(address = value) }
    fun setNotes(value: String) = edit { it.copy(notes = value) }

    fun fillFromClient(client: StaffEntity) = edit {
        it.copy(clientName = client.fullName, clientPhone = client.phone)
    }

    fun addCatalogItems(selection: List<Pair<String, String>>) {
        val newItems = catalogDraftItems(selection, catalog.value)
        if (newItems.isNotEmpty()) edit { it.copy(items = it.items + newItems) }
    }

    // Agrega los materiales de la plantilla a los que ya tiene la cotización.
    fun loadTemplate(templateUuid: String) {
        viewModelScope.launch {
            val newItems = templatesRepository.itemsForQuote(templateUuid, catalog.value)
            if (newItems.isEmpty()) {
                _messages.value = "La plantilla no tiene materiales."
                return@launch
            }
            edit { it.copy(items = it.items + newItems) }
            _messages.value = "Se agregaron ${newItems.size} materiales de la plantilla."
        }
    }

    // Solo admin: crea una plantilla nueva con los materiales actuales.
    fun saveAsTemplate(name: String) {
        viewModelScope.launch {
            val items = _state.value.draft.items.map { it.copy(uuid = UUID.randomUUID().toString()) }
            val saved = templatesRepository.save(null, name, items)
            _messages.value = if (saved != null) "Plantilla \"${name.trim()}\" guardada." else "No se pudo guardar la plantilla."
        }
    }

    fun addCustomItem(name: String, unit: String, quantity: String, unitPrice: String) = edit {
        it.copy(items = it.items + QuoteDraftItem(description = name, unit = unit, quantity = quantity, unitPrice = unitPrice))
    }

    fun updateItem(itemUuid: String, quantity: String, unitPrice: String) = edit { draft ->
        draft.copy(items = draft.items.map { if (it.uuid == itemUuid) it.copy(quantity = quantity, unitPrice = unitPrice) else it })
    }

    fun removeItem(itemUuid: String) = edit { draft ->
        draft.copy(items = draft.items.filterNot { it.uuid == itemUuid })
    }

    // Guarda solo si hay cambios. Devuelve false si no se pudo guardar.
    suspend fun saveIfNeeded(): Boolean {
        val current = _state.value
        if (!current.canEdit) return !current.isNew
        if (!current.dirty && !current.isNew) return true
        if (current.draft.clientName.isBlank()) {
            _messages.value = "Escribe el nombre del cliente antes de guardar."
            return false
        }
        val saved = repository.save(quoteUuid, current.draft) ?: run {
            _messages.value = "No tienes permiso para modificar esta cotización."
            return false
        }
        _state.update { it.copy(isNew = false, dirty = false) }
        return saved.isNotEmpty()
    }

    fun save(onDone: () -> Unit = {}) {
        viewModelScope.launch {
            if (saveIfNeeded()) {
                _messages.value = "Cotización guardada."
                onDone()
            }
        }
    }

    fun delete(onDone: () -> Unit) {
        viewModelScope.launch {
            if (_state.value.isNew || repository.delete(quoteUuid)) onDone()
            else _messages.value = "No tienes permiso para eliminar esta cotización."
        }
    }

    private suspend fun readyForPdf(): QuoteWithItems? {
        if (_state.value.draft.items.isEmpty()) {
            _messages.value = "Agrega al menos un material para generar la cotización."
            return null
        }
        if (!saveIfNeeded()) return null
        return repository.get(quoteUuid)
    }

    fun downloadPdf() {
        viewModelScope.launch {
            val loaded = readyForPdf() ?: return@launch
            BillingPdfGenerator.saveQuoteToDownloads(appContext, loaded.quote, loaded.items)
                .onSuccess { _messages.value = "PDF guardado en $it" }
                .onFailure { _messages.value = it.message ?: "No se pudo guardar el PDF." }
        }
    }

    // Prepara el PDF y devuelve el Intent de compartir a la pantalla (que es
    // la que puede lanzar el selector de apps). Si el usuario comparte, la
    // cotización pasa a "Enviada".
    fun share(onReady: (Intent) -> Unit) {
        viewModelScope.launch {
            val loaded = readyForPdf() ?: return@launch
            val uri = BillingPdfGenerator.createQuoteShareUri(appContext, loaded.quote, loaded.items)
                .getOrElse {
                    _messages.value = it.message ?: "No se pudo preparar el PDF."
                    return@launch
                }
            if (_state.value.canEdit) {
                repository.markSent(quoteUuid)
                _state.update { it.copy(draft = it.draft.copy(status = QuotesRepository.STATUS_SENT)) }
            }
            onReady(shareIntent(uri, loaded.quote.clientName))
        }
    }

    private fun shareIntent(uri: Uri, clientName: String): Intent {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Cotización" + if (clientName.isNotBlank()) " - $clientName" else "")
            clipData = android.content.ClipData.newRawUri("", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(send, "Enviar cotización")
    }
}
