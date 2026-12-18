package com.gmp.offline.ui.common

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.gmp.offline.BuildConfig
import com.gmp.offline.data.local.entities.JobPhotoEntity
import com.gmp.offline.data.repository.JobPhotoRepository
import com.gmp.offline.ui.comercial.PhotoUiState
import com.gmp.offline.ui.theme.SolarError
import com.gmp.offline.ui.theme.SolarGreen
import java.io.File

/** Lo que Coil necesita para mostrar la foto: el archivo local si existe, si no la URL del servidor. */
fun jobPhotoModel(photo: JobPhotoEntity): Any? {
    photo.localPath?.let { path -> File(path).takeIf { it.exists() }?.let { return it } }
    if (photo.url.isBlank()) return null
    return "${BuildConfig.API_BASE_URL.trimEnd('/')}${photo.url}"
}

/** Fotos que se pueden mostrar (tienen archivo local o URL del servidor). */
fun viewableJobPhotos(photos: List<JobPhotoEntity>): List<JobPhotoEntity> =
    photos.filter { jobPhotoModel(it) != null }

/** Icono para las cards de la lista: muestra la cantidad de fotos y abre el carrusel. */
@Composable
fun JobPhotosBadgeButton(photos: List<JobPhotoEntity>, modifier: Modifier = Modifier) {
    val viewable = viewableJobPhotos(photos)
    if (viewable.isEmpty()) return
    var showCarousel by remember { mutableStateOf(false) }
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(SolarGreen.copy(alpha = 0.14f))
            .clickable { showCarousel = true }
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Filled.PhotoLibrary,
            contentDescription = "Ver fotos del montaje",
            tint = SolarGreen,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(4.dp))
        Text("${viewable.size}", style = MaterialTheme.typography.labelMedium, color = SolarGreen)
    }
    if (showCarousel) {
        JobPhotoCarouselDialog(photos = viewable, initialIndex = 0, onDismiss = { showCarousel = false })
    }
}

/** Visor a pantalla completa: se desliza horizontalmente entre las fotos. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun JobPhotoCarouselDialog(
    photos: List<JobPhotoEntity>,
    initialIndex: Int,
    onDismiss: () -> Unit,
) {
    if (photos.isEmpty()) return
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        val pagerState = rememberPagerState(
            initialPage = initialIndex.coerceIn(0, photos.lastIndex),
            pageCount = { photos.size },
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
            HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
                AsyncImage(
                    model = jobPhotoModel(photos[page]),
                    contentDescription = "Foto ${page + 1} del montaje",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.align(Alignment.TopEnd).padding(12.dp),
            ) {
                Icon(Icons.Filled.Close, contentDescription = "Cerrar", tint = Color.White)
            }
            if (photos.size > 1) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 28.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    photos.indices.forEach { index ->
                        Box(
                            modifier = Modifier
                                .size(if (index == pagerState.currentPage) 10.dp else 7.dp)
                                .clip(CircleShape)
                                .background(
                                    if (index == pagerState.currentPage) Color.White else Color.White.copy(alpha = 0.45f),
                                ),
                        )
                    }
                }
                Text(
                    "${pagerState.currentPage + 1} / ${photos.size}",
                    color = Color.White,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.align(Alignment.TopStart).padding(20.dp),
                )
            }
        }
    }
}

/**
 * Card "Fotos del montaje" del detalle (todos los roles). Hasta
 * [JobPhotoRepository.MAX_PHOTOS_PER_JOB] fotos por montaje, en cualquier estado.
 * Cada uno puede borrar sus propias fotos; el admin, todas.
 */
@Composable
fun JobPhotosCard(
    photos: List<JobPhotoEntity>,
    staffNames: Map<String, String>,
    currentUserUuid: String,
    photoState: PhotoUiState,
    canDelete: (JobPhotoEntity) -> Boolean,
    onAddPhoto: (Uri) -> Unit,
    onRetryPhoto: (String) -> Unit,
    onRemovePhoto: (String) -> Unit,
    onDismissError: () -> Unit,
) {
    val max = JobPhotoRepository.MAX_PHOTOS_PER_JOB
    val remaining = (max - photos.size).coerceAtLeast(0)
    val viewable = viewableJobPhotos(photos)
    var carouselIndex by remember { mutableStateOf<Int?>(null) }
    var photoToDelete by remember { mutableStateOf<JobPhotoEntity?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onAddPhoto(uri)
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Fotos del montaje",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "${photos.size} de $max fotos",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (remaining > 0 && photoState !is PhotoUiState.Uploading) {
                    Button(
                        onClick = {
                            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = SolarGreen),
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null)
                        Text(" Foto")
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            if (photos.isEmpty()) {
                Text(
                    "Todavía no hay fotos del montaje.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            photos.forEachIndexed { index, photo ->
                val model = jobPhotoModel(photo)
                val isOwn = photo.uploadedByUuid == currentUserUuid
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(enabled = model != null) {
                            carouselIndex = viewable.indexOfFirst { it.uuid == photo.uuid }.coerceAtLeast(0)
                        }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(SolarGreen.copy(alpha = 0.15f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (model != null) {
                            AsyncImage(
                                model = model,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Text("📷", style = MaterialTheme.typography.titleMedium)
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Foto ${index + 1}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        val author = if (isOwn) "ti" else staffNames[photo.uploadedByUuid]
                        Text(
                            when (photo.uploadStatus) {
                                "error" -> "Error al subir"
                                "uploading" -> "Subiendo..."
                                else -> author?.let { "Subida por $it" } ?: "Tocar para ver"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (photo.uploadStatus == "error") SolarError else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (isOwn && photo.uploadStatus == "error" && photoState !is PhotoUiState.Uploading) {
                        IconButton(onClick = { onRetryPhoto(photo.uuid) }) {
                            Icon(Icons.Filled.Refresh, contentDescription = "Reintentar", tint = SolarGreen)
                        }
                    }
                    if (canDelete(photo) && photo.uploadStatus != "uploading") {
                        IconButton(onClick = { photoToDelete = photo }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Borrar foto", tint = SolarError)
                        }
                    }
                }
            }

            if (photoState is PhotoUiState.Uploading) {
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(color = SolarGreen, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("Subiendo foto...", style = MaterialTheme.typography.bodyMedium)
                }
            }

            if (photoState is PhotoUiState.Error) {
                Spacer(Modifier.height(10.dp))
                Text(photoState.message, color = SolarError, style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = onDismissError) { Text("Cerrar") }
            }
        }
    }

    carouselIndex?.let { index ->
        JobPhotoCarouselDialog(photos = viewable, initialIndex = index, onDismiss = { carouselIndex = null })
    }

    photoToDelete?.let { photo ->
        AlertDialog(
            onDismissRequest = { photoToDelete = null },
            title = { Text("Borrar foto") },
            text = { Text("¿Seguro que deseas borrar esta foto del montaje?") },
            confirmButton = {
                TextButton(onClick = {
                    photoToDelete = null
                    onRemovePhoto(photo.uuid)
                }) { Text("Borrar", color = SolarError) }
            },
            dismissButton = {
                TextButton(onClick = { photoToDelete = null }) { Text("Cancelar") }
            },
        )
    }
}
