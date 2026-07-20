'use strict';

// Espejo de share/DailySalesShareTextTest.kt, sobre el resumen (el texto de
// WhatsApp no existe en esta versión: el PDF consume el mismo resumen).
const test = require('node:test');
const assert = require('node:assert/strict');
const { summarizeDailySales } = require('../shared/summarizeDailySales');

function sale(id, totalCents, items) {
  return { sale: { id, createdAt: id, totalCents }, items };
}

function item(saleId, barcode, productName, unitPriceCents, quantity) {
  return { id: 0, saleId, barcode, productName, unitPriceCents, quantity };
}

test('agrupa productos iguales, incluye ventas manuales y totaliza el día', () => {
  const firstSale = sale(1, 650, [
    item(1, '7751', 'Gaseosa', 250, 2),
    item(1, '7752', 'Pan', 150, 1),
  ]);
  const secondSale = sale(2, 1450, [
    item(2, '7751', 'Gaseosa', 250, 1),
    item(2, '', 'Recarga telefónica', 1200, 1),
  ]);

  const summary = summarizeDailySales('2026-07-18', [secondSale, firstSale]);

  assert.equal(summary.formattedDate, 'Sábado 18 de julio de 2026');
  assert.deepEqual(summary.productLines, [
    { productName: 'Gaseosa', unitPriceCents: 250, quantity: 3 },
    { productName: 'Pan', unitPriceCents: 150, quantity: 1 },
    { productName: 'Recarga telefónica', unitPriceCents: 1200, quantity: 1 },
  ]);
  assert.equal(summary.saleCount, 2);
  assert.equal(summary.totalUnits, 5);
  assert.equal(summary.totalCents, 2100);
});

test('el mismo nombre a distintos precios conserva ambos, ordenados por precio', () => {
  const summary = summarizeDailySales('2026-07-18', [
    sale(2, 200, [item(2, 'A1', 'Agua', 200, 1)]),
    sale(1, 100, [item(1, 'A1', 'Agua', 100, 1)]),
  ]);

  assert.deepEqual(summary.productLines, [
    { productName: 'Agua', unitPriceCents: 100, quantity: 1 },
    { productName: 'Agua', unitPriceCents: 200, quantity: 1 },
  ]);
  assert.equal(summary.totalCents, 300);
});

test('un día vacío produce un resumen válido en cero', () => {
  const summary = summarizeDailySales('2026-07-18', []);

  assert.equal(summary.formattedDate, 'Sábado 18 de julio de 2026');
  assert.deepEqual(summary.productLines, []);
  assert.equal(summary.saleCount, 0);
  assert.equal(summary.totalUnits, 0);
  assert.equal(summary.totalCents, 0);
});

test('ordena por nombre en minúsculas y colapsa espacios al agrupar', () => {
  // La clave de agrupación recorta y colapsa espacios pero distingue mayúsculas
  // (SharedProductKey en Kotlin); solo el ordenamiento ignora mayúsculas. Con
  // nombre y precio iguales, el orden estable conserva la primera aparición.
  const summary = summarizeDailySales('2026-07-18', [
    sale(1, 100, [item(1, '', '  pan   francés ', 100, 1)]),
    sale(2, 150, [item(2, '', 'Pan francés', 100, 2)]),
    sale(3, 50, [item(3, '', 'Agua', 50, 1)]),
  ]);

  assert.deepEqual(summary.productLines, [
    { productName: 'Agua', unitPriceCents: 50, quantity: 1 },
    { productName: 'pan francés', unitPriceCents: 100, quantity: 1 },
    { productName: 'Pan francés', unitPriceCents: 100, quantity: 2 },
  ]);
});
