package com.factory.solacecalmsolitaire.engine

import com.factory.solacecalmsolitaire.model.Card
import com.factory.solacecalmsolitaire.model.PileId
import com.factory.solacecalmsolitaire.model.Rank
import com.factory.solacecalmsolitaire.model.Suit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SolitaireEngineTapMoveTest {

    private var nextId = 0
    private fun up(rank: Rank, suit: Suit) = Card(nextId++, suit, rank, isFaceUp = true)
    private fun down(rank: Rank, suit: Suit) = Card(nextId++, suit, rank, isFaceUp = false)

    private fun tableau(vararg piles: List<Card>): List<List<Card>> =
        List(7) { piles.getOrElse(it) { emptyList() } }

    @Test
    fun `tapped waste card lands on the only legal tableau pile`() {
        val sixHearts = up(Rank.SIX, Suit.HEARTS)
        val state = GameState(
            waste = listOf(sixHearts),
            tableau = tableau(
                listOf(up(Rank.NINE, Suit.CLUBS)),
                listOf(up(Rank.SEVEN, Suit.DIAMONDS)),
                listOf(up(Rank.SEVEN, Suit.SPADES))
            )
        )

        val result = SolitaireEngine.tapMove(state, PileId.Waste, 0)!!

        assertEquals(emptyList<Card>(), result.waste)
        assertEquals(sixHearts, result.tableau[2].last())
        assertEquals(1, result.moves)
    }

    @Test
    fun `foundation is still preferred over tableau`() {
        val aceSpades = up(Rank.ACE, Suit.SPADES)
        val state = GameState(waste = listOf(aceSpades))

        val result = SolitaireEngine.tapMove(state, PileId.Waste, 0)!!

        assertEquals(listOf(aceSpades), result.foundations.flatten())
        assertEquals(emptyList<Card>(), result.waste)
    }

    @Test
    fun `tapping a face-up run moves the whole run and reveals the card beneath`() {
        val hidden = down(Rank.TWO, Suit.CLUBS)
        val eightSpades = up(Rank.EIGHT, Suit.SPADES)
        val sevenHearts = up(Rank.SEVEN, Suit.HEARTS)
        val nineDiamonds = up(Rank.NINE, Suit.DIAMONDS)
        val state = GameState(
            tableau = tableau(
                listOf(hidden, eightSpades, sevenHearts),
                listOf(nineDiamonds)
            )
        )

        val result = SolitaireEngine.tapMove(state, PileId.Tableau(0), 1)!!

        assertEquals(listOf(nineDiamonds, eightSpades, sevenHearts), result.tableau[1])
        assertEquals(listOf(hidden.copy(isFaceUp = true)), result.tableau[0])
    }

    @Test
    fun `king with no foundation move goes to an empty pile`() {
        val hidden = down(Rank.TWO, Suit.CLUBS)
        val king = up(Rank.KING, Suit.HEARTS)
        val state = GameState(
            tableau = List(7) { i ->
                when (i) {
                    0 -> listOf(up(Rank.FIVE, Suit.CLUBS))
                    3 -> listOf(hidden, king)
                    5 -> emptyList()
                    else -> listOf(up(Rank.TWO, Suit.SPADES))
                }
            }
        )

        val result = SolitaireEngine.tapMove(state, PileId.Tableau(3), 1)!!

        assertEquals(listOf(king), result.tableau[5])
    }

    @Test
    fun `tap with no legal move returns null`() {
        val state = GameState(
            waste = listOf(up(Rank.SIX, Suit.HEARTS)),
            tableau = tableau(listOf(up(Rank.NINE, Suit.CLUBS)), listOf(up(Rank.KING, Suit.SPADES)))
        )

        assertNull(SolitaireEngine.tapMove(state, PileId.Waste, 0))
        // A king already at the bottom of a pile is not shuffled to an empty pile.
        assertNull(SolitaireEngine.tapMove(state, PileId.Tableau(1), 0))
        // Face-down cards cannot be moved.
        val withHidden = state.copy(tableau = tableau(listOf(down(Rank.FIVE, Suit.CLUBS), up(Rank.TEN, Suit.HEARTS))))
        assertNull(SolitaireEngine.tapMove(withHidden, PileId.Tableau(0), 0))
    }
}
