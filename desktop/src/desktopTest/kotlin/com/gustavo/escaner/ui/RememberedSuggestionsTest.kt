package com.gustavo.escaner.ui

import com.gustavo.escaner.data.RememberedProductEntity
import com.gustavo.escaner.data.rememberedProductKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RememberedSuggestionsTest {
    private val catalog = listOf(
        remembered("Agua mineral", 200),
        remembered("Galleta Oreo", 150),
        remembered("Gaseosa Inca Kola", 350),
        remembered("Gaseosa Pepsi", 350),
        remembered("Pan francés", 100),
        remembered("Yogurt", 250),
    )

    @Test
    fun returnsNothingBelowThreeLetters() {
        assertTrue(suggestedRememberedProducts("", catalog).isEmpty())
        assertTrue(suggestedRememberedProducts("ga", catalog).isEmpty())
    }

    @Test
    fun matchesIgnoringCaseAndExtraSpaces() {
        assertEquals(
            listOf("Gaseosa Inca Kola", "Gaseosa Pepsi"),
            suggestedRememberedProducts("  GAS ", catalog).map { it.displayName },
        )
    }

    @Test
    fun prefixMatchesComeBeforeContainingMatches() {
        val bakery = listOf(
            remembered("Empanada", 300),
            remembered("Pan de molde", 450),
            remembered("Pan francés", 100),
        )
        assertEquals(
            listOf("Pan de molde", "Pan francés", "Empanada"),
            suggestedRememberedProducts("pan", bakery).map { it.displayName },
        )
    }

    @Test
    fun matchesTextInTheMiddleOfTheName() {
        assertEquals(
            listOf("Gaseosa Inca Kola"),
            suggestedRememberedProducts("kola", catalog).map { it.displayName },
        )
    }

    @Test
    fun exactMatchIsNotSuggested() {
        assertTrue(suggestedRememberedProducts("Yogurt", catalog).isEmpty())
    }

    @Test
    fun neverSuggestsMoreThanFourProducts() {
        val bigCatalog = (1..10).map { remembered("Pan sabor $it", 100) }
        assertEquals(4, suggestedRememberedProducts("pan", bigCatalog).size)
    }

    private fun remembered(name: String, priceCents: Long) = RememberedProductEntity(
        normalizedName = rememberedProductKey(name),
        displayName = name,
        priceCents = priceCents,
    )
}
