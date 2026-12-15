package com.comicreader.app.data.remote

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST

/**
 * API GraphQL de AniList (https://docs.anilist.co). Las consultas públicas no
 * necesitan clave. Límite: 90 peticiones/minuto (30 mientras esté degradada).
 * Su catálogo "MANGA" incluye manhwa y webtoons.
 */
interface AniListApi {
    @POST("/")
    suspend fun query(@Body body: GraphQlRequest): Response<GraphQlResponse<AniListPageData>>
}

data class GraphQlRequest(val query: String, val variables: Map<String, Any?>)

data class GraphQlResponse<T>(val data: T? = null, val errors: List<GraphQlError>? = null)
data class GraphQlError(val message: String? = null, val status: Int? = null)

data class AniListPageData(val Page: AniListPage? = null, val Media: AniListMedia? = null)
data class AniListPage(val media: List<AniListMedia>? = null)

data class AniListMedia(
    val id: Long,
    val title: AniListTitle? = null,
    val startDate: AniListDate? = null,
    val format: String? = null,
    val volumes: Int? = null,
    val chapters: Int? = null,
    val countryOfOrigin: String? = null,
    val description: String? = null,
    val genres: List<String>? = null,
    val coverImage: AniListCover? = null,
    val siteUrl: String? = null,
    val synonyms: List<String>? = null,
    val staff: AniListStaffConnection? = null,
    val recommendations: AniListRecommendations? = null,
    val isAdult: Boolean? = null
)

data class AniListTitle(val romaji: String? = null, val english: String? = null, val native: String? = null)
data class AniListDate(val year: Int? = null)
data class AniListCover(val large: String? = null, val medium: String? = null)
data class AniListStaffConnection(val edges: List<AniListStaffEdge>? = null)
data class AniListStaffEdge(val role: String? = null, val node: AniListStaff? = null)
data class AniListStaff(val name: AniListName? = null)
data class AniListName(val full: String? = null)
data class AniListRecommendations(val nodes: List<AniListRecommendation>? = null)
data class AniListRecommendation(val rating: Int? = null, val mediaRecommendation: AniListMedia? = null)

object AniListQueries {
    private const val MEDIA_FIELDS = """
        id
        title { romaji english native }
        startDate { year }
        format volumes chapters countryOfOrigin siteUrl synonyms genres
        coverImage { large medium }
    """

    val SEARCH = """
        query (${'$'}search: String) {
          Page(perPage: 10) {
            media(search: ${'$'}search, type: MANGA, sort: SEARCH_MATCH) { $MEDIA_FIELDS }
          }
        }
    """

    val DETAIL = """
        query (${'$'}id: Int) {
          Media(id: ${'$'}id, type: MANGA) {
            $MEDIA_FIELDS
            description(asHtml: false)
            staff(perPage: 6, sort: RELEVANCE) { edges { role node { name { full } } } }
          }
        }
    """

    /** Lo que los usuarios de AniList recomiendan a quien leyó [id]. */
    val RECOMMENDATIONS = """
        query (${'$'}id: Int) {
          Media(id: ${'$'}id, type: MANGA) {
            id
            recommendations(perPage: 12, sort: RATING_DESC) {
              nodes { rating mediaRecommendation { $MEDIA_FIELDS isAdult } }
            }
          }
        }
    """
}
