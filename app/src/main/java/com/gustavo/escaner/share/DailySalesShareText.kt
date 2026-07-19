package com.gustavo.escaner.share

import com.gustavo.escaner.data.SaleWithItems
import com.gustavo.escaner.util.formatMoney
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val PeruvianLocale = Locale.forLanguageTag("es-PE")
private val ShareDateFormatter = DateTimeFormatter.ofPattern(
    "EEEE d 'de' MMMM 'de' yyyy",
    PeruvianLocale,
)
private val ShareWhitespace = "\\s+".toRegex()

private data class SharedProductKey(
    val productName: String,
    val unitPriceCents: Long,
)

internal data class DailySalesProductLine(
    val productName: String,
    val unitPriceCents: Long,
    val quantity: Long,
)

internal data class DailySalesSummary(
    val formattedDate: String,
    val productLines: List<DailySalesProductLine>,
    val saleCount: Int,
    val totalUnits: Long,
    val totalCents: Long,
)

internal fun summarizeDailySales(
    date: LocalDate,
    sales: List<SaleWithItems>,
): DailySalesSummary {
    val quantitiesByProduct = LinkedHashMap<SharedProductKey, Long>()
    sales.forEach { sale ->
        sale.items.forEach { item ->
            val key = SharedProductKey(
                productName = item.productName
                    .trim()
                    .replace(ShareWhitespace, " "),
                unitPriceCents = item.unitPriceCents,
            )
            quantitiesByProduct[key] =
                quantitiesByProduct.getOrDefault(key, 0L) + item.quantity.toLong()
        }
    }

    val productLines = quantitiesByProduct
        .map { (key, quantity) ->
            DailySalesProductLine(
                productName = key.productName,
                unitPriceCents = key.unitPriceCents,
                quantity = quantity,
            )
        }
        .sortedWith(
            compareBy<DailySalesProductLine> { it.productName.lowercase(Locale.ROOT) }
                .thenBy { it.unitPriceCents },
        )

    return DailySalesSummary(
        formattedDate = date
            .format(ShareDateFormatter)
            .replaceFirstChar { it.titlecase(PeruvianLocale) },
        productLines = productLines,
        saleCount = sales.size,
        totalUnits = productLines.sumOf(DailySalesProductLine::quantity),
        totalCents = sales.sumOf { it.sale.totalCents },
    )
}

internal fun buildDailySalesShareText(
    date: LocalDate,
    sales: List<SaleWithItems>,
): String {
    val summary = summarizeDailySales(date, sales)
    val formattedDate = summary.formattedDate
    val productLines = summary.productLines
    val totalUnits = summary.totalUnits
    val totalCents = summary.totalCents

    return buildString {
        append("*VENTAS DE HOY*\n")
        append(formattedDate)
        append("\n\n")

        if (productLines.isEmpty()) {
            append("No hay productos vendidos hoy.\n\n")
        } else {
            productLines.forEachIndexed { index, line ->
                append(index + 1)
                append(". ")
                append(line.productName)
                append("\n   ")
                append(line.quantity)
                append(" × ")
                append(formatMoney(line.unitPriceCents))
                append(" = ")
                append(formatMoney(line.unitPriceCents * line.quantity))
                append('\n')
            }
            append('\n')
        }

        append("Ventas: ")
        append(summary.saleCount)
        append("\nUnidades: ")
        append(totalUnits)
        append("\n*TOTAL: ")
        append(formatMoney(totalCents))
        append('*')
    }
}
