package dev.xvsu.hutwatch

import org.junit.Assert.*
import org.junit.Test

class BalanceCardLayoutTest {
    @Test fun restoringOnSmallerWindowKeepsCardVisible() {
        val card = BalanceCardLayout(x = 1f, y = 1f, widthDp = 680f, heightDp = 440f)
        val bounds = card.place(600, 400, 3f, 300, 144)
        assertTrue(bounds.width <= 600)
        assertTrue(bounds.height <= 400)
        assertEquals(600, bounds.x + bounds.width)
        assertEquals(400, bounds.y + bounds.height)
    }

    @Test fun collapsingPreservesIndependentExpandedDimensions() {
        val card = BalanceCardLayout(x = .8f, y = .3f, widthDp = 432f, heightDp = 288f)
        val bubble = card.copy(collapsed = true).place(1080, 2000, 2f, 240, 96)
        assertEquals(240, bubble.width)
        assertEquals(96, bubble.height)
        val expanded = card.place(1080, 2000, 2f, 240, 96)
        assertEquals(864, expanded.width)
        assertEquals(576, expanded.height)
        assertEquals(172, expanded.x)
        assertEquals(427, expanded.y)
    }

    @Test fun rejectsNonFiniteAndOutOfRangePersistedValues() {
        assertFalse(BalanceCardLayout(x = Float.NaN).isValid())
        assertFalse(BalanceCardLayout(widthDp = Float.POSITIVE_INFINITY).isValid())
        assertFalse(BalanceCardLayout(y = 1.1f).isValid())
        assertTrue(BalanceCardLayout(collapsed = true, widthDp = 320f, heightDp = 180f).isValid())
    }

    @Test fun changingWidthDoesNotChangeHeight() {
        val bounds = BalanceCardLayout(widthDp = 420f, heightDp = 180f).place(1080, 2000, 2f, 240, 96)
        assertEquals(840, bounds.width)
        assertEquals(360, bounds.height)
    }
}
