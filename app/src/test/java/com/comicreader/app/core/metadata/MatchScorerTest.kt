package com.comicreader.app.core.metadata

import org.junit.Assert.assertTrue
import org.junit.Test

class MatchScorerTest {

    private val saga12 = ParsedName("Saga", "12", year = 2013)

    @Test fun `titulo y numero exactos se aceptan`() {
        assertTrue(MatchScorer.score(saga12, listOf("Saga"), "12", 2013) >= MatchScorer.AUTO_ACCEPT)
    }

    @Test fun `numero distinto no se acepta solo`() {
        assertTrue(MatchScorer.score(saga12, listOf("Saga"), "13", 2013) < MatchScorer.AUTO_ACCEPT)
    }

    @Test fun `ignora articulos, acentos y signos`() {
        assertTrue(MatchScorer.similarity("Amazing Spider-Man", "The Amazing Spider-Man") == 1.0)
        assertTrue(MatchScorer.similarity("Pokémon Adventures", "Pokemon Adventures") == 1.0)
    }

    @Test fun `titulos distintos puntuan bajo`() {
        assertTrue(MatchScorer.similarity("Saga", "Batman") < 0.2)
    }

    @Test fun `cualquier titulo alternativo cuenta`() {
        val berserk = ParsedName("Shingeki no Kyojin")
        assertTrue(MatchScorer.score(berserk, listOf("Attack on Titan", "Shingeki no Kyojin")) >= MatchScorer.AUTO_ACCEPT)
    }

    @Test fun `numeros con ceros a la izquierda son iguales`() {
        assertTrue(MatchScorer.sameNumber("001", "1"))
    }
}
