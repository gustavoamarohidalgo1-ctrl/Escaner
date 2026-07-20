package com.gustavo.escaner.share

import com.gustavo.escaner.data.SaleWithItems
import com.gustavo.escaner.util.formatMoney
import java.io.File
import java.time.LocalDate
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.PDPageContentStream
import org.apache.pdfbox.pdmodel.common.PDRectangle
import org.apache.pdfbox.pdmodel.font.PDType1Font
import org.apache.pdfbox.pdmodel.font.Standard14Fonts

// A4 vertical en puntos (PDFBox PDRectangle.A4: 595.27 x 841.89).
private const val PdfPageWidth = 595.27f
private const val PdfPageHeight = 841.89f
private const val PdfMargin = 40f
private const val PdfLineHeight = 22f

// El carácter de elipsis es el mismo que usa TextUtils.ellipsize en Android.
private const val Ellipsis = "…"

/**
 * Genera el reporte diario de ventas como PDF en el directorio de reportes,
 * listo para revelarse en el Finder. Los reportes anteriores se
 * descartan para no acumular archivos.
 */
internal fun writeDailySalesPdf(
    shareDir: File,
    date: LocalDate,
    sales: List<SaleWithItems>,
): File {
    val summary = summarizeDailySales(date, sales)

    // Equivalentes PDFBox de los Paint de Android:
    // título 22f negrita, cuerpo 13f regular, total 16f negrita.
    val titleFont = PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD)
    val bodyFont = PDType1Font(Standard14Fonts.FontName.HELVETICA)
    val totalFont = PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD)

    shareDir.mkdirs()
    shareDir.listFiles()?.forEach { it.delete() }
    val file = File(shareDir, "ventas-$date.pdf")

    PDDocument().use { document ->
        val maxY = PdfPageHeight - PdfMargin
        val maxWidth = PdfPageWidth - PdfMargin * 2
        var pageNumber = 1
        var page = PDPage(PDRectangle(PdfPageWidth, PdfPageHeight))
        document.addPage(page)
        var contentStream = PDPageContentStream(document, page)
        // En Android el eje Y crece hacia abajo desde el margen; en PDF hacia arriba
        // desde abajo, así que cada línea se dibuja en PdfPageHeight - y.
        var y = PdfMargin + 22f

        fun drawText(text: String, font: PDType1Font, fontSize: Float, yPosition: Float) {
            contentStream.beginText()
            contentStream.setFont(font, fontSize)
            contentStream.newLineAtOffset(PdfMargin, PdfPageHeight - yPosition)
            contentStream.showText(text)
            contentStream.endText()
        }

        fun startNewPage() {
            contentStream.close()
            pageNumber += 1
            page = PDPage(PDRectangle(PdfPageWidth, PdfPageHeight))
            document.addPage(page)
            contentStream = PDPageContentStream(document, page)
            y = PdfMargin + 13f
        }

        drawText("VENTAS DE HOY", titleFont, 22f, y)
        y += PdfLineHeight
        drawText(summary.formattedDate, bodyFont, 13f, y)
        y += PdfLineHeight * 1.5f

        summary.productLines.forEachIndexed { index, line ->
            if (y > maxY) startNewPage()
            val text = "${index + 1}. ${line.productName} — ${line.quantity} × " +
                "${formatMoney(line.unitPriceCents)} = " +
                formatMoney(line.unitPriceCents * line.quantity)
            // ellipsize mide y copia siempre; solo se usa si la línea realmente excede el ancho.
            val fitsWidth = textWidth(text, bodyFont, 13f) <= maxWidth
            drawText(
                if (fitsWidth) {
                    text
                } else {
                    ellipsizeEnd(text, bodyFont, 13f, maxWidth)
                },
                bodyFont,
                13f,
                y,
            )
            y += PdfLineHeight
        }

        y += PdfLineHeight * 0.5f
        if (y > maxY) startNewPage()
        drawText(
            "Ventas: ${summary.saleCount}   Unidades: ${summary.totalUnits}",
            bodyFont,
            13f,
            y,
        )
        y += PdfLineHeight * 1.5f
        if (y > maxY) startNewPage()
        drawText("TOTAL: ${formatMoney(summary.totalCents)}", totalFont, 16f, y)

        contentStream.close()
        document.save(file)
    }
    return file
}

private fun textWidth(text: String, font: PDType1Font, fontSize: Float): Float =
    font.getStringWidth(text) / 1000f * fontSize

/** Trunca por el final con "…" hasta que la línea quepa, igual que TextUtils.TruncateAt.END. */
private fun ellipsizeEnd(
    text: String,
    font: PDType1Font,
    fontSize: Float,
    maxWidth: Float,
): String {
    var end = text.length
    while (end > 0 && textWidth(text.substring(0, end) + Ellipsis, font, fontSize) > maxWidth) {
        end--
    }
    return text.substring(0, end) + Ellipsis
}
