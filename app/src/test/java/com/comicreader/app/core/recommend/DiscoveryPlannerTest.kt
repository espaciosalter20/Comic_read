package com.comicreader.app.core.recommend

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscoveryPlannerTest {

    @Test fun `numeros que faltan, huecos primero`() {
        val issues = listOf("1", "2", "3", "4", "5", "6", "7", "10", "8", "9")
        val missing = DiscoveryPlanner.missingIssues(issues, { it }, owned = setOf("001", "002", "004", "5"))
        assertEquals(listOf("3", "6", "7", "8"), missing)
    }

    @Test fun `sin numeros propios no propone nada`() {
        assertEquals(emptyList<String>(), DiscoveryPlanner.missingIssues(listOf("1", "2"), { it }, owned = emptySet()))
    }

    @Test fun `el autor que mas se repite va primero`() {
        val top = DiscoveryPlanner.topCreators(
            listOf(listOf("Tom King"), listOf("Brian K. Vaughan"), listOf("Brian K. Vaughan", "Fiona Staples"))
        )
        assertEquals(listOf("Brian K. Vaughan", "Tom King"), top)
    }

    @Test fun `reconoce series propias sin año ni volumen`() {
        val owned = setOf(DiscoveryPlanner.seriesKey("Saga"), DiscoveryPlanner.seriesKey("The Walking Dead"))
        assertTrue(DiscoveryPlanner.isOwned("Saga (2012)", owned))
        assertTrue(DiscoveryPlanner.isOwned("Walking Dead Vol. 2", owned))
        assertFalse(DiscoveryPlanner.isOwned("Paper Girls (2015)", owned))
    }
}
