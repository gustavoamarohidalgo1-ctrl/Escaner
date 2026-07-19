package com.gustavo.escaner.share

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gustavo.escaner.data.SaleEntity
import com.gustavo.escaner.data.SaleItemEntity
import com.gustavo.escaner.data.SaleWithItems
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DailySalesPdfTest {

    private fun saleOf(
        id: Long,
        vararg items: SaleItemEntity,
    ): SaleWithItems = SaleWithItems(
        sale = SaleEntity(
            id = id,
            createdAt = 0,
            totalCents = items.sumOf { it.unitPriceCents * it.quantity },
        ),
        items = items.toList(),
    )

    private fun item(
        saleId: Long,
        name: String,
        priceCents: Long,
        quantity: Int,
    ) = SaleItemEntity(
        saleId = saleId,
        barcode = "7750182002165",
        productName = name,
        unitPriceCents = priceCents,
        quantity = quantity,
    )

    private fun assertValidPdf(file: java.io.File) {
        assertTrue(file.exists())
        assertTrue(file.length() > 0)
        val header = file.inputStream().use { input ->
            val bytes = ByteArray(4)
            input.read(bytes)
            String(bytes, Charsets.US_ASCII)
        }
        assertEquals("%PDF", header)
    }

    @Test
    fun generatedPdfIsAValidPdfFile() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val sales = listOf(
            saleOf(
                1,
                item(1, "Gaseosa Inka Kola 500ml", 350, 2),
                item(1, "Galleta Field", 150, 3),
            ),
            saleOf(2, item(2, "Galleta Field", 150, 1)),
        )

        val file = writeDailySalesPdf(
            context = context,
            date = LocalDate.of(2026, 7, 19),
            sales = sales,
        )

        assertEquals("ventas-2026-07-19.pdf", file.name)
        assertValidPdf(file)
    }

    @Test
    fun generatedPdfHandlesManyProductsAcrossPages() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val items = (1..80).map { index ->
            item(
                saleId = 1,
                name = "Producto de prueba con nombre largo número $index",
                priceCents = 100L + index,
                quantity = 1,
            )
        }.toTypedArray()
        val sales = listOf(saleOf(1, *items))

        val file = writeDailySalesPdf(
            context = context,
            date = LocalDate.of(2026, 7, 19),
            sales = sales,
        )

        assertValidPdf(file)
    }
}
