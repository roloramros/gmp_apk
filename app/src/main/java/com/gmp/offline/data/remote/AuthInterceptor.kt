package com.gmp.offline.data.remote

import com.gmp.offline.data.session.SessionManager
import okhttp3.Interceptor
import okhttp3.Response
import javax.inject.Inject

class AuthInterceptor @Inject constructor(
    private val sessionManager: SessionManager,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        val token = sessionManager.token
        val request = if (token != null) {
            original.newBuilder().addHeader("Authorization", "Bearer $token").build()
        } else {
            original
        }
        val response = chain.proceed(request)

        // Token vencido o inválido: el middleware `authenticate` del backend
        // responde 401 con error_code "invalid_token". Otros 401 (p.ej.
        // contraseña actual incorrecta al cambiarla, o credenciales
        // incorrectas en el login) NO cierran la sesión.
        if (token != null && response.code == 401 && isInvalidTokenResponse(response)) {
            sessionManager.onTokenRejected(token)
        }
        return response
    }

    private fun isInvalidTokenResponse(response: Response): Boolean =
        try {
            response.peekBody(MAX_PEEK_BYTES).string().contains("\"invalid_token\"")
        } catch (e: Exception) {
            false
        }

    private companion object {
        const val MAX_PEEK_BYTES = 4096L
    }
}
