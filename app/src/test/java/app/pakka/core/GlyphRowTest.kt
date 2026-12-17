package app.pakka.core

import app.pakka.core.vision.GlyphBox
import app.pakka.core.vision.GlyphRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GlyphRowTest {
    private fun digit(x: Int, w: Int = 24) = GlyphBox(x, 20, x + w, 60)

    @Test fun readsLeftToRightAndKeepsThinOnes() {
        val row = listOf(digit(200), digit(0), digit(100, w = 6), digit(300))
        assertEquals(listOf(0, 100, 200, 300), GlyphRow.digits(row).map { it.left })
    }

    @Test fun dropsLegendBoxSidesAndRules() {
        val row = listOf(digit(0), digit(100), digit(200))
        val noise = listOf(
            GlyphBox(5, 85, 15, 99),      // a "D" of the printed legend
            GlyphBox(60, 5, 62, 80),      // a box side
            GlyphBox(0, 2, 290, 5),       // a box top
            GlyphBox(150, 40, 152, 42),   // a speck
        )
        assertEquals(row, GlyphRow.digits(row + noise))
    }

    @Test fun joinsTheSeparateBarOfAFive() {
        val five = GlyphBox(100, 28, 124, 60)
        val bar = GlyphBox(104, 20, 126, 25)
        val digits = GlyphRow.digits(listOf(digit(0), five, bar, digit(200)))
        assertEquals(3, digits.size)
        assertEquals(GlyphBox(100, 20, 126, 60), digits[1])
    }

    @Test fun nothingToReadGivesNothing() {
        assertTrue(GlyphRow.digits(emptyList()).isEmpty())
    }
}
