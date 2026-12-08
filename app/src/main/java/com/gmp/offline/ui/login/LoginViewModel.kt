package com.gmp.offline.ui.login

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gmp.offline.data.remote.dto.CompanyDto
import com.gmp.offline.data.repository.AuthRepository
import com.gmp.offline.sync.SyncEngine
import com.gmp.offline.sync.SyncScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import javax.inject.Inject

private const val TAG = "GMP_LOGIN"
private const val COMPANIES_TIMEOUT_MS = 10_000L

sealed interface LoginUiState {
    data object Idle : LoginUiState
    data object LoadingCompanies : LoginUiState
    data object LoggingIn : LoginUiState
    data class Error(val message: String) : LoginUiState
    // El destino final (qué pantalla mostrar por rol) lo decide el NavGraph
    // leyendo AuthRepository.currentRole una vez que success = true.
    data object Success : LoginUiState
}

@HiltViewModel
class LoginViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val syncEngine: SyncEngine,
    private val syncScheduler: SyncScheduler,
) : ViewModel() {

    private val _uiState = MutableStateFlow<LoginUiState>(LoginUiState.Idle)
    val uiState: StateFlow<LoginUiState> = _uiState.asStateFlow()

    private val _companies = MutableStateFlow<List<CompanyDto>>(emptyList())
    val companies: StateFlow<List<CompanyDto>> = _companies.asStateFlow()

    init {
        loadCompanies()
    }

    fun loadCompanies() {
        viewModelScope.launch {
            _uiState.value = LoginUiState.LoadingCompanies
            Log.d(TAG, "loadCompanies: arrancando GET /companies")
            try {
                val result = withTimeout(COMPANIES_TIMEOUT_MS) {
                    authRepository.listCompanies()
                }
                Log.d(TAG, "loadCompanies: OK, ${result.size} empresas")
                _companies.value = result
                _uiState.value = LoginUiState.Idle
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "loadCompanies: TIMEOUT tras ${COMPANIES_TIMEOUT_MS}ms", e)
                _uiState.value = LoginUiState.Error(
                    "No se pudo cargar la lista de empresas: se agotó el tiempo de espera (${COMPANIES_TIMEOUT_MS / 1000}s). Revisá la conexión."
                )
            } catch (e: Exception) {
                Log.e(TAG, "loadCompanies: ERROR ${e.javaClass.simpleName}: ${e.message}", e)
                _uiState.value = LoginUiState.Error(
                    "No se pudo cargar la lista de empresas: ${e.javaClass.simpleName}: ${e.message}"
                )
            }
        }
    }

    fun login(companyId: String, phone: String, password: String) {
        val companyIdInt = companyId.toIntOrNull()
        if (companyIdInt == null) {
            _uiState.value = LoginUiState.Error("Elegí una empresa de la lista.")
            return
        }
        if (phone.isBlank() || password.isBlank()) {
            _uiState.value = LoginUiState.Error("Completá teléfono y contraseña.")
            return
        }
        val companyName = _companies.value.firstOrNull { it.id == companyId }?.name
        viewModelScope.launch {
            _uiState.value = LoginUiState.LoggingIn
            try {
                val keptLocalData = authRepository.login(companyIdInt, phone, password, companyName)
                if (keptLocalData) {
                    // Sesión vencida del mismo usuario: puede haber cambios
                    // en el outbox. El worker los manda primero y después
                    // hace el pull incremental.
                    syncScheduler.triggerImmediateSync()
                } else {
                    syncEngine.pull(forceFullResync = true)
                }
                syncScheduler.schedulePeriodic()
                _uiState.value = LoginUiState.Success
            } catch (e: Exception) {
                _uiState.value = LoginUiState.Error("No se pudo iniciar sesión: ${e.message}")
            }
        }
    }
}
