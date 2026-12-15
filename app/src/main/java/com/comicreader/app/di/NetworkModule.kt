package com.comicreader.app.di

import com.comicreader.app.core.metadata.RateLimiter
import com.comicreader.app.data.remote.AniListApi
import com.comicreader.app.data.remote.CredentialStore
import com.comicreader.app.data.remote.GcdApi
import com.comicreader.app.data.remote.GoogleBooksApi
import com.comicreader.app.data.remote.OpenLibraryApi
import com.comicreader.app.data.remote.MetronApi
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.runBlocking
import okhttp3.Credentials
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Named
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    private const val USER_AGENT = "ComicVerse/1.0 (Android; uso personal)"

    @Provides @Singleton @Named("metron")
    fun provideMetronLimiter(): RateLimiter = RateLimiter.metron()

    @Provides @Singleton @Named("anilist")
    fun provideAniListLimiter(): RateLimiter = RateLimiter.aniList()

    @Provides @Singleton
    fun provideMetronApi(
        credentials: CredentialStore,
        @Named("metron") limiter: RateLimiter
    ): MetronApi {
        val auth = Interceptor { chain ->
            val creds = credentials.metron.value
            val request = chain.request().newBuilder()
                .header("User-Agent", USER_AGENT)
                .apply { if (creds != null) header("Authorization", Credentials.basic(creds.username, creds.password)) }
                .build()
            chain.proceed(request)
        }
        return Retrofit.Builder()
            .baseUrl("https://metron.cloud/api/")
            .client(client(auth, limiter))
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(MetronApi::class.java)
    }

    @Provides @Singleton @Named("gcd")
    fun provideGcdLimiter(): RateLimiter = RateLimiter.gcd()

    @Provides @Singleton
    fun provideGcdApi(@Named("gcd") limiter: RateLimiter): GcdApi {
        val headers = Interceptor { chain ->
            chain.proceed(
                chain.request().newBuilder()
                    .header("User-Agent", USER_AGENT)
                    .header("Accept", "application/json")
                    .build()
            )
        }
        return Retrofit.Builder()
            .baseUrl("https://www.comics.org/api/")
            .client(client(headers, limiter))
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(GcdApi::class.java)
    }

    @Provides @Singleton @Named("openlibrary")
    fun provideOpenLibraryLimiter(): RateLimiter = RateLimiter.openLibrary()

    @Provides @Singleton @Named("googlebooks")
    fun provideGoogleBooksLimiter(): RateLimiter = RateLimiter.googleBooks()

    @Provides @Singleton
    fun provideOpenLibraryApi(@Named("openlibrary") limiter: RateLimiter): OpenLibraryApi {
        val headers = Interceptor { chain ->
            chain.proceed(chain.request().newBuilder().header("User-Agent", USER_AGENT).build())
        }
        return Retrofit.Builder()
            .baseUrl("https://openlibrary.org/")
            .client(client(headers, limiter))
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(OpenLibraryApi::class.java)
    }

    @Provides @Singleton
    fun provideGoogleBooksApi(
        credentials: CredentialStore,
        @Named("googlebooks") limiter: RateLimiter
    ): GoogleBooksApi {
        val headers = Interceptor { chain ->
            val key = credentials.googleBooksKey.value
            chain.proceed(
                chain.request().newBuilder()
                    .header("User-Agent", USER_AGENT)
                    .apply { if (key != null) header("X-goog-api-key", key) }
                    .build()
            )
        }
        return Retrofit.Builder()
            .baseUrl("https://www.googleapis.com/books/v1/")
            .client(client(headers, limiter))
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(GoogleBooksApi::class.java)
    }

    @Provides @Singleton
    fun provideAniListApi(@Named("anilist") limiter: RateLimiter): AniListApi {
        val headers = Interceptor { chain ->
            chain.proceed(
                chain.request().newBuilder()
                    .header("User-Agent", USER_AGENT)
                    .header("Accept", "application/json")
                    .build()
            )
        }
        return Retrofit.Builder()
            .baseUrl("https://graphql.anilist.co/")
            .client(client(headers, limiter))
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(AniListApi::class.java)
    }

    /**
     * Cliente con límite de peticiones: cada llamada espera turno, y un 429
     * pausa al servicio el tiempo que diga Retry-After (o un minuto); si la
     * espera es corta se reintenta una vez.
     */
    private fun client(headers: Interceptor, limiter: RateLimiter): OkHttpClient {
        val rateLimit = Interceptor { chain ->
            runBlocking { limiter.acquire() }
            var response: Response = chain.proceed(chain.request())
            if (response.code == 429) {
                // Sin Retry-After suele ser una cuota diaria agotada: no tiene sentido esperar aquí
                val retryAfter = response.header("Retry-After")?.toLongOrNull()
                limiter.pauseFor((retryAfter ?: 60L) * 1000)
                if (retryAfter != null && retryAfter <= 90) {
                    response.close()
                    runBlocking { limiter.acquire() }
                    response = chain.proceed(chain.request())
                }
            }
            response
        }
        return OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .addInterceptor(headers)
            .addInterceptor(rateLimit)
            .build()
    }
}
