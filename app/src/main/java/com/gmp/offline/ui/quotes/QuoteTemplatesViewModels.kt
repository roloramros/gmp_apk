package com.gmp.offline.ui.quotes

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gmp.offline.data.local.entities.MaterialEntity
import com.gmp.offline.data.local.entities.QuoteTemplateEntity
import com.gmp.offline.data.repository.MaterialsRepository
import com.gmp.offline.data.repository.QuoteDraftItem
import com.gmp.offline.data.repository.QuoteTemplatesRepository
import com.gmp.offline.data.repository.toDraftItems
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

data class QuoteTemplateRow(val template: QuoteTemplateEntity, val itemCount: Int)

internal fun templateRows(repository: QuoteTemplatesRepository): Flow<List<QuoteTemplateRow>> =
    combine(repository.observeTemplates(), repository.observeAllItems()) { templates, items ->
        val counts = items.groupingBy { it.templateUuid }.eachCount()
        templates.map { QuoteTemplateRow(it, counts[it.uuid] ?: 0) }
    }

@HiltViewModel
class QuoteTemplatesListViewModel @Inject constructor(
    repository: QuoteTemplatesRepository,
) : ViewModel() {
    val canManage: Boolean = repository.canManage

    val rows: StateFlow<List<QuoteTemplateRow>> = templateRows(repository)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
}

data class QuoteTemplateEditorState(
    val loaded: Boolean = false,
    val isNew: Boolean = true,
    val name: String = "",
    val items: List<QuoteDraftItem> = emptyList(),
    val dirty: Boolean = false,
)

@HiltViewModel
class QuoteTemplateEditorViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: QuoteTemplatesRepository,
    materialsRepository: MaterialsRepository,
) : ViewModel() {
    private val argUuid: String? = savedStateHandle.get<String>("templateUuid")
    private val templateUuid: String = argUuid ?: UUID.randomUUID().toString()

    // Solo el admin edita; el comercial ve la plantilla en modo lectura.
    val canManage: Boolean = repository.canManage

    private val _state = MutableStateFlow(QuoteTemplateEditorState(loaded = argUuid == null))
    val state: StateFlow<QuoteTemplateEditorState> = _state.asStateFlow()

    private val _messages = MutableStateFlow<String?>(null)
    val messages: StateFlow<String?> = _messages.asStateFlow()

    val catalog: StateFlow<List<MaterialEntity>> = materialsRepository.observeMaterials()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        if (argUuid != null) {
            viewModelScope.launch {
                val loaded = repository.get(argUuid)
                _state.value = if (loaded == null) {
                    QuoteTemplateEditorState(loaded = true)
                } else {
                    QuoteTemplateEditorState(
                        loaded = true,
                        isNew = false,
                        name = loaded.template.name,
                        items = loaded.toDraftItems(),
                    )
                }
            }
        }
    }

    fun clearMessage() { _messages.value = null }

    private fun edit(transform: (QuoteTemplateEditorState) -> QuoteTemplateEditorState) {
        if (!canManage) return
        _state.update { transform(it).copy(dirty = true) }
    }

    fun setName(value: String) = edit { it.copy(name = value) }

    fun addCatalogItems(selection: List<Pair<String, String>>) {
        val newItems = catalogDraftItems(selection, catalog.value)
        if (newItems.isNotEmpty()) edit { it.copy(items = it.items + newItems) }
    }

    fun addCustomItem(name: String, unit: String, quantity: String, unitPrice: String) = edit {
        it.copy(items = it.items + QuoteDraftItem(description = name, unit = unit, quantity = quantity, unitPrice = unitPrice))
    }

    fun updateItem(itemUuid: String, quantity: String, unitPrice: String) = edit { state ->
        state.copy(items = state.items.map { if (it.uuid == itemUuid) it.copy(quantity = quantity, unitPrice = unitPrice) else it })
    }

    fun removeItem(itemUuid: String) = edit { state -> state.copy(items = state.items.filterNot { it.uuid == itemUuid }) }

    fun save(onDone: () -> Unit = {}) {
        viewModelScope.launch {
            val current = _state.value
            if (current.name.isBlank()) {
                _messages.value = "Escribe un nombre para la plantilla."
                return@launch
            }
            if (repository.save(templateUuid, current.name, current.items) == null) {
                _messages.value = "Solo el admin puede modificar plantillas."
                return@launch
            }
            _state.update { it.copy(isNew = false, dirty = false) }
            _messages.value = "Plantilla guardada."
            onDone()
        }
    }

    fun delete(onDone: () -> Unit) {
        viewModelScope.launch {
            if (_state.value.isNew || repository.delete(templateUuid)) onDone()
            else _messages.value = "Solo el admin puede eliminar plantillas."
        }
    }
}
