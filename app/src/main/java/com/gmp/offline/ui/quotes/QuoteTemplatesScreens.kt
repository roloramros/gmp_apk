package com.gmp.offline.ui.quotes

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gmp.offline.data.repository.QuoteDraftItem
import com.gmp.offline.data.repository.total
import com.gmp.offline.ui.comercial.AdminAddMaterialDialog
import com.gmp.offline.ui.theme.SolarAmber
import com.gmp.offline.ui.theme.SolarError
import com.gmp.offline.ui.theme.SolarGreen
import com.gmp.offline.ui.theme.SolarGreenDark

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuoteTemplatesListScreen(
    onBack: () -> Unit,
    onCreate: () -> Unit,
    onOpen: (String) -> Unit,
    viewModel: QuoteTemplatesListViewModel = hiltViewModel(),
) {
    val rows by viewModel.rows.collectAsStateWithLifecycle()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Plantillas de cotización") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, "Volver") } },
            )
        },
        floatingActionButton = {
            if (viewModel.canManage) {
                FloatingActionButton(onClick = onCreate, containerColor = SolarAmber, contentColor = SolarGreenDark) {
                    Icon(Icons.Filled.Add, "Nueva plantilla")
                }
            }
        },
    ) { padding ->
        if (rows.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding).padding(24.dp), contentAlignment = Alignment.Center) {
                Text(
                    if (viewModel.canManage) "Aún no hay plantillas. Toca + para crear la primera (por ejemplo, \"Kit split phase\")."
                    else "Aún no hay plantillas. Las crea el administrador.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(rows, key = { it.template.uuid }) { row ->
                    Card(
                        modifier = Modifier.fillMaxWidth().clickable { onOpen(row.template.uuid) },
                        shape = RoundedCornerShape(16.dp),
                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    ) {
                        Column(Modifier.padding(16.dp)) {
                            Text(row.template.name.ifBlank { "Sin nombre" }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                if (row.itemCount == 1) "1 material" else "${row.itemCount} materiales",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuoteTemplateEditorScreen(
    onBack: () -> Unit,
    viewModel: QuoteTemplateEditorViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val catalog by viewModel.catalog.collectAsStateWithLifecycle()
    val message by viewModel.messages.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val canManage = viewModel.canManage

    var showAddDialog by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<QuoteDraftItem?>(null) }
    var deletingItem by remember { mutableStateOf<QuoteDraftItem?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }

    LaunchedEffect(message) {
        message?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearMessage()
        }
    }

    fun goBack() { if (state.dirty) confirmDiscard = true else onBack() }
    BackHandler { goBack() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (state.isNew) "Nueva plantilla" else "Plantilla") },
                navigationIcon = { IconButton(onClick = { goBack() }) { Icon(Icons.Filled.ArrowBack, "Volver") } },
                actions = {
                    if (canManage) {
                        IconButton(onClick = { viewModel.save() }) { Icon(Icons.Filled.Save, "Guardar plantilla") }
                        if (!state.isNew) {
                            IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.Delete, "Eliminar plantilla") }
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        if (!state.loaded) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = SolarGreen)
            }
            return@Scaffold
        }
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!canManage) {
                Text(
                    "Solo el administrador puede modificar las plantillas. Puedes cargarlas desde una cotización.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            SectionCard("Nombre") {
                QuoteField(state.name, viewModel::setName, "Nombre (ej.: Kit split phase 6 kW) *", canManage)
            }
            SectionCard("Materiales") {
                if (canManage) {
                    Button(
                        onClick = { showAddDialog = true },
                        colors = ButtonDefaults.buttonColors(containerColor = SolarGreen),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null)
                        Text(" Agregar material")
                    }
                }
                if (state.items.isEmpty()) {
                    Text(
                        "Todavía no se han agregado materiales.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    state.items.forEachIndexed { index, item ->
                        QuoteItemRow(item, canManage, onEdit = { editing = item }, onDelete = { deletingItem = item })
                        if (index != state.items.lastIndex) HorizontalDivider()
                    }
                    HorizontalDivider(thickness = 1.5.dp)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Total de referencia", fontWeight = FontWeight.SemiBold)
                        Text("$" + state.items.total().toPlainString(), fontWeight = FontWeight.Bold, color = SolarGreenDark)
                    }
                    Text(
                        "Al cargar la plantilla en una cotización, los materiales del catálogo toman el precio actual del catálogo.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (showAddDialog) {
        AdminAddMaterialDialog(
            catalog = catalog,
            onDismiss = { showAddDialog = false },
            onAdd = { catalogItems, custom ->
                viewModel.addCatalogItems(catalogItems)
                custom?.let { viewModel.addCustomItem(it.name, it.unit, it.quantity, it.unitPrice) }
                showAddDialog = false
            },
        )
    }

    editing?.let { item ->
        QuoteItemEditDialog(item, onDismiss = { editing = null }, onSave = { quantity, unitPrice ->
            viewModel.updateItem(item.uuid, quantity, unitPrice)
            editing = null
        })
    }

    deletingItem?.let { item ->
        QuoteItemRemoveDialog(item, onDismiss = { deletingItem = null }, onConfirm = {
            viewModel.removeItem(item.uuid)
            deletingItem = null
        })
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Eliminar plantilla") },
            text = { Text("¿Eliminar esta plantilla? Las cotizaciones que ya la usaron no cambian.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    viewModel.delete(onBack)
                }) { Text("Sí, eliminar", color = SolarError) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancelar") } },
        )
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Cambios sin guardar") },
            text = { Text("¿Quieres guardar los cambios de esta plantilla antes de salir?") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDiscard = false
                    viewModel.save(onDone = onBack)
                }) { Text("Guardar", color = SolarGreen) }
            },
            dismissButton = {
                TextButton(onClick = {
                    confirmDiscard = false
                    onBack()
                }) { Text("Descartar", color = SolarError) }
            },
        )
    }
}

// Selector de plantilla dentro de una cotización.
@Composable
internal fun LoadTemplateDialog(
    templates: List<QuoteTemplateRow>,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Cargar plantilla") },
        text = {
            if (templates.isEmpty()) {
                Text("Todavía no hay plantillas. El administrador las crea en Cotizaciones › Plantillas.")
            } else {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        "Los materiales se agregan a los que ya tiene la cotización.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    templates.forEach { row ->
                        Column(
                            Modifier.fillMaxWidth().clickable { onSelect(row.template.uuid) }.padding(vertical = 10.dp),
                        ) {
                            Text(row.template.name, fontWeight = FontWeight.Medium)
                            Text(
                                if (row.itemCount == 1) "1 material" else "${row.itemCount} materiales",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        HorizontalDivider()
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

// Nombre para "Guardar como plantilla" (solo admin).
@Composable
internal fun SaveAsTemplateDialog(onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Guardar como plantilla") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Se crea una plantilla nueva con los materiales de esta cotización.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                QuoteField(name, { name = it }, "Nombre de la plantilla", enabled = true)
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = { onSave(name) }) { Text("Guardar", color = SolarGreen) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}
