package com.comicreader.app.data.sync

import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Error de la API de Drive con su código HTTP (401 = el permiso caducó o se quitó). */
class DriveException(val code: Int, message: String) : IOException(message)

/**
 * Lo mínimo de la API REST de Drive v3 para la carpeta oculta de la app
 * (appDataFolder): solo esta app la ve, no aparece en drive.google.com y no
 * cuenta para nada más. Se usa OkHttp a pelo para no arrastrar el cliente
 * completo de Google APIs.
 */
@Singleton
class DriveAppDataClient @Inject constructor() {

    data class DriveFile(
        @SerializedName("id") val id: String,
        @SerializedName("name") val name: String
    )

    private data class FileList(@SerializedName("files") val files: List<DriveFile>?)

    private val gson = Gson()
    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
    private val json = "application/json; charset=utf-8".toMediaType()

    /** Archivos de la carpeta oculta cuyo nombre empieza por [prefix]. */
    suspend fun list(token: String, prefix: String): List<DriveFile> = withContext(Dispatchers.IO) {
        val url = "$API/files".toHttpUrl().newBuilder()
            .addQueryParameter("spaces", "appDataFolder")
            .addQueryParameter("q", "name contains '$prefix' and trashed = false")
            .addQueryParameter("fields", "files(id,name)")
            .addQueryParameter("pageSize", "100")
            .build()
        val body = execute(Request.Builder().url(url).auth(token).get().build())
        gson.fromJson(body, FileList::class.java).files.orEmpty().filter { it.name.startsWith(prefix) }
    }

    suspend fun download(token: String, fileId: String): String = withContext(Dispatchers.IO) {
        val url = "$API/files/$fileId".toHttpUrl().newBuilder().addQueryParameter("alt", "media").build()
        execute(Request.Builder().url(url).auth(token).get().build())
    }

    /** Crea el archivo en la carpeta oculta y devuelve su id. */
    suspend fun create(token: String, name: String, content: String): String = withContext(Dispatchers.IO) {
        val metadata = gson.toJson(mapOf("name" to name, "parents" to listOf("appDataFolder")))
        val multipart = MultipartBody.Builder()
            .setType("multipart/related".toMediaType())
            .addPart(metadata.toRequestBody(json))
            .addPart(content.toRequestBody(json))
            .build()
        val url = "$UPLOAD/files?uploadType=multipart&fields=id"
        val body = execute(Request.Builder().url(url).auth(token).post(multipart).build())
        gson.fromJson(body, DriveFile::class.java).id
    }

    suspend fun update(token: String, fileId: String, content: String) = withContext(Dispatchers.IO) {
        val url = "$UPLOAD/files/$fileId?uploadType=media&fields=id"
        execute(Request.Builder().url(url).auth(token).patch(content.toRequestBody(json)).build())
        Unit
    }

    private fun Request.Builder.auth(token: String) = header("Authorization", "Bearer $token")

    private fun execute(request: Request): String =
        http.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw DriveException(response.code, "Drive ${response.code}: ${text.take(200)}")
            text
        }

    private companion object {
        const val API = "https://www.googleapis.com/drive/v3"
        const val UPLOAD = "https://www.googleapis.com/upload/drive/v3"
    }
}
