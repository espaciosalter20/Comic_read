package com.comicreader.app.core.metadata

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Limita las peticiones a un servicio: como mucho [maxRequests] en cada
 * ventana de [windowMillis], y respeta una pausa forzada (Retry-After de un 429).
 *
 * Kotlin puro; el reloj y la espera se inyectan para poder probarlo.
 */
class RateLimiter(
    private val maxRequests: Int,
    private val windowMillis: Long,
    private val now: () -> Long = System::currentTimeMillis,
    private val sleep: suspend (Long) -> Unit = { delay(it) }
) {
    private val mutex = Mutex()
    private val recent = ArrayDeque<Long>()
    @Volatile private var blockedUntil = 0L

    /** Espera hasta que se pueda hacer una petición y la registra. */
    suspend fun acquire() = mutex.withLock {
        while (true) {
            val t = now()
            if (t < blockedUntil) {
                sleep(blockedUntil - t)
                continue
            }
            while (recent.isNotEmpty() && t - recent.first() >= windowMillis) recent.removeFirst()
            if (recent.size < maxRequests) {
                recent.addLast(t)
                return@withLock
            }
            sleep(windowMillis - (t - recent.first()))
        }
    }

    /** El servidor pidió esperar (429): nadie pide nada hasta entonces. */
    fun pauseFor(millis: Long) {
        blockedUntil = maxOf(blockedUntil, now() + millis)
    }

    companion object {
        /** Metron: 20 peticiones por minuto (y 5.000 al día) por usuario. */
        fun metron() = RateLimiter(maxRequests = 18, windowMillis = 60_000)

        /** Grand Comics Database: el acceso anónimo tiene un límite por hora sin publicar; vamos despacio. */
        fun gcd() = RateLimiter(maxRequests = 10, windowMillis = 60_000)

        /** AniList: 90 por minuto en condiciones normales, 30 mientras la API está degradada. */
        fun aniList() = RateLimiter(maxRequests = 25, windowMillis = 60_000)

        /** Open Library: 1 por segundo para apps que no envían un correo de contacto. */
        fun openLibrary() = RateLimiter(maxRequests = 1, windowMillis = 1_100)

        /** Google Books: sin límite por segundo publicado; se va con calma igualmente. */
        fun googleBooks() = RateLimiter(maxRequests = 1, windowMillis = 1_000)
    }
}
