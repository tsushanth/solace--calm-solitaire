package com.factory.solacecalmsolitaire.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.factory.solacecalmsolitaire.model.Suit
import com.factory.solacecalmsolitaire.ui.theme.CardBlack
import com.factory.solacecalmsolitaire.ui.theme.CardRed
import com.factory.solacecalmsolitaire.ui.theme.CardWhite
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SuitColorTest {

    @Test
    fun `two-color mode keeps red and black`() {
        assertEquals(CardRed, suitColor(Suit.HEARTS, fourColor = false))
        assertEquals(CardRed, suitColor(Suit.DIAMONDS, fourColor = false))
        assertEquals(CardBlack, suitColor(Suit.SPADES, fourColor = false))
        assertEquals(CardBlack, suitColor(Suit.CLUBS, fourColor = false))
    }

    @Test
    fun `four-color mode gives every suit its own color`() {
        val colors = Suit.entries.map { suitColor(it, fourColor = true) }
        assertEquals(4, colors.toSet().size)
    }

    @Test
    fun `every suit color has at least 4_5 to 1 contrast on the card face`() {
        for (fourColor in listOf(false, true)) {
            for (suit in Suit.entries) {
                val ratio = contrast(suitColor(suit, fourColor), CardWhite)
                assertTrue("$suit fourColor=$fourColor ratio=$ratio", ratio >= 4.5f)
            }
        }
    }

    private fun contrast(a: Color, b: Color): Float {
        val la = a.luminance()
        val lb = b.luminance()
        return (maxOf(la, lb) + 0.05f) / (minOf(la, lb) + 0.05f)
    }
}
