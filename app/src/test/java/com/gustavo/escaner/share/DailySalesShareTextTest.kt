package com.gustavo.escaner.share

import com.gustavo.escaner.data.SaleEntity
import com.gustavo.escaner.data.SaleItemEntity
import com.gustavo.escaner.data.SaleWithItems
import com.gustavo.escaner.util.formatMoney
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DailySalesShareTextTest {
    @Test
    fun reportAggregatesEqualProductsAndIncludesManualSalesAndDailyTotal() {
        val firstSale = sale(
            id = 1,
            totalCents = 650,
            items = listOf(
                item(saleId = 1, barcode = "7751", name = "Gaseosa", priceCents = 250, quantity = 2),
                item(saleId = 1, barcode = "7752", name = "Pan", priceCents = 150, quantity = 1),
            ),
        )
        val secondSale = sale(
            id = 2,
            totalCents = 1_450,
            items = listOf(
                item(saleId = 2, barcode = "7751", name = "Gaseosa", priceCents = 250, quantity = 1),
                item(
                    saleId = 2,
                    barcode = "",
                    name = "Recarga telefónica",
                    priceCents = 1_200,
                    quantity = 1,
                ),
            ),
        )

        val report = buildDailySalesShareText(
            date = LocalDate.of(2026, 7, 18),
            sales = listOf(secondSale, firstSale),
        )

        val expected = listOf(
            "*VENTAS DE HOY*",
            "Sábado 18 de julio de 2026",
            "",
            "1. Gaseosa",
            "   3 × ${formatMoney(250)} = ${formatMoney(750)}",
            "2. Pan",
            "   1 × ${formatMoney(150)} = ${formatMoney(150)}",
            "3. Recarga telefónica",
            "   1 × ${formatMoney(1_200)} = ${formatMoney(1_200)}",
            "",
            "Ventas: 2",
            "Unidades: 5",
            "*TOTAL: ${formatMoney(2_100)}*",
        ).joinToString("\n")
        assertEquals(expected, report)
        assertFalse(report.contains("7751"))
        assertFalse(report.contains("null"))
    }

    @Test
    fun sameProductNameAtDifferentPricesKeepsBothHistoricalPrices() {
        val report = buildDailySalesShareText(
            date = LocalDate.of(2026, 7, 18),
            sales = listOf(
                sale(
                    id = 2,
                    totalCents = 200,
                    items = listOf(item(2, "A1", "Agua", 200, 1)),
                ),
                sale(
                    id = 1,
                    totalCents = 100,
                    items = listOf(item(1, "A1", "Agua", 100, 1)),
                ),
            ),
        )

        val firstPrice = "1. Agua\n   1 × ${formatMoney(100)} = ${formatMoney(100)}"
        val secondPrice = "2. Agua\n   1 × ${formatMoney(200)} = ${formatMoney(200)}"
        assertTrue(report.contains(firstPrice))
        assertTrue(report.contains(secondPrice))
        assertTrue(report.indexOf(firstPrice) < report.indexOf(secondPrice))
        assertTrue(report.endsWith("*TOTAL: ${formatMoney(300)}*"))
    }

    @Test
    fun emptyDayProducesAValidZeroReport() {
        val report = buildDailySalesShareText(
            date = LocalDate.of(2026, 7, 18),
            sales = emptyList(),
        )

        assertTrue(report.contains("No hay productos vendidos hoy."))
        assertTrue(report.contains("Ventas: 0\nUnidades: 0"))
        assertTrue(report.endsWith("*TOTAL: ${formatMoney(0)}*"))
    }

    private fun sale(
        id: Long,
        totalCents: Long,
        items: List<SaleItemEntity>,
    ) = SaleWithItems(
        sale = SaleEntity(
            id = id,
            createdAt = id,
            totalCents = totalCents,
        ),
        items = items,
    )

    private fun item(
        saleId: Long,
        barcode: String,
        name: String,
        priceCents: Long,
        quantity: Int,
    ) = SaleItemEntity(
        saleId = saleId,
        barcode = barcode,
        productName = name,
        unitPriceCents = priceCents,
        quantity = quantity,
    )
}
