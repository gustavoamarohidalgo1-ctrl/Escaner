package com.gustavo.escaner.share

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.TextPaint
import android.text.TextUtils
import com.gustavo.escaner.data.SaleWithItems
import com.gustavo.escaner.util.formatMoney
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate

private const val PdfPageWidth = 595
private const val PdfPageHeight = 842
private const val PdfMargin = 40f
private const val PdfLineHeight = 22f

/**
 * Genera el reporte diario de ventas como PDF en el directorio de caché,
 * listo para compartirse con FileProvider. Los reportes anteriores se
 * descartan para no acumular archivos.
 */
internal fun writeDailySalesPdf(
    context: Context,
    date: LocalDate,
    sales: List<SaleWithItems>,
): File {
    val summary = summarizeDailySales(date, sales)

    val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        textSize = 22f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        textSize = 13f
    }
    val totalPaint = Paint(bodyPaint).apply {
        textSize = 16f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }

    val shareDir = File(context.cacheDir, "share").apply { mkdirs() }
    shareDir.listFiles()?.forEach { it.delete() }
    val file = File(shareDir, "ventas-$date.pdf")

    val document = PdfDocument()
    try {
        val maxY = PdfPageHeight - PdfMargin
        val maxWidth = PdfPageWidth - PdfMargin * 2
        var pageNumber = 1
        var page = document.startPage(
            PdfDocument.PageInfo.Builder(PdfPageWidth, PdfPageHeight, pageNumber).create(),
        )
        var canvas = page.canvas
        var y = PdfMargin + 22f

        fun startNewPage() {
            document.finishPage(page)
            pageNumber += 1
            page = document.startPage(
                PdfDocument.PageInfo.Builder(PdfPageWidth, PdfPageHeight, pageNumber).create(),
            )
            canvas = page.canvas
            y = PdfMargin + 13f
        }

        canvas.drawText("VENTAS DE HOY", PdfMargin, y, titlePaint)
        y += PdfLineHeight
        canvas.drawText(summary.formattedDate, PdfMargin, y, bodyPaint)
        y += PdfLineHeight * 1.5f

        summary.productLines.forEachIndexed { index, line ->
            if (y > maxY) startNewPage()
            val text = "${index + 1}. ${line.productName} — ${line.quantity} × " +
                "${formatMoney(line.unitPriceCents)} = " +
                formatMoney(line.unitPriceCents * line.quantity)
            // ellipsize mide y copia siempre; solo se usa si la línea realmente excede el ancho.
            val fitsWidth = bodyPaint.measureText(text) <= maxWidth
            canvas.drawText(
                if (fitsWidth) {
                    text
                } else {
                    TextUtils
                        .ellipsize(text, bodyPaint, maxWidth, TextUtils.TruncateAt.END)
                        .toString()
                },
                PdfMargin,
                y,
                bodyPaint,
            )
            y += PdfLineHeight
        }

        y += PdfLineHeight * 0.5f
        if (y > maxY) startNewPage()
        canvas.drawText(
            "Ventas: ${summary.saleCount}   Unidades: ${summary.totalUnits}",
            PdfMargin,
            y,
            bodyPaint,
        )
        y += PdfLineHeight * 1.5f
        if (y > maxY) startNewPage()
        canvas.drawText("TOTAL: ${formatMoney(summary.totalCents)}", PdfMargin, y, totalPaint)

        document.finishPage(page)
        FileOutputStream(file).use { output -> document.writeTo(output) }
    } finally {
        document.close()
    }
    return file
}
