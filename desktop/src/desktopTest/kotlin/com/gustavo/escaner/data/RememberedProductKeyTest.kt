package com.gustavo.escaner.data

import org.junit.Assert.assertEquals
import org.junit.Test

class RememberedProductKeyTest {
    @Test
    fun ignoresCaseAndSurroundingOrRepeatedSpaces() {
        assertEquals(
            rememberedProductKey("Inca Kola 500ml"),
            rememberedProductKey("  inca   kola 500ml "),
        )
    }

    @Test
    fun keepsSingleInnerSpacesAndAccents() {
        assertEquals("pan francés", rememberedProductKey("  Pan  Francés "))
    }

    @Test
    fun emptyNameProducesEmptyKey() {
        assertEquals("", rememberedProductKey("   "))
    }
}
