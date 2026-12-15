package com.comicreader.app.data.remote

import com.google.gson.annotations.SerializedName
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Path

/**
 * API de lectura de Grand Comics Database (https://www.comics.org/api/).
 * Cataloga ediciones de todo el mundo, también las españolas y
 * latinoamericanas (Novedades, Televisa, Vid, Panini, Planeta, ECC…). Admite
 * acceso anónimo con un límite por hora. Datos con licencia CC BY-SA 4.0: la
 * ficha enlaza a comics.org.
 *
 * Las búsquedas por nombre buscan «contiene», sin distinguir mayúsculas ni
 * acentos.
 */
interface GcdApi {

    @GET("series/name/{name}/issue/{number}/")
    suspend fun issuesByName(
        @Path("name") name: String,
        @Path("number") number: String
    ): Response<GcdPage<GcdIssueSummary>>

    @GET("series/name/{name}/issue/{number}/year/{year}/")
    suspend fun issuesByNameAndYear(
        @Path("name") name: String,
        @Path("number") number: String,
        @Path("year") year: Int
    ): Response<GcdPage<GcdIssueSummary>>

    @GET("series/name/{name}/")
    suspend fun seriesByName(@Path("name") name: String): Response<GcdPage<GcdSeries>>

    @GET("series/{id}/")
    suspend fun series(@Path("id") id: Long): Response<GcdSeries>

    @GET("issue/{id}/")
    suspend fun issue(@Path("id") id: Long): Response<GcdIssue>

    @GET("publisher/{id}/")
    suspend fun publisher(@Path("id") id: Long): Response<GcdPublisher>
}

data class GcdPage<T>(
    val count: Int? = null,
    val next: String? = null,
    val results: List<T>? = null
)

data class GcdIssueSummary(
    @SerializedName("api_url") val apiUrl: String? = null,
    /** «El Hombre Araña (1980 series)». */
    @SerializedName("series_name") val seriesName: String? = null,
    val descriptor: String? = null,
    @SerializedName("publication_date") val publicationDate: String? = null,
    @SerializedName("variant_of") val variantOf: String? = null,
    val series: String? = null
)

data class GcdSeries(
    @SerializedName("api_url") val apiUrl: String? = null,
    val name: String? = null,
    val country: String? = null,
    val language: String? = null,
    @SerializedName("active_issues") val activeIssues: List<String>? = null,
    @SerializedName("issue_descriptors") val issueDescriptors: List<String>? = null,
    @SerializedName("year_began") val yearBegan: Int? = null,
    @SerializedName("year_ended") val yearEnded: Int? = null,
    val publisher: String? = null
)

data class GcdIssue(
    @SerializedName("api_url") val apiUrl: String? = null,
    @SerializedName("series_name") val seriesName: String? = null,
    val descriptor: String? = null,
    val number: String? = null,
    val title: String? = null,
    @SerializedName("publication_date") val publicationDate: String? = null,
    @SerializedName("key_date") val keyDate: String? = null,
    @SerializedName("page_count") val pageCount: String? = null,
    val isbn: String? = null,
    val notes: String? = null,
    val series: String? = null,
    val cover: String? = null,
    @SerializedName("story_set") val stories: List<GcdStory>? = null
)

data class GcdStory(
    val type: String? = null,
    val title: String? = null,
    val feature: String? = null,
    val script: String? = null,
    val pencils: String? = null,
    val inks: String? = null,
    val genre: String? = null,
    val synopsis: String? = null
)

data class GcdPublisher(val name: String? = null, val country: String? = null)
