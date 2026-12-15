package com.comicreader.app.data.opds

import com.comicreader.app.core.opds.OpdsFeed
import com.comicreader.app.core.opds.OpdsFiles
import com.comicreader.app.core.opds.OpdsParser
import com.comicreader.app.core.opds.OpdsSearch
import com.comicreader.app.data.remote.OpdsServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Error con un texto listo para mostrar. */
class OpdsException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Peticiones a un catálogo OPDS, con autenticación básica si el servidor la tiene. */
@Singleton
class OpdsClient @Inject constructor() {

    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    /**
     * Cabecera Authorization para [url] (miniaturas incluidas). Solo se manda
     * al mismo servidor, nunca a otros hosts a los que enlace el catálogo.
     */
    fun authHeader(server: OpdsServer, url: String): String? {
        if (!server.hasCredentials) return null
        val target = url.toHttpUrlOrNull() ?: return null
        val home = server.url.toHttpUrlOrNull() ?: return null
        if (target.host != home.host || target.port != home.port) return null
        return Credentials.basic(server.username.orEmpty(), server.password.orEmpty(), Charsets.UTF_8)
    }

    fun request(server: OpdsServer, url: String): Request {
        val builder = try {
            Request.Builder().url(url)
        } catch (e: IllegalArgumentException) {
            throw OpdsException("Dirección no válida: $url", e)
        }
        builder.header("User-Agent", USER_AGENT)
        authHeader(server, url)?.let { builder.header("Authorization", it) }
        return builder.build()
    }

    suspend fun feed(server: OpdsServer, url: String): OpdsFeed = withContext(Dispatchers.IO) {
        execute(server, url).use { response ->
            val body = response.body ?: throw OpdsException("El servidor no devolvió nada")
            try {
                OpdsParser.parseFeed(body.byteStream(), response.request.url.toString())
            } catch (e: OpdsParser.NotOpdsException) {
                throw OpdsException("Esa dirección no es un catálogo OPDS", e)
            } catch (e: OpdsException) {
                throw e
            } catch (e: Exception) {
                throw OpdsException("El catálogo no se pudo leer", e)
            }
        }
    }

    /** Plantilla de búsqueda lista para usar (lee el documento OpenSearch si hace falta). */
    suspend fun searchTemplate(server: OpdsServer, search: OpdsSearch): OpdsSearch.Template? = when (search) {
        is OpdsSearch.Template -> search
        is OpdsSearch.Description -> withContext(Dispatchers.IO) {
            runCatching {
                execute(server, search.url).use { r ->
                    r.body?.byteStream()?.let { OpdsParser.parseOpenSearch(it, r.request.url.toString()) }
                }
            }.getOrNull()
        }
    }

    /**
     * Comprueba un servidor nuevo: prueba la dirección escrita y las rutas
     * habituales. Devuelve la dirección que respondió con un catálogo.
     */
    suspend fun probe(server: OpdsServer): Pair<String, OpdsFeed> {
        val candidates = OpdsFiles.candidateUrls(server.url)
        if (candidates.isEmpty()) throw OpdsException("Escribe la dirección del servidor")
        var firstError: OpdsException? = null
        for (url in candidates) {
            try {
                return url to feed(server.copy(url = url), url)
            } catch (e: OpdsException) {
                // Credenciales o conexión: no tiene sentido probar otras rutas
                if (e.message == WRONG_CREDENTIALS || e.cause is UnknownHostException) throw e
                if (firstError == null) firstError = e
            }
        }
        throw firstError ?: OpdsException("No se encontró un catálogo en esa dirección")
    }

    /** Abre una descarga; quien llama cierra la respuesta. */
    suspend fun open(server: OpdsServer, url: String): Response = withContext(Dispatchers.IO) { execute(server, url) }

    private fun execute(server: OpdsServer, url: String): Response {
        val response = try {
            http.newCall(request(server, url)).execute()
        } catch (e: UnknownHostException) {
            throw OpdsException("No se encuentra el servidor. ¿Estás en la misma red?", e)
        } catch (e: IOException) {
            throw OpdsException("No se pudo conectar con el servidor: ${e.message ?: e.javaClass.simpleName}", e)
        }
        if (!response.isSuccessful) {
            val code = response.code
            response.close()
            throw OpdsException(
                when (code) {
                    401, 403 -> if (server.hasCredentials) WRONG_CREDENTIALS else "El servidor pide usuario y contraseña"
                    404 -> "No encontrado (404)"
                    else -> "El servidor respondió con un error ($code)"
                }
            )
        }
        return response
    }

    companion object {
        const val USER_AGENT = "ComicVerse/1.0 (Android; OPDS)"
        const val WRONG_CREDENTIALS = "Usuario o contraseña incorrectos"
    }
}
