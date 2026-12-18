package com.gmp.offline.data.repository

import android.content.Context
import android.net.Uri
import com.gmp.offline.BuildConfig
import com.gmp.offline.data.local.dao.JobDao
import com.gmp.offline.data.local.dao.JobMaterialDao
import com.gmp.offline.data.local.dao.JobPhotoDao
import com.gmp.offline.data.local.dao.JobWorkerDao
import com.gmp.offline.data.local.dao.MaterialDao
import com.gmp.offline.data.local.entities.JobMaterialEntity
import com.gmp.offline.data.local.entities.JobPhotoEntity
import com.gmp.offline.data.local.entities.JobWorkerEntity
import com.gmp.offline.data.remote.dto.JobPhotoDto
import com.gmp.offline.data.remote.dto.toEntity
import com.gmp.offline.data.session.SessionManager
import com.gmp.offline.sync.CommandQueue
import com.gmp.offline.sync.CommandResult
import com.gmp.offline.util.PhotoCompressor
import com.google.gson.Gson
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import javax.inject.Inject

// Resultado de intentar agregar/reintentar una foto — la UI lo usa para
// mostrar un mensaje de error puntual sin tener que interpretar excepciones.
sealed interface PhotoActionResult {
    data object Success : PhotoActionResult
    data class Error(val message: String) : PhotoActionResult
}

