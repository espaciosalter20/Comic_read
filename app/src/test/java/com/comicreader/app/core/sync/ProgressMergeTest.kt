package com.comicreader.app.core.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgressMergeTest {

    private fun entry(fp: String, page: Int, ts: Long, epub: String? = null) =
        SyncEntry(fp, "T-$fp", page, 0, 24, epub, ts)

    private fun device(id: String, vararg entries: SyncEntry) =
        DeviceProgress(deviceId = id, deviceName = id, savedAt = 1, entries = entries.toList())

    @Test
    fun keepsNewestReadingOfEachTitle() {
        val phone = device("phone", entry("a", 5, 100), entry("b", 9, 300))
        val tablet = device("tablet", entry("a", 12, 200), entry("b", 2, 250))
        val newest = ProgressMerge.newestByFingerprint(listOf(phone, tablet))
        assertEquals(12, newest["a"]!!.page)
        assertEquals(9, newest["b"]!!.page)
    }

    @Test
    fun onlyUpdatesTitlesReadLaterElsewhere() {
        val remote = mapOf("a" to entry("a", 12, 200), "b" to entry("b", 2, 250))
        val local = listOf(
            LocalProgress(1, "a", 100),   // leído antes aquí: se actualiza
            LocalProgress(2, "b", 300),   // leído después aquí: se queda
            LocalProgress(3, "c", 50),    // no está en la nube
            LocalProgress(4, "a", 0)      // otra copia del mismo archivo
        )
        val updates = ProgressMerge.updatesFor(local, remote)
        assertEquals(listOf(1L, 4L), updates.map { it.comicId })
        assertTrue(updates.all { it.entry.page == 12 })
    }

    @Test
    fun sameTimestampDoesNotUpdate() {
        val updates = ProgressMerge.updatesFor(listOf(LocalProgress(1, "a", 200)), mapOf("a" to entry("a", 3, 200)))
        assertTrue(updates.isEmpty())
    }

    @Test
    fun roundTripsThroughJson() {
        val original = device("phone", entry("123:abc", 7, 999, epub = """{"href":"c1.xhtml"}"""))
        val decoded = ProgressMerge.decode(ProgressMerge.encode(original))
        assertEquals(original, decoded)
    }

    @Test
    fun rejectsBrokenOrFutureFiles() {
        assertNull(ProgressMerge.decode("no es json"))
        assertNull(ProgressMerge.decode("""{"v":99,"device":"x","name":"x","saved":1,"entries":[]}"""))
        assertNull(ProgressMerge.decode("""{"v":1,"device":"x"}"""))
        val partial = ProgressMerge.decode("""{"v":1,"device":"x","name":"x","saved":1,"entries":[{"page":3,"ts":5}]}""")
        assertTrue(partial!!.entries.isEmpty())
    }
}
