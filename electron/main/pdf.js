/*
 * Puerto de share/DailySalesPdf.kt con pdf-lib. Las fuentes estándar de pdf-lib
 * (Helvetica/Helvetica-Bold) usan las mismas métricas AFM que PDFBox
 * Standard14, así el ajuste y la elipsis quedan idénticos.
 */
'use strict';

const fs = require('fs');
const path = require('path');
const { PDFDocument, StandardFonts } = require('pdf-lib');
const { formatMoney } = require('../shared/money');
const { summarizeDailySales } = require('../shared/summarizeDailySales');

// A4 vertical en puntos (PDFBox PDRectangle.A4: 595.27 x 841.89).
const PdfPageWidth = 595.27;
const PdfPageHeight = 841.89;
const PdfMargin = 40;
const PdfLineHeight = 22;

// El carácter de elipsis es el mismo que usa TextUtils.ellipsize en Android.
const Ellipsis = '…';

/** Trunca por el final con "…" hasta que la línea quepa, igual que TextUtils.TruncateAt.END. */
function ellipsizeEnd(text, font, fontSize, maxWidth) {
  let end = text.length;
  while (end > 0 && font.widthOfTextAtSize(text.slice(0, end) + Ellipsis, fontSize) > maxWidth) {
    end -= 1;
  }
  return text.slice(0, end) + Ellipsis;
}

/**
 * Genera el reporte diario de ventas como PDF en el directorio de reportes,
 * listo para revelarse en el Finder. Los reportes anteriores se descartan para
 * no acumular archivos. date es "yyyy-MM-dd" y sales tiene forma SaleWithItems.
 */
async function writeDailySalesPdf(shareDir, date, sales) {
  const summary = summarizeDailySales(date, sales);

  const document = await PDFDocument.create();
  // Equivalentes pdf-lib de los Paint de Android:
  // título 22 negrita, cuerpo 13 regular, total 16 negrita.
  const titleFont = await document.embedFont(StandardFonts.HelveticaBold);
  const bodyFont = await document.embedFont(StandardFonts.Helvetica);
  const totalFont = await document.embedFont(StandardFonts.HelveticaBold);

  fs.mkdirSync(shareDir, { recursive: true });
  for (const entry of fs.readdirSync(shareDir)) {
    // Igual que File.delete() de Kotlin: lo que no se pueda borrar se ignora.
    try {
      fs.rmSync(path.join(shareDir, entry));
    } catch {
      // Se ignora, como en la versión de escritorio.
    }
  }
  const filePath = path.join(shareDir, `ventas-${date}.pdf`);

  const maxY = PdfPageHeight - PdfMargin;
  const maxWidth = PdfPageWidth - PdfMargin * 2;
  let page = document.addPage([PdfPageWidth, PdfPageHeight]);
  // En Android el eje Y crece hacia abajo desde el margen; en PDF hacia arriba
  // desde abajo, así que cada línea se dibuja en PdfPageHeight - y.
  let y = PdfMargin + 22;

  function drawText(text, font, fontSize, yPosition) {
    page.drawText(text, {
      x: PdfMargin,
      y: PdfPageHeight - yPosition,
      size: fontSize,
      font,
    });
  }

  function startNewPage() {
    page = document.addPage([PdfPageWidth, PdfPageHeight]);
    y = PdfMargin + 13;
  }

  drawText('VENTAS DE HOY', titleFont, 22, y);
  y += PdfLineHeight;
  drawText(summary.formattedDate, bodyFont, 13, y);
  y += PdfLineHeight * 1.5;

  summary.productLines.forEach((line, index) => {
    if (y > maxY) startNewPage();
    const text = `${index + 1}. ${line.productName} — ${line.quantity} × ` +
      `${formatMoney(line.unitPriceCents)} = ` +
      formatMoney(line.unitPriceCents * line.quantity);
    // ellipsize mide y copia siempre; solo se usa si la línea realmente excede el ancho.
    const fitsWidth = bodyFont.widthOfTextAtSize(text, 13) <= maxWidth;
    drawText(fitsWidth ? text : ellipsizeEnd(text, bodyFont, 13, maxWidth), bodyFont, 13, y);
    y += PdfLineHeight;
  });

  y += PdfLineHeight * 0.5;
  if (y > maxY) startNewPage();
  drawText(`Ventas: ${summary.saleCount}   Unidades: ${summary.totalUnits}`, bodyFont, 13, y);
  y += PdfLineHeight * 1.5;
  if (y > maxY) startNewPage();
  drawText(`TOTAL: ${formatMoney(summary.totalCents)}`, totalFont, 16, y);

  fs.writeFileSync(filePath, await document.save());
  return filePath;
}

module.exports = { writeDailySalesPdf, ellipsizeEnd };
