package com.comicreader.app.core.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.random.Random

class RelocationMatcherTest {

    @get:Rule val tmp = TemporaryFolder()

    private fun lost(id: Long, name: String, size: Long, print: String? = null, folder: String? = null) =
        RelocationMatcher.Lost(id, name, size, print, folder)

    private fun found(path: String, size: Long) = RelocationMatcher.Found(
        path, path.substringAfterLast('/'), size,
        path.substringBeforeLast('/', "").takeIf { it.isNotEmpty() }?.substringAfterLast('/')
    )

    /** Huellas simuladas: ruta → huella. */
    private fun prints(vararg pairs: Pair<String, String>): (RelocationMatcher.Found) -> String? {
        val map = pairs.toMap()
        return { map[it.path] }
    }

    @Test fun `encuentra un archivo renombrado por su huella`() {
        val r = RelocationMatcher.match(
            listOf(lost(1, "saga 01.cbz", 500, "500:abc")),
            sequenceOf(found("/sd/Comics/Saga - Vol 1.cbz", 500), found("/sd/otro.cbz", 500)),
            prints("/sd/Comics/Saga - Vol 1.cbz" to "500:abc", "/sd/otro.cbz" to "500:zzz")
        )
        assertEquals("/sd/Comics/Saga - Vol 1.cbz", r[1]?.path)
    }

    @Test fun `mismo nombre y tamaño pero otra huella no es el original`() {
        val r = RelocationMatcher.match(
            listOf(lost(1, "01.cbz", 500, "500:abc")),
            sequenceOf(found("/x/Otra serie/01.cbz", 500)),
            prints("/x/Otra serie/01.cbz" to "500:def")
        )
        assertNull(r[1])
    }

    @Test fun `sin huella guardada empareja por nombre y tamaño`() {
        val r = RelocationMatcher.match(
            listOf(lost(1, "Batman 001.CBR", 900)),
            sequenceOf(found("/x/Batman 001.cbr", 899), found("/y/Batman 001.cbr", 900)),
            prints()
        )
        assertEquals("/y/Batman 001.cbr", r[1]?.path)
    }

    @Test fun `prefiere el que conserva nombre y carpeta`() {
        val r = RelocationMatcher.match(
            listOf(lost(1, "01.cbz", 500, "p", folder = "Watchmen")),
            sequenceOf(
                found("/a/copia.cbz", 500),
                found("/b/Otra/01.cbz", 500),
                found("/c/Watchmen/01.cbz", 500)
            ),
            prints("/a/copia.cbz" to "p", "/b/Otra/01.cbz" to "p", "/c/Watchmen/01.cbz" to "p")
        )
        assertEquals("/c/Watchmen/01.cbz", r[1]?.path)
    }

    @Test fun `un archivo no se asigna a dos títulos`() {
        val r = RelocationMatcher.match(
            listOf(lost(1, "a.cbz", 10, "p"), lost(2, "a.cbz", 10, "p")),
            sequenceOf(found("/x/a.cbz", 10)),
            prints("/x/a.cbz" to "p")
        )
        assertEquals(1, r.size)
    }

    @Test fun `solo calcula huellas de archivos con un tamaño buscado`() {
        val asked = mutableListOf<String>()
        RelocationMatcher.match(
            listOf(lost(1, "a.cbz", 10, "p"), lost(2, "b.cbz", 10, "q")),
            sequenceOf(found("/x/grande.cbz", 99), found("/x/c.cbz", 10)),
            { asked += it.path; "otra" }
        )
        assertEquals(listOf("/x/c.cbz"), asked)
    }

    @Test fun `la huella es la misma tras mover y distinta si cambia el contenido`() {
        val bytes = Random(7).nextBytes(300_000)
        val a = File(tmp.newFolder("uno"), "a.cbz").apply { writeBytes(bytes) }
        val moved = File(tmp.newFolder("dos"), "renombrado.cbz").apply { writeBytes(bytes) }
        val changed = File(tmp.root, "c.cbz").apply { writeBytes(bytes.copyOf().also { it[it.size - 1]++ }) }
        val small = File(tmp.root, "s.cbz").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        assertEquals(FileFingerprint.of(a), FileFingerprint.of(moved))
        assertNotEquals(FileFingerprint.of(a), FileFingerprint.of(changed))
        assertTrue(FileFingerprint.of(small)!!.startsWith("3:"))
        assertNull(FileFingerprint.of(File(tmp.root, "no-existe.cbz")))
    }
}
