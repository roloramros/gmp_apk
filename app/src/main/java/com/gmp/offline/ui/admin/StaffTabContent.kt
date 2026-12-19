package com.gmp.offline.ui.admin

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gmp.offline.data.local.entities.StaffEntity
import com.gmp.offline.ui.theme.SolarAmberDeep
import com.gmp.offline.ui.theme.SolarError
import com.gmp.offline.ui.theme.SolarGreen
import com.gmp.offline.ui.theme.SolarSky

@Composable
fun StaffTabContent(
    searchQuery: String = "",
    viewModel: StaffViewModel = hiltViewModel(),
) {
    val staff by viewModel.staff.collectAsStateWithLifecycle()
    val jobs by viewModel.jobs.collectAsStateWithLifecycle()
    val jobWorkers by viewModel.jobWorkers.collectAsStateWithLifecycle()
    val isSaving by viewModel.isSaving.collectAsStateWithLifecycle()
    val errorMessage by viewModel.errorMessage.collectAsStateWithLifecycle()

    var showForm by remember { mutableStateOf(false) }
    var deactivating by remember { mutableStateOf<StaffEntity?>(null) }
    var historyMember by remember { mutableStateOf<StaffEntity?>(null) }
    var resettingMember by remember { mutableStateOf<StaffEntity?>(null) }
    var resetDoneFor by remember { mutableStateOf<String?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(resetDoneFor) {
        resetDoneFor?.let { name ->
            snackbarHostState.showSnackbar("Contraseña de $name cambiada.")
            resetDoneFor = null
        }
    }

    val normalizedQuery = searchQuery.trim()
    val visibleStaff = remember(staff, normalizedQuery) {
        if (normalizedQuery.isBlank()) staff
        else staff.filter { it.fullName.contains(normalizedQuery, ignoreCase = true) }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Listado", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Button(
                    onClick = {
                        viewModel.clearError()
                        showForm = true
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SolarGreen),
                ) {
                    Text("+ Añadir")
                }
            }

            if (visibleStaff.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (normalizedQuery.isNotBlank()) {
                            "No hay personal que coincida con \"$normalizedQuery\"."
                        } else {
                            "Aún no hay personal registrado."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(visibleStaff, key = { it.uuid }) { member ->
                        StaffRow(
                            member = member,
                            onHistory = { historyMember = member },
                            onResetPassword = {
                                viewModel.clearError()
                                resettingMember = member
                            },
                            onDeactivate = { deactivating = member },
                        )
                    }
                }
            }
        }
        SnackbarHost(snackbarHostState, modifier = Modifier.align(Alignment.BottomCenter))
    }

    resettingMember?.let { member ->
        ResetPasswordDialog(
            member = member,
            isSaving = isSaving,
            errorMessage = errorMessage,
            onDismiss = {
                resettingMember = null
                viewModel.clearError()
            },
            onSave = { newPassword ->
                viewModel.resetPassword(member.uuid, newPassword) {
                    resettingMember = null
                    resetDoneFor = member.fullName
                }
            },
        )
    }

    if (showForm) {
        StaffFormDialog(
            isSaving = isSaving,
            errorMessage = errorMessage,
            onDismiss = {
                showForm = false
                viewModel.clearError()
            },
            onSave = { fullName, phoneNumber, password, role ->
                viewModel.createStaff(fullName, phoneNumber, password, role) {
                    showForm = false
                }
            },
        )
    }

    historyMember?.let { member ->
        StaffWorkHistoryDialog(
            member = member,
            staff = staff,
            jobs = jobs,
            jobWorkers = jobWorkers,
            onDismiss = { historyMember = null },
        )
    }

    deactivating?.let { member ->
        AlertDialog(
            onDismissRequest = { deactivating = null },
            title = { Text("Eliminar usuario") },
            text = {
                Text(
                    "¿Eliminar a \"${member.fullName}\"? Perderá acceso de inmediato, pero su historial de trabajos se conserva.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deactivate(member.uuid)
                    deactivating = null
                }) {
                    Text("Sí, eliminar", color = SolarError)
                }
            },
            dismissButton = {
                TextButton(onClick = { deactivating = null }) {
                    Text("Cancelar")
                }
            },
        )
    }
}