// Agrupa lo que necesita una pantalla de detalle de job: sus trabajadores
// asignados, materiales y fotos — todo leído de Room. Desde Fase 6 Paso 2
// también agrega/quita materiales (comercial/admin/trabajador asignado),
// con el mismo patrón optimista + outbox que JobsRepository.
//
// Las fotos (subir/borrar) viven en JobPhotoRepository; acá solo se observan.
class JobDetailRepository @Inject constructor(
    private val jobDao: JobDao,
    private val jobWorkerDao: JobWorkerDao,
    private val jobMaterialDao: JobMaterialDao,
    private val jobPhotoDao: JobPhotoDao,
    private val materialDao: MaterialDao,
    private val commandQueue: CommandQueue,
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val sessionManager: SessionManager,
) {
    fun observeWorkers(jobUuid: String): Flow<List<JobWorkerEntity>> =
        jobWorkerDao.observeByJob(jobUuid)

    /**
     * Confirma de una sola vez la asignación de personal + fecha oficial
     * del montaje (card "Asignación de personal y fecha", solo admin según
     * jobsActionsController.js). Se dispara con el botón "Confirmar
     * asignación" de la UI, no al tocar cada checkbox — así varios cambios
     * de personal se mandan juntos en vez de un comando por tap.
     *
     * No valida solapes de horario a propósito: un mismo trabajador puede
     * quedar asignado a más de un montaje el mismo día (pedido explícito).
     *
     * Mismo patrón optimista + outbox de siempre: aplica todo en Room ya
     * mismo y encola un comando por cada cambio real (assign/unassign por
     * trabajador agregado/quitado, PATCH para la fecha). Cuando se agrega
     * al menos un trabajador y el job estaba en "pending", replica acá el
     * mismo efecto que ya hace el servidor (pasar a "assigned") para que la
     * UI no tenga que esperar el próximo /sync.
     */
    suspend fun confirmAssignment(jobUuid: String, scheduledIsoDate: String?, selectedWorkerUuids: Set<String>) {
        val nowIso = isoNowUtc()
        val currentWorkers = jobWorkerDao.getByJob(jobUuid)
        val currentUuids = currentWorkers.map { it.userUuid }.toSet()

        val toAdd = selectedWorkerUuids - currentUuids
        val toRemove = currentUuids - selectedWorkerUuids

        if (toAdd.isNotEmpty()) {
            jobWorkerDao.upsertAll(
                toAdd.map { workerUuid ->
                    JobWorkerEntity(
                        uuid = UUID.randomUUID().toString(),
                        jobUuid = jobUuid,
                        userUuid = workerUuid,
                        createdAt = nowIso,
                        updatedAt = nowIso,
                    )
                },
            )
            for (workerUuid in toAdd) {
                commandQueue.enqueue(
                    endpointPath = "/jobs/$jobUuid/assign",
                    httpMethod = "POST",
                    payload = mapOf("user_uuid" to workerUuid),
                )
            }
        }

        if (toRemove.isNotEmpty()) {
            val rowsToRemove = currentWorkers.filter { it.userUuid in toRemove }.map { it.uuid }
            jobWorkerDao.deleteByUuids(rowsToRemove)
            for (workerUuid in toRemove) {
                commandQueue.enqueue(
                    endpointPath = "/jobs/$jobUuid/unassign",
                    httpMethod = "POST",
                    payload = mapOf("user_uuid" to workerUuid),
                )
            }
        }

        val scheduledAt = scheduledIsoDate?.let { "${it}T00:00:00.000Z" }
        val job = jobDao.getByUuid(jobUuid)
        val dateChanged = job != null && job.scheduledAt != scheduledAt
        if (job != null) {
            val newStatus = if (toAdd.isNotEmpty() && job.status == "pending") "assigned" else job.status
            jobDao.upsertAll(listOf(job.copy(scheduledAt = scheduledAt, status = newStatus, updatedAt = nowIso)))
        }

        if (dateChanged) {
            commandQueue.enqueue(
                endpointPath = "/jobs/$jobUuid",
                httpMethod = "PATCH",
                payload = mapOf("scheduled_at" to scheduledAt),
            )
        }
    }

    fun observeMaterials(jobUuid: String): Flow<List<JobMaterialEntity>> =
        jobMaterialDao.observeByJob(jobUuid)

    fun observePhotos(jobUuid: String): Flow<List<JobPhotoEntity>> =
        jobPhotoDao.observeByJob(jobUuid)

    /**
     * Añade un material a un job — de catálogo (`materialUuid`) o de texto
     * libre (`freeTextDescription`); son mutuamente excluyentes según el
     * esquema de `job_materials` (ver fase1-diseno-datos-sync.md, 2.6).
     *
     * Si viene de catálogo y no se especifica `unitPrice`, se sugiere el
     * `defaultPrice` del material como valor inicial (decisión pendiente
     * marcada en avance_fase_3.md, sección 6.1, resuelta acá: se hereda si
     * el campo llega vacío desde la UI).
     */
    suspend fun addMaterial(
        jobUuid: String,
        materialUuid: String?,
        freeTextDescription: String?,
        quantity: String,
        unitPrice: String?,
    ) {
        val resolvedUnitPrice = unitPrice
            ?: materialUuid?.let { materialDao.getByUuid(it)?.defaultPrice }

        val itemUuid = UUID.randomUUID().toString()
        val nowIso = isoNowUtc()

        jobMaterialDao.upsertAll(
            listOf(
                JobMaterialEntity(
                    uuid = itemUuid,
                    jobUuid = jobUuid,
                    materialUuid = materialUuid,
                    freeTextDescription = freeTextDescription,
                    quantity = quantity,
                    unitPrice = resolvedUnitPrice,
                    createdAt = nowIso,
                    updatedAt = nowIso,
                ),
            ),
        )

        commandQueue.enqueue(
            endpointPath = "/jobs/$jobUuid/materials",
            httpMethod = "POST",
            payload = mapOf(
                "uuid" to itemUuid,
                "material_uuid" to materialUuid,
                "free_text_description" to freeTextDescription,
                "quantity" to quantity,
                "unit_price" to resolvedUnitPrice,
            ),
        )
    }

    /**
     * Quita (soft delete) un material ya agregado a un job.
     *
     * Nota: `jobMaterialUuid` es el `uuid` propio de la fila `job_materials`
     * (no el `uuid` del material de catálogo) — así se identifica el
     * registro puntual a borrar, siguiendo el mismo criterio que usa
     * `DELETE /materials/:uuid` para el catálogo. No se pudo confirmar este
     * detalle contra `jobMaterialsController.js` en esta sesión porque no
     * se tuvo el archivo a la vista; si el backend en realidad espera el
     * `uuid` del material de catálogo en su lugar, ajustar acá.
     */
    suspend fun removeMaterial(jobUuid: String, jobMaterialUuid: String) {
        // Borrado optimista local: se quita de Room ya mismo. Si el borrado
        // en servidor fallara por alguna regla de negocio, el próximo pull
        // de /sync lo restauraría (last-write-wins), igual que con jobs.
        jobMaterialDao.deleteByUuids(listOf(jobMaterialUuid))

        commandQueue.enqueue(
            endpointPath = "/jobs/$jobUuid/materials/$jobMaterialUuid",
            httpMethod = "DELETE",
            payload = emptyMap(),
        )
    }

    private fun isoNowUtc(): String {
        val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        format.timeZone = TimeZone.getTimeZone("UTC")
        return format.format(Date())
    }
}
