package com.comicreader.app.data.remote

import com.google.gson.JsonElement
import com.google.gson.annotations.SerializedName
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * Open Library (https://openlibrary.org/developers/api). Sin clave; pide 1
 * petición por segundo a las apps que no se identifican con un correo.
 */
interface OpenLibraryApi {

    @GET("search.json")
    suspend fun search(
        @Query("q") q: String? = null,
        @Query("title") title: String? = null,
        @Query("author") author: String? = null,
        @Query("limit") limit: Int = 10,
        @Query("fields") fields: String = FIELDS
    ): Response<OpenLibrarySearch>

    /** Obra: aquí está la sinopsis, que la búsqueda no devuelve. */
    @GET("works/{id}.json")
    suspend fun work(@Path("id") id: String): Response<OpenLibraryWork>

    companion object {
        const val FIELDS = "key,title,subtitle,author_name,first_publish_year,cover_i,isbn,publisher," +
            "number_of_pages_median,subject,language"
    }
}

data class OpenLibrarySearch(
    val numFound: Int? = null,
    val docs: List<OpenLibraryDoc>? = null
)

data class OpenLibraryDoc(
    /** "/works/OL45804W" */
    val key: String? = null,
    val title: String? = null,
    val subtitle: String? = null,
    @SerializedName("author_name") val authorName: List<String>? = null,
    @SerializedName("first_publish_year") val firstPublishYear: Int? = null,
    @SerializedName("cover_i") val coverId: Long? = null,
    val isbn: List<String>? = null,
    val publisher: List<String>? = null,
    @SerializedName("number_of_pages_median") val pages: Int? = null,
    val subject: List<String>? = null,
    val language: List<String>? = null
)

data class OpenLibraryWork(
    /** Texto o un objeto {"type": ..., "value": ...}, según la obra. */
    val description: JsonElement? = null,
    val subjects: List<String>? = null
)

/**
 * Google Books (https://developers.google.com/books). Funciona sin clave con
 * una cuota por IP; con una clave gratuita de Google Cloud la cuota es propia.
 * La clave va en la cabecera X-goog-api-key (la añade el interceptor).
 */
interface GoogleBooksApi {

    @GET("volumes")
    suspend fun search(
        @Query("q") q: String,
        @Query("maxResults") maxResults: Int = 10,
        @Query("printType") printType: String = "books"
    ): Response<GoogleVolumes>

    @GET("volumes/{id}")
    suspend fun volume(@Path("id") id: String): Response<GoogleVolume>
}

data class GoogleVolumes(val totalItems: Int? = null, val items: List<GoogleVolume>? = null)

data class GoogleVolume(val id: String? = null, val volumeInfo: GoogleVolumeInfo? = null)

data class GoogleVolumeInfo(
    val title: String? = null,
    val subtitle: String? = null,
    val authors: List<String>? = null,
    val publisher: String? = null,
    val publishedDate: String? = null,
    val description: String? = null,
    val pageCount: Int? = null,
    val categories: List<String>? = null,
    val imageLinks: GoogleImageLinks? = null,
    val language: String? = null,
    val industryIdentifiers: List<GoogleIdentifier>? = null,
    val infoLink: String? = null,
    val canonicalVolumeLink: String? = null
)

data class GoogleImageLinks(val smallThumbnail: String? = null, val thumbnail: String? = null)

data class GoogleIdentifier(val type: String? = null, val identifier: String? = null)