@Composable
private fun StaffRow(
    member: StaffEntity,
    onHistory: () -> Unit,
    onResetPassword: () -> Unit,
    onDeactivate: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(member.fullName, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        member.phone,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(8.dp))
                    RoleTag(member.role)
                }
            }

            IconButton(onClick = onHistory) {
                Icon(
                    Icons.Filled.DateRange,
                    contentDescription = "Ver trabajos de ${member.fullName}",
                    tint = SolarGreen,
                )
            }

            IconButton(onClick = onResetPassword) {
                Icon(
                    Icons.Filled.Lock,
                    contentDescription = "Reiniciar contraseña de ${member.fullName}",
                    tint = SolarAmberDeep,
                )
            }

            if (member.role != "admin") {
                IconButton(onClick = onDeactivate) {
                    Icon(Icons.Filled.Delete, contentDescription = "Eliminar", tint = SolarError)
                }
            }
        }
    }
}

@Composable
private fun RoleTag(role: String) {
    val (label, color) = when (role) {
        "admin" -> "Admin" to SolarSky
        "comercial" -> "Comercial" to SolarAmberDeep
        else -> "Trabajador" to SolarGreen
    }
    Box(
        modifier = Modifier.background(color.copy(alpha = 0.14f), RoundedCornerShape(50)),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun StaffFormDialog(
    isSaving: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onSave: (fullName: String, phoneNumber: String, password: String, role: String) -> Unit,
) {
    var fullName by remember { mutableStateOf("") }
    var phoneNumber by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var role by remember { mutableStateOf(STAFF_ROLES.first().value) }
    var roleMenuExpanded by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Añadir trabajador o comercial") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = fullName,
                    onValueChange = { fullName = it },
                    label = { Text("Nombre") },
                    placeholder = { Text("Nombre y apellidos") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = staffFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = phoneNumber,
                    onValueChange = { phoneNumber = it },
                    label = { Text("Teléfono") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    shape = RoundedCornerShape(14.dp),
                    colors = staffFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Contraseña inicial") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    shape = RoundedCornerShape(14.dp),
                    colors = staffFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )

                Box(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = STAFF_ROLES.first { it.value == role }.label,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Rol") },
                        trailingIcon = { Icon(Icons.Filled.ArrowDropDown, contentDescription = null, tint = SolarGreen) },
                        shape = RoundedCornerShape(14.dp),
                        colors = staffFieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .clickable { roleMenuExpanded = true },
                    )
                    DropdownMenu(expanded = roleMenuExpanded, onDismissRequest = { roleMenuExpanded = false }) {
                        STAFF_ROLES.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option.label) },
                                onClick = {
                                    role = option.value
                                    roleMenuExpanded = false
                                },
                            )
                        }
                    }
                }

                if (errorMessage != null) {
                    Text(errorMessage, color = SolarError, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            if (isSaving) {
                CircularProgressIndicator(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    color = SolarGreen,
                    strokeWidth = 2.dp,
                )
            } else {
                TextButton(onClick = { onSave(fullName, phoneNumber, password, role) }) {
                    Text("Crear usuario")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSaving) {
                Text("Cancelar")
            }
        },
    )
}

@Composable
private fun ResetPasswordDialog(
    member: StaffEntity,
    isSaving: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onSave: (newPassword: String) -> Unit,
) {
    var password by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var localError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = { Text("Reiniciar contraseña") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Escribe la nueva contraseña de \"${member.fullName}\" y díselo para que pueda entrar con ella.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it; localError = null },
                    label = { Text("Nueva contraseña") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    shape = RoundedCornerShape(14.dp),
                    colors = staffFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = confirmation,
                    onValueChange = { confirmation = it; localError = null },
                    label = { Text("Repetir contraseña") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    shape = RoundedCornerShape(14.dp),
                    colors = staffFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                val shownError = localError ?: errorMessage
                if (shownError != null) {
                    Text(shownError, color = SolarError, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            if (isSaving) {
                CircularProgressIndicator(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    color = SolarGreen,
                    strokeWidth = 2.dp,
                )
            } else {
                TextButton(onClick = {
                    if (password != confirmation) {
                        localError = "Las contraseñas no coinciden."
                    } else {
                        onSave(password)
                    }
                }) {
                    Text("Cambiar contraseña")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSaving) {
                Text("Cancelar")
            }
        },
    )
}

@Composable
private fun staffFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = SolarGreen,
    unfocusedBorderColor = SolarGreen.copy(alpha = 0.35f),
    focusedLabelColor = SolarGreen,
    cursorColor = SolarGreen,
)
