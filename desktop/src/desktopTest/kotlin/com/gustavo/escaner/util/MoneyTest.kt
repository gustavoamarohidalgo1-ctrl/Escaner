package com.gustavo.escaner.util

import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MoneyTest {
    @Test
    fun parsesCommaAndPointWithoutFloatingPointErrors() {
        assertEquals(350L, parsePriceToCents("3,50"))
        assertEquals(350L, parsePriceToCents("3.50"))
        assertEquals(100L, parsePriceToCents("1"))
        assertEquals(5L, parsePriceToCents("0.05"))
    }

    @Test
    fun rejectsInvalidOrNonPositivePrices() {
        assertNull(parsePriceToCents(""))
        assertNull(parsePriceToCents("0"))
        assertNull(parsePriceToCents("-2"))
        assertNull(parsePriceToCents("3.555"))
        assertNull(parsePriceToCents("abc"))
    }

    @Test
    fun cachedMoneyFormatter_keepsTheExactPreviousOutput() {
        val values = listOf(
            Long.MIN_VALUE,
            -123_456L,
            -1L,
            0L,
            1L,
            99L,
            100L,
            123_456L,
            Long.MAX_VALUE,
        )

        values.forEach { cents ->
            assertEquals(previousMoneyFormat(cents), formatMoney(cents))
        }
    }

    @Test
    fun cachedPricePattern_keepsSupportedPrefixesAndSpacing() {
        assertEquals(350L, parsePriceToCents(" S/ 3,50 "))
        assertEquals(350L, parsePriceToCents(" s/3.50"))
        assertEquals(99_999_999_999L, parsePriceToCents("999999999.99"))
        assertNull(parsePriceToCents("1000000000.00"))
    }

    private fun previousMoneyFormat(cents: Long): String {
        val formatter = NumberFormat.getCurrencyInstance(Locale.forLanguageTag("es-PE")).apply {
            minimumFractionDigits = 2
            maximumFractionDigits = 2
        }
        return formatter.format(BigDecimal(cents).movePointLeft(2))
    }
}
