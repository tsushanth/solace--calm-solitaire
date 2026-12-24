package com.factory.solacecalmsolitaire.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import kotlin.random.Random

class SolitaireEngineNewGameTest {

    private fun GameState.layout() = tableau to stock

    @Test
    fun `newGame with the same seed deals the same tableau and stock`() {
        val a = SolitaireEngine.newGame(drawCount = 3, random = Random(42L))
        val b = SolitaireEngine.newGame(drawCount = 3, random = Random(42L))
        assertEquals(a.layout(), b.layout())
    }

    @Test
    fun `newGame with different seeds deals different layouts`() {
        val a = SolitaireEngine.newGame(drawCount = 3, random = Random(1L))
        val b = SolitaireEngine.newGame(drawCount = 3, random = Random(2L))
        assertFalse(a.layout() == b.layout())
    }

    @Test
    fun `newGame without a seed is still random`() {
        // 52! orderings: several unseeded deals coinciding means the shuffle is not random.
        val deals = List(5) { SolitaireEngine.newGame(drawCount = 3).layout() }
        assertEquals(5, deals.toSet().size)
    }
}
