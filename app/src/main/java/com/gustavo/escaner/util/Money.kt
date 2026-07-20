package com.gustavo.escaner.util

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Locale

private val peruvianLocale = Locale.forLanguageTag("es-PE")
private val validPricePattern by lazy(LazyThreadSafetyMode.PUBLICATION) {
    Regex("^\\d{1,9}([.,]\\d{0,2})?$")
}
private val currencyFormatter = object : ThreadLocal<NumberFormat>() {
    override fun initialValue(): NumberFormat =
        NumberFormat.getCurrencyInstance(peruvianLocale).apply {
            minimumFractionDigits = 2
            maximumFractionDigits = 2
        }
}

fun formatMoney(cents: Long): String {
    return currencyFormatter.get()!!.format(BigDecimal.valueOf(cents, 2))
}

/** Devuelve el precio como texto editable sin símbolo (por ejemplo 350 → "3.50"). */
fun formatCentsForInput(cents: Long): String = BigDecimal.valueOf(cents, 2).toPlainString()

/**
 * Acepta precios como 3,50 o 3.50 y los transforma a céntimos sin usar Double.
 */
fun parsePriceToCents(input: String): Long? {
    val compact = input
        .trim()
        .replace("S/", "", ignoreCase = true)
        .replace(" ", "")

    if (compact.isEmpty()) return null
    if (!validPricePattern.matches(compact)) return null

    return runCatching {
        BigDecimal(compact.replace(',', '.'))
            .setScale(2, RoundingMode.UNNECESSARY)
            .movePointRight(2)
            .longValueExact()
            .takeIf { it > 0 }
    }.getOrNull()
}
