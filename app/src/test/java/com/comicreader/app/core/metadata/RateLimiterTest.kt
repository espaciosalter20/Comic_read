package com.comicreader.app.core.metadata

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class RateLimiterTest {

    private var clock = 0L
    private val waits = mutableListOf<Long>()
    private fun limiter(max: Int) = RateLimiter(max, 60_000, now = { clock }, sleep = { waits += it; clock += it })

    @Test fun `deja pasar hasta el maximo sin esperar`() = runBlocking {
        val l = limiter(3)
        repeat(3) { l.acquire() }
        assertEquals(emptyList<Long>(), waits)
    }

    @Test fun `la siguiente espera a que se abra la ventana`() = runBlocking {
        val l = limiter(2)
        l.acquire()
        clock = 10_000
        l.acquire()
        clock = 20_000
        l.acquire()
        assertEquals(listOf(40_000L), waits)
        assertEquals(60_000L, clock)
    }

    @Test fun `respeta la pausa de un 429`() = runBlocking {
        val l = limiter(10)
        l.pauseFor(30_000)
        l.acquire()
        assertEquals(listOf(30_000L), waits)
    }
}
