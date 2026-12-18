package com.gmp.offline.data.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import com.gmp.offline.BuildConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Versión publicada en el VPS (GET /app/version). */
data class AppRelease(
    val versionCode: Int,
    val versionName: String,
    val notes: String,
    /** true si esta instalación no puede seguir usándose sin actualizar. */
    val mandatory: Boolean,
    val apkUrl: String,
    val sizeBytes: Long,
)

/**
 * Actualización de la app sin Play Store: el backend publica la última APK
 * (gmp-offline-api/src/controllers/appVersionController.js) y la app la baja
 * y se la pasa al instalador de Android. Solo funciona si la APK nueva está
 * firmada con la misma clave que la instalada.
 */
@Singleton
class AppUpdateRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    baseClient: OkHttpClient,
) {
    // Sin interceptores: no hace falta token, y el log BODY de debug
    // guardaría la APK entera en memoria.
    private val client: OkHttpClient = baseClient.newBuilder()
        .apply { interceptors().clear() }
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private val updatesDir get() = File(context.cacheDir, "app_updates")

    /** Devuelve la versión publicada si es más nueva que la instalada; null si no hay o falla la red. */
    suspend fun checkForUpdate(): AppRelease? = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder().url(BuildConfig.API_BASE_URL + "app/version").build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                val json = JSONObject(response.body?.string() ?: return@withContext null)
                val code = json.optInt("version_code", 0)
                if (code <= BuildConfig.VERSION_CODE) {
                    cleanDownloads()
                    return@withContext null
                }
                val minCode = json.optInt("min_version_code", 0)
                val path = json.optString("apk_url", "app/download").trimStart('/')
                AppRelease(
                    versionCode = code,
                    versionName = json.optString("version_name", code.toString()),
                    notes = json.optString("notes", ""),
                    mandatory = json.optBoolean("mandatory", false) || BuildConfig.VERSION_CODE < minCode,
                    apkUrl = if (path.startsWith("http")) path else BuildConfig.API_BASE_URL + path,
                    sizeBytes = json.optLong("size_bytes", -1L),
                )
            }
        } catch (e: Exception) {
            null
        }
    }

    /** Baja la APK a la caché. [onProgress] recibe 0..1, o -1 si no se conoce el tamaño. */
    suspend fun download(release: AppRelease, onProgress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val dir = updatesDir.apply { mkdirs() }
        val target = File(dir, "gmp-${release.versionCode}.apk")
        if (release.sizeBytes > 0 && target.length() == release.sizeBytes) {
            onProgress(1f)
            return@withContext target
        }
        dir.listFiles()?.forEach { it.delete() }
        val partial = File(dir, target.name + ".part")
        val request = Request.Builder().url(release.apkUrl).build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            val body = response.body ?: throw IOException("Respuesta vacía")
            val total = body.contentLength().takeIf { it > 0 } ?: release.sizeBytes
            body.byteStream().use { input ->
                partial.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var copied = 0L
                    var lastReported = -1
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        copied += read
                        if (total > 0) {
                            val percent = (copied * 100 / total).toInt()
                            if (percent != lastReported) {
                                lastReported = percent
                                onProgress(percent / 100f)
                            }
                        } else {
                            onProgress(-1f)
                        }
                    }
                }
            }
            if (release.sizeBytes > 0 && partial.length() != release.sizeBytes) {
                partial.delete()
                throw IOException("Descarga incompleta")
            }
        }
        if (!partial.renameTo(target)) throw IOException("No se pudo guardar la APK")
        target
    }

    /** Android 8+: hace falta que el usuario permita "instalar apps desconocidas" desde esta app. */
    fun canInstallPackages(): Boolean = context.packageManager.canRequestPackageInstalls()

    fun unknownSourcesSettingsIntent(): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun installIntent(apk: File): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
        return Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    private fun cleanDownloads() {
        updatesDir.listFiles()?.forEach { it.delete() }
    }
}
