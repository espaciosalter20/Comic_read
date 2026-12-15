package com.comicreader.app.data.remote

import com.google.gson.annotations.SerializedName
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * API REST de Metron (https://metron.cloud/docs/). Autenticación básica con la
 * cuenta del usuario; el interceptor la añade. Límite: 20 peticiones/minuto y
 * 5.000/día por usuario.
 */
interface MetronApi {

    @GET("issue/")
    suspend fun searchIssues(
        @Query("series_name") seriesName: String? = null,
        @Query("series_id") seriesId: Long? = null,
        @Query("number") number: String? = null,
        @Query("cover_year") coverYear: Int? = null
    ): Response<MetronPage<MetronIssueSummary>>

    @GET("issue/{id}/")
    suspend fun issue(@Path("id") id: Long): Response<MetronIssue>

    /** Creadores por nombre (para las recomendaciones «Más de…»). */
    @GET("creator/")
    suspend fun searchCreators(@Query("name") name: String): Response<MetronPage<MetronNamed>>

    /** Series en las que ha trabajado un creador. */
    @GET("series/")
    suspend fun seriesByCreator(@Query("creator_id") creatorId: Long): Response<MetronPage<MetronSeriesSummary>>

    /** Petición mínima para comprobar las credenciales. */
    @GET("publisher/")
    suspend fun ping(@Query("page") page: Int = 1): Response<MetronPage<MetronNamed>>
}

data class MetronPage<T>(
    val count: Int? = null,
    val next: String? = null,
    val results: List<T>? = null
)

data class MetronNamed(val id: Long? = null, val name: String? = null)

data class MetronSeriesRef(
    val id: Long? = null,
    val name: String? = null,
    val volume: Int? = null,
    @SerializedName("year_began") val yearBegan: Int? = null,
    val genres: List<MetronNamed>? = null
)

data class MetronIssueSummary(
    val id: Long,
    val series: MetronSeriesRef? = null,
    val number: String? = null,
    @SerializedName("issue") val issueName: String? = null,
    @SerializedName("cover_date") val coverDate: String? = null,
    val image: String? = null
)

data class MetronSeriesSummary(
    val id: Long,
    /** Nombre con el volumen y el año, p. ej. «Saga (2012)». */
    val series: String? = null,
    @SerializedName("year_began") val yearBegan: Int? = null,
    @SerializedName("issue_count") val issueCount: Int? = null,
    val publisher: MetronNamed? = null
)

data class MetronCredit(
    /** Id del creador. */
    val id: Long? = null,
    val creator: String? = null,
    val role: List<MetronNamed>? = null
)

data class MetronIssue(
    val id: Long,
    val publisher: MetronNamed? = null,
    val series: MetronSeriesRef? = null,
    val number: String? = null,
    @SerializedName("name") val storyTitles: List<String>? = null,
    @SerializedName("cover_date") val coverDate: String? = null,
    @SerializedName("page") val pageCount: Int? = null,
    val desc: String? = null,
    val image: String? = null,
    val credits: List<MetronCredit>? = null,
    @SerializedName("resource_url") val resourceUrl: String? = null
)
