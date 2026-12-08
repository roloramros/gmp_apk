package com.gmp.offline.sync

import com.gmp.offline.data.local.dao.PendingOperationDao
import javax.inject.Inject

// Resultado de vaciar el outbox, para que SyncWorker decida qué hacer.
enum class OutboxResult {
    // Se intentó mandar toda la cola (con o sin errores de negocio).
    COMPLETED,

    // Se cortó por falta de red o por un error transitorio del servidor
    // (5xx, 408, 429): hay que reintentar más tarde.
    RETRY_LATER,

    // El servidor rechazó el token (401). Los comandos siguen en la cola y
    // se mandan cuando el usuario vuelva a iniciar sesión.
    UNAUTHORIZED,
}

// Reproduce el outbox en orden (FIFO por createdAt), tal como pide el plan
// (sección 3.2: "El SyncWorker las reproduce en orden cuando hay red").
//
// Reglas:
// - Éxito (2xx): se borra del outbox. El servidor ya lo registró en su
//   `command_log`, así que un reenvío no duplicaría nada.
// - Sin red: el comando queda "pending" y se corta todo el procesamiento —
//   si no hubo red para el primero, tampoco la va a haber para el resto.
// - Error transitorio del servidor (5xx, 408, 429): queda "pending", se
//   cuenta el intento y se corta la cola para respetar el orden (un comando
//   posterior puede depender de este). Pasados MAX_TRANSIENT_ATTEMPTS se
//   marca "failed" para que un comando roto no trabe la cola para siempre.
// - 401 (token vencido o inválido): queda "pending" y se corta la cola. El
//   AuthInterceptor ya marcó la sesión como vencida y la app vuelve al
//   login; al entrar de nuevo con el mismo usuario se reenvía todo.
// - Otros 4xx (error de negocio, p.ej. 409 por conflicto): "failed" con el
//   detalle, y se SIGUE con el resto de la cola — un comando rechazado de un
//   job no debería trabar los de otros jobs.
class OutboxProcessor @Inject constructor(
    private val pendingOperationDao: PendingOperationDao,
    private val commandDispatcher: CommandDispatcher,
) {
    suspend fun processPending(): OutboxResult {
        val pending = pendingOperationDao.getPending()

        for (operation in pending) {
            val now = System.currentTimeMillis()
            when (val result = commandDispatcher.send(operation)) {
                is CommandResult.Success -> {
                    pendingOperationDao.delete(operation.commandId)
                }

                is CommandResult.HttpError -> {
                    val errorMessage = "HTTP ${result.code}: ${result.responseBody.take(500)}"
                    when {
                        result.code == 401 -> {
                            pendingOperationDao.updateStatus(
                                commandId = operation.commandId,
                                status = "pending",
                                attemptAt = now,
                                errorMessage = errorMessage,
                            )
                            return OutboxResult.UNAUTHORIZED
                        }

                        isTransient(result.code) -> {
                            if (operation.attemptCount + 1 >= MAX_TRANSIENT_ATTEMPTS) {
                                pendingOperationDao.updateStatus(
                                    commandId = operation.commandId,
                                    status = "failed",
                                    attemptAt = now,
                                    errorMessage = errorMessage,
                                )
                                // Se descarta este comando y se sigue con el resto.
                            } else {
                                pendingOperationDao.markTransientFailure(
                                    commandId = operation.commandId,
                                    attemptAt = now,
                                    errorMessage = errorMessage,
                                )
                                return OutboxResult.RETRY_LATER
                            }
                        }

                        else -> {
                            pendingOperationDao.updateStatus(
                                commandId = operation.commandId,
                                status = "failed",
                                attemptAt = now,
                                errorMessage = errorMessage,
                            )
                        }
                    }
                }

                is CommandResult.NetworkError -> {
                    pendingOperationDao.updateStatus(
                        commandId = operation.commandId,
                        status = "pending",
                        attemptAt = now,
                        errorMessage = result.message,
                    )
                    return OutboxResult.RETRY_LATER
                }
            }
        }
        return OutboxResult.COMPLETED
    }

    private fun isTransient(code: Int): Boolean = code >= 500 || code == 408 || code == 429

    companion object {
        // Con el backoff exponencial de WorkManager esto cubre varias horas
        // de servidor caído antes de dar el comando por perdido.
        const val MAX_TRANSIENT_ATTEMPTS = 10
    }
}
