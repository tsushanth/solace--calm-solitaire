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
    fun `SplitMix64 matches the reference output for seed 0`() {
        // Published SplitMix64 vectors; if these change, every Daily Deal changes.
        val rng = SplitMix64(0L)
        assertEquals(0xE220A8397B1DCDAFuL, rng.nextULong())
        assertEquals(0x6E789E6AA1B965F4uL, rng.nextULong())
        assertEquals(0x06C45D188009454FuL, rng.nextULong())
    }

    @Test
    fun `stableShuffled maps generator output to swaps in a fixed way`() {
        val items = listOf(0, 1, 2, 3)
        // Always 0: every element swaps with the head, rotating the list left.
        assertEquals(listOf(1, 2, 3, 0), items.stableShuffled { 0uL })
        // 5 -> j = 5%4, 5%3, 5%2 = 1, 2, 1.
        assertEquals(listOf(0, 3, 2, 1), items.stableShuffled { 5uL })
        // Max value is unsigned: j = 3, 0, 1.
        assertEquals(listOf(2, 1, 0, 3), items.stableShuffled { ULong.MAX_VALUE })
    }

    @Test
    fun `newSeededGame with the same seed deals the same layout`() {
        val a = SolitaireEngine.newSeededGame(drawCount = 3, seed = 20_000L)
        val b = SolitaireEngine.newSeededGame(drawCount = 1, seed = 20_000L)
        val c = SolitaireEngine.newSeededGame(drawCount = 3, seed = 20_001L)
        assertEquals(a.layout(), b.layout())
        assertFalse(a.layout() == c.layout())
        assertEquals(52, (a.tableau.flatten() + a.stock).map { it.suit to it.rank }.toSet().size)
    }

    @Test
    fun `newGame without a seed is still random`() {
        // 52! orderings: several unseeded deals coinciding means the shuffle is not random.
        val deals = List(5) { SolitaireEngine.newGame(drawCount = 3).layout() }
        assertEquals(5, deals.toSet().size)
    }
}
