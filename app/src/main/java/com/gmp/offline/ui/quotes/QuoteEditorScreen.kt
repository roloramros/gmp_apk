package com.gmp.offline.ui.quotes

import android.content.ActivityNotFoundException
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gmp.offline.data.repository.QuoteDraftItem
import com.gmp.offline.data.repository.total
import com.gmp.offline.ui.comercial.AdminAddMaterialDialog
import com.gmp.offline.ui.theme.SolarError
import com.gmp.offline.ui.theme.SolarGreen
import com.gmp.offline.ui.theme.SolarGreenDark
import com.gmp.offline.util.BillingPdfGenerator
import java.math.BigDecimal
import java.math.RoundingMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuoteEditorScreen(
    onBack: () -> Unit,
    viewModel: QuoteEditorViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    val catalog by viewModel.catalog.collectAsStateWithLifecycle()
    val clients by viewModel.clients.collectAsStateWithLifecycle()
    val templates by viewModel.templates.collectAsStateWithLifecycle()
    val message by viewModel.messages.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var showAddDialog by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<QuoteDraftItem?>(null) }
    var deletingItem by remember { mutableStateOf<QuoteDraftItem?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    var clientMenuExpanded by remember { mutableStateOf(false) }
    var showLoadTemplate by remember { mutableStateOf(false) }
    var showSaveAsTemplate by remember { mutableStateOf(false) }

    LaunchedEffect(message) {
        message?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearMessage()
        }
    }

    val draft = state.draft
    val canEdit = state.canEdit
    val total = remember(draft.items) { draft.items.total() }

    fun goBack() {
        if (state.dirty) confirmDiscard = true else onBack()
    }
    BackHandler { goBack() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (state.isNew) "Nueva cotización" else "Cotización") },
                navigationIcon = { IconButton(onClick = { goBack() }) { Icon(Icons.Filled.ArrowBack, "Volver") } },
                actions = {
                    if (viewModel.canManageTemplates && draft.items.isNotEmpty()) {
                        IconButton(onClick = { showSaveAsTemplate = true }) { Icon(Icons.Filled.LibraryAdd, "Guardar como plantilla") }
                    }
                    if (canEdit) {
                        IconButton(onClick = { viewModel.save() }) { Icon(Icons.Filled.Save, "Guardar cotización") }
                    }
                    if (canEdit && !state.isNew) {
                        IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.Delete, "Eliminar cotización") }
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
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                QuoteStatusChip(draft.status)
                state.createdByName?.takeIf { it.isNotBlank() }?.let {
                    Text(
                        "  Creada por $it",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (!canEdit) {
                Text(
                    "Esta cotización la creó otro usuario. Puedes verla y enviarla, pero no modificarla.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SectionCard("Cliente") {
                if (canEdit && clients.isNotEmpty()) {
                    Box {
                        OutlinedButton(onClick = { clientMenuExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                            Text("Usar un cliente registrado")
                            Icon(Icons.Filled.ArrowDropDown, null)
                        }
                        DropdownMenu(expanded = clientMenuExpanded, onDismissRequest = { clientMenuExpanded = false }) {
                            clients.forEach { client ->
                                DropdownMenuItem(
                                    text = { Text(client.fullName) },
                                    onClick = {
                                        viewModel.fillFromClient(client)
                                        clientMenuExpanded = false
                                    },
                                )
                            }
                        }
                    }
                }
                QuoteField(draft.clientName, viewModel::setClientName, "Nombre del cliente *", canEdit)
                QuoteField(draft.clientCi, viewModel::setClientCi, "CI", canEdit)
                QuoteField(draft.clientPhone, viewModel::setClientPhone, "Teléfono", canEdit)
                QuoteField(draft.address, viewModel::setAddress, "Dirección", canEdit)
            }

            SectionCard("Descripción") {
                QuoteField(draft.title, viewModel::setTitle, "Título (ej.: Sistema solar 3 kW)", canEdit)
            }

            SectionCard("Materiales") {
                if (canEdit) {
                    Button(
                        onClick = { showAddDialog = true },
                        colors = ButtonDefaults.buttonColors(containerColor = SolarGreen),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null)
                        Text(" Agregar material")
                    }
                    OutlinedButton(onClick = { showLoadTemplate = true }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Filled.PlaylistAdd, contentDescription = null)
                        Text(" Cargar plantilla")
                    }
                }
                if (draft.items.isEmpty()) {
                    Text(
                        "Todavía no se han agregado materiales.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    draft.items.forEachIndexed { index, item ->
                        QuoteItemRow(
                            item = item,
                            canEdit = canEdit,
                            onEdit = { editing = item },
                            onDelete = { deletingItem = item },
                        )
                        if (index != draft.items.lastIndex) HorizontalDivider()
                    }
                    HorizontalDivider(thickness = 1.5.dp)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Total estimado", fontWeight = FontWeight.SemiBold)
                        Text("$" + total.toPlainString(), fontWeight = FontWeight.Bold, color = SolarGreenDark)
                    }
                }
            }

            SectionCard("Observaciones") {
                QuoteField(
                    value = draft.notes,
                    onValueChange = viewModel::setNotes,
                    label = "Observaciones para el cliente (opcional)",
                    enabled = canEdit,
                    singleLine = false,
                )
                Text(
                    BillingPdfGenerator.QUOTE_DISCLAIMER,
                    style = MaterialTheme.typography.bodySmall,
                    fontStyle = FontStyle.Italic,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { viewModel.downloadPdf() }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Filled.Download, contentDescription = null)
                    Text(" Guardar PDF")
                }
                Button(
                    onClick = {
                        viewModel.share { intent ->
                            try {
                                context.startActivity(intent)
                            } catch (e: ActivityNotFoundException) {
                                android.widget.Toast.makeText(context, "No hay apps para compartir el PDF.", android.widget.Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SolarGreen),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Filled.Share, contentDescription = null)
                    Text(" Enviar")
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

    if (showLoadTemplate) {
        LoadTemplateDialog(
            templates = templates,
            onDismiss = { showLoadTemplate = false },
            onSelect = {
                viewModel.loadTemplate(it)
                showLoadTemplate = false
            },
        )
    }

    if (showSaveAsTemplate) {
        SaveAsTemplateDialog(
            onDismiss = { showSaveAsTemplate = false },
            onSave = {
                viewModel.saveAsTemplate(it)
                showSaveAsTemplate = false
            },
        )
    }

    editing?.let { item ->
        QuoteItemEditDialog(
            item = item,
            onDismiss = { editing = null },
            onSave = { quantity, unitPrice ->
                viewModel.updateItem(item.uuid, quantity, unitPrice)
                editing = null
            },
        )
    }

    deletingItem?.let { item ->
        QuoteItemRemoveDialog(
            item = item,
            onDismiss = { deletingItem = null },
            onConfirm = {
                viewModel.removeItem(item.uuid)
                deletingItem = null
            },
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Eliminar cotización") },
            text = { Text("¿Eliminar esta cotización? Se borra para todos los usuarios de la empresa.") },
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
            text = { Text("¿Quieres guardar los cambios de esta cotización antes de salir?") },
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

@Composable
internal fun SectionCard(title: String, content: @Composable () -> Unit) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}

@Composable
internal fun QuoteField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    enabled: Boolean,
    singleLine: Boolean = true,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        readOnly = !enabled,
        singleLine = singleLine,
        minLines = if (singleLine) 1 else 3,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
internal fun QuoteItemRow(item: QuoteDraftItem, canEdit: Boolean, onEdit: () -> Unit, onDelete: () -> Unit) {
    val unitPrice = item.unitPrice.toBigDecimalOrNull() ?: BigDecimal.ZERO
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).let { if (canEdit) it.clickable(onClick = onEdit) else it },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(item.description, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(
                "${item.quantity} ${item.unit.orEmpty().ifBlank { "unidad" }} · $" +
                    unitPrice.setScale(2, RoundingMode.HALF_UP).toPlainString() + " c/u · $" + item.subtotal.toPlainString(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (canEdit) {
            IconButton(onClick = onEdit) { Icon(Icons.Filled.Edit, "Modificar ${item.description}", tint = SolarGreen) }
            IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, "Quitar ${item.description}", tint = SolarError) }
        }
    }
}

@Composable
internal fun QuoteItemEditDialog(item: QuoteDraftItem, onDismiss: () -> Unit, onSave: (quantity: String, unitPrice: String) -> Unit) {
    var quantity by remember(item.uuid) { mutableStateOf(item.quantity) }
    var unitPrice by remember(item.uuid) { mutableStateOf(item.unitPrice) }
    val validQuantity = (quantity.replace(',', '.').toBigDecimalOrNull() ?: BigDecimal.ZERO) > BigDecimal.ZERO
    val validPrice = unitPrice.replace(',', '.').toBigDecimalOrNull()?.let { it >= BigDecimal.ZERO } == true
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Modificar material") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(item.description, fontWeight = FontWeight.Medium)
                OutlinedTextField(quantity, { quantity = it }, label = { Text("Cantidad") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    unitPrice, { unitPrice = it },
                    label = { Text("Precio unitario") },
                    prefix = { Text("$") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(enabled = validQuantity && validPrice, onClick = {
                onSave(quantity.replace(',', '.'), unitPrice.replace(',', '.'))
            }) { Text("Guardar", color = SolarGreen) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
internal fun QuoteItemRemoveDialog(item: QuoteDraftItem, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Quitar material") },
        text = { Text("¿Quitar \"${item.description}\" de la lista?") },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Sí, quitar", color = SolarError) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}
