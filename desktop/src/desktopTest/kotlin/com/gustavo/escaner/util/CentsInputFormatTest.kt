package com.gustavo.escaner.util

import org.junit.Assert.assertEquals
import org.junit.Test

class CentsInputFormatTest {
    @Test
    fun formatsCentsAsEditablePriceText() {
        assertEquals("3.50", formatCentsForInput(350))
        assertEquals("1.00", formatCentsForInput(100))
        assertEquals("0.05", formatCentsForInput(5))
    }

    @Test
    fun formattedOutputParsesBackToTheSameCents() {
        listOf(1L, 5L, 99L, 100L, 350L, 123_456L, 99_999_999_999L).forEach { cents ->
            assertEquals(cents, parsePriceToCents(formatCentsForInput(cents)))
        }
    }
}
